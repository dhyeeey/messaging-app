package com.messaging.chat.conversation;

import com.messaging.chat.config.ChatProperties;
import com.messaging.chat.conversation.ConversationAccess.LockedGroup;
import com.messaging.chat.directory.UserDirectory;
import com.messaging.chat.domain.ConversationMember;
import com.messaging.chat.domain.ConversationMemberId;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationSql;
import com.messaging.chat.domain.MemberRole;
import com.messaging.common.web.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Group membership changes. Each one locks the conversation row, so concurrent changes to the same group
 * are applied one at a time, and writes a SYSTEM message in the same transaction. Visibility bounds follow
 * D32: an added member sees from the "added" message on; a removed or leaving member sees up to and
 * including the message that records it.
 */
@Service
public class MembershipService {

    private final ConversationMemberRepository members;
    private final ConversationSql conversationSql;
    private final ConversationAccess access;
    private final SystemMessages systemMessages;
    private final UserDirectory directory;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ChatProperties properties;

    MembershipService(ConversationMemberRepository members, ConversationSql conversationSql,
                      ConversationAccess access, SystemMessages systemMessages, UserDirectory directory,
                      ApplicationEventPublisher events, TransactionTemplate tx, Clock clock,
                      ChatProperties properties) {
        this.members = members;
        this.conversationSql = conversationSql;
        this.access = access;
        this.systemMessages = systemMessages;
        this.directory = directory;
        this.events = events;
        this.tx = tx;
        this.clock = clock;
        this.properties = properties;
    }

    public void addMembers(UUID me, UUID conversationId, List<UUID> userIds) {
        Set<UUID> requested = new LinkedHashSet<>(userIds);
        requested.remove(me);
        if (requested.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_MEMBERS", "Choose at least one user to add.");
        }
        // Cheap check first so outsiders cannot use this endpoint to probe the directory.
        access.requireActiveMember(conversationId, me);
        directory.requireExisting(requested);

        tx.executeWithoutResult(status -> {
            LockedGroup group = access.lockGroup(conversationId, me);
            ConversationAccess.requireRole(group.actor(), MemberRole.OWNER, MemberRole.ADMIN);
            Map<UUID, ConversationMember> byUser = members.findByConversationId(conversationId).stream()
                    .collect(Collectors.toMap(ConversationMember::getUserId, Function.identity()));
            List<UUID> toAdd = requested.stream()
                    .filter(id -> byUser.get(id) == null || !byUser.get(id).isActive())
                    .toList();
            if (toAdd.isEmpty()) {
                return;
            }
            long active = byUser.values().stream().filter(ConversationMember::isActive).count();
            if (active + toAdd.size() > properties.maxGroupSize()) {
                throw ConversationService.groupTooLarge();
            }

            Instant now = clock.instant();
            long seq = systemMessages.append(conversationId, me, SystemEvent.MEMBERS_ADDED,
                    Map.of("userIds", SystemMessages.ids(toAdd)), now);
            long joinedSeq = seq - 1;
            for (UUID userId : toAdd) {
                ConversationMember previous = byUser.get(userId);
                if (previous != null) {
                    previous.rejoin(joinedSeq, MemberRole.MEMBER, now);
                } else {
                    members.save(new ConversationMember(conversationId, userId, MemberRole.MEMBER, joinedSeq, now));
                }
            }
            conversationSql.raiseCursorsTo(conversationId, toAdd, joinedSeq);
            conversationSql.raiseCursorsTo(conversationId, List.of(me), seq);
            events.publishEvent(new MembershipChanged(conversationId));
        });
    }

    public void removeMember(UUID me, UUID conversationId, UUID userId) {
        if (me.equals(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "USE_LEAVE", "To leave the group, use leave.");
        }
        tx.executeWithoutResult(status -> {
            LockedGroup group = access.lockGroup(conversationId, me);
            ConversationAccess.requireRole(group.actor(), MemberRole.OWNER, MemberRole.ADMIN);
            ConversationMember target = activeMember(conversationId, userId);
            if (target.getRole() == MemberRole.OWNER) {
                throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ALLOWED", "The group owner cannot be removed.");
            }
            Instant now = clock.instant();
            long seq = systemMessages.append(conversationId, me, SystemEvent.MEMBER_REMOVED,
                    Map.of("userIds", SystemMessages.ids(List.of(userId))), now);
            target.leave(seq, now);
            conversationSql.raiseCursorsTo(conversationId, List.of(me), seq);
            events.publishEvent(new MembershipChanged(conversationId));
        });
    }

    public void leave(UUID me, UUID conversationId) {
        tx.executeWithoutResult(status -> {
            LockedGroup group = access.lockGroup(conversationId, me);
            ConversationMember actor = group.actor();
            Optional<ConversationMember> newOwner = actor.getRole() == MemberRole.OWNER
                    ? successor(conversationId, me)
                    : Optional.empty();

            Instant now = clock.instant();
            Map<String, Object> details = new LinkedHashMap<>();
            newOwner.ifPresent(owner -> details.put("newOwnerId", owner.getUserId().toString()));
            long seq = systemMessages.append(conversationId, me, SystemEvent.MEMBER_LEFT, details, now);
            actor.leave(seq, now);
            newOwner.ifPresent(owner -> {
                owner.setRole(MemberRole.OWNER);
                owner.setUpdatedAt(now);
            });
            conversationSql.raiseCursorsTo(conversationId, List.of(me), seq);
            events.publishEvent(new MembershipChanged(conversationId));
        });
    }

    /** Promotes a member to ADMIN or demotes an ADMIN. Ownership only moves when the owner leaves. */
    public void changeRole(UUID me, UUID conversationId, UUID userId, MemberRole role) {
        if (role == MemberRole.OWNER) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Role must be ADMIN or MEMBER.");
        }
        if (me.equals(userId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TARGET", "You cannot change your own role.");
        }
        tx.executeWithoutResult(status -> {
            LockedGroup group = access.lockGroup(conversationId, me);
            ConversationAccess.requireRole(group.actor(), MemberRole.OWNER);
            ConversationMember target = activeMember(conversationId, userId);
            if (target.getRole() == role) {
                return;
            }
            Instant now = clock.instant();
            target.setRole(role);
            target.setUpdatedAt(now);
            group.conversation().setUpdatedAt(now);
        });
    }

    /** {@code until == null} unmutes. Works in direct chats and groups. */
    public void mute(UUID me, UUID conversationId, Instant until) {
        tx.executeWithoutResult(status -> {
            ConversationMember member = access.requireActiveMember(conversationId, me);
            member.setMutedUntil(until);
            member.setUpdatedAt(clock.instant());
        });
    }

    private ConversationMember activeMember(UUID conversationId, UUID userId) {
        return members.findById(new ConversationMemberId(conversationId, userId))
                .filter(ConversationMember::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MEMBER_NOT_FOUND",
                        "This user is not a member of the group."));
    }

    /** Longest-standing admin, otherwise longest-standing member. */
    private Optional<ConversationMember> successor(UUID conversationId, UUID leaving) {
        Comparator<ConversationMember> byRole = Comparator.comparing(m -> m.getRole() == MemberRole.ADMIN ? 0 : 1);
        return members.findByConversationIdAndLeftSeqIsNull(conversationId).stream()
                .filter(m -> !m.getUserId().equals(leaving))
                .min(byRole.thenComparing(ConversationMember::getJoinedAt)
                        .thenComparing(ConversationMember::getUserId));
    }
}
