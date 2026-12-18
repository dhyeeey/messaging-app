package com.messaging.chat.conversation;

import com.messaging.chat.config.ChatProperties;
import com.messaging.chat.conversation.ConversationAccess.LockedGroup;
import com.messaging.chat.directory.UserDirectory;
import com.messaging.chat.domain.Conversation;
import com.messaging.chat.domain.ConversationMember;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.ConversationSql;
import com.messaging.chat.domain.ConversationType;
import com.messaging.chat.domain.MemberRole;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.web.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Creating conversations and changing group settings. Directory lookups happen before any transaction. */
@Service
public class ConversationService {

    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final ConversationSql conversationSql;
    private final ConversationAccess access;
    private final SystemMessages systemMessages;
    private final UserDirectory directory;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final IdGenerator ids;
    private final Clock clock;
    private final ChatProperties properties;

    ConversationService(ConversationRepository conversations, ConversationMemberRepository members,
                        ConversationSql conversationSql, ConversationAccess access, SystemMessages systemMessages,
                        UserDirectory directory, ApplicationEventPublisher events, TransactionTemplate tx,
                        IdGenerator ids, Clock clock, ChatProperties properties) {
        this.conversations = conversations;
        this.members = members;
        this.conversationSql = conversationSql;
        this.access = access;
        this.systemMessages = systemMessages;
        this.directory = directory;
        this.events = events;
        this.tx = tx;
        this.ids = ids;
        this.clock = clock;
        this.properties = properties;
    }

    public record CreateResult(UUID conversationId, boolean created) {
    }

    /** Returns the existing direct conversation between the two users, or creates it. */
    public CreateResult createDirect(UUID me, UUID peer) {
        if (me.equals(peer)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PEER", "You cannot start a chat with yourself.");
        }
        String directKey = Conversation.directKey(me, peer);
        var existing = conversations.findByDirectKey(directKey);
        if (existing.isPresent()) {
            return new CreateResult(existing.get().getId(), false);
        }
        directory.requireExisting(Set.of(peer));
        try {
            UUID id = tx.execute(status -> {
                Instant now = clock.instant();
                Conversation conversation = Conversation.direct(ids.newId(), me, peer, now);
                conversations.saveAndFlush(conversation);
                members.save(new ConversationMember(conversation.getId(), me, MemberRole.MEMBER, 0, now));
                members.save(new ConversationMember(conversation.getId(), peer, MemberRole.MEMBER, 0, now));
                events.publishEvent(new MembershipChanged(conversation.getId()));
                return conversation.getId();
            });
            return new CreateResult(id, true);
        } catch (DataIntegrityViolationException race) {
            // The other user created the same chat concurrently; the unique direct_key index kept one.
            return conversations.findByDirectKey(directKey)
                    .map(c -> new CreateResult(c.getId(), false))
                    .orElseThrow(() -> race);
        }
    }

    public UUID createGroup(UUID me, String rawTitle, List<UUID> memberIds) {
        String title = cleanTitle(rawTitle);
        Set<UUID> others = new LinkedHashSet<>(memberIds);
        others.remove(me);
        if (others.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_MEMBERS", "Add at least one other member.");
        }
        if (others.size() + 1 > properties.maxGroupSize()) {
            throw groupTooLarge();
        }
        directory.requireExisting(others);
        return tx.execute(status -> {
            Instant now = clock.instant();
            Conversation conversation = Conversation.group(ids.newId(), ConversationType.GROUP, title, me, now);
            conversations.save(conversation);
            members.save(new ConversationMember(conversation.getId(), me, MemberRole.OWNER, 0, now));
            for (UUID userId : others) {
                members.save(new ConversationMember(conversation.getId(), userId, MemberRole.MEMBER, 0, now));
            }
            long seq = systemMessages.append(conversation.getId(), me, SystemEvent.GROUP_CREATED,
                    Map.of("userIds", SystemMessages.ids(others), "title", title), now);
            // The creator has seen their own system message (D36).
            conversationSql.raiseCursorsTo(conversation.getId(), List.of(me), seq);
            events.publishEvent(new MembershipChanged(conversation.getId()));
            return conversation.getId();
        });
    }

    public void rename(UUID me, UUID conversationId, String rawTitle) {
        String title = cleanTitle(rawTitle);
        tx.executeWithoutResult(status -> {
            LockedGroup group = access.lockGroup(conversationId, me);
            ConversationAccess.requireRole(group.actor(), MemberRole.OWNER, MemberRole.ADMIN);
            if (title.equals(group.conversation().getTitle())) {
                return;
            }
            Instant now = clock.instant();
            group.conversation().setTitle(title);
            group.conversation().setUpdatedAt(now);
            long seq = systemMessages.append(conversationId, me, SystemEvent.TITLE_CHANGED, Map.of("title", title), now);
            conversationSql.raiseCursorsTo(conversationId, List.of(me), seq);
        });
    }

    private String cleanTitle(String raw) {
        String title = raw == null ? "" : raw.strip();
        if (title.isEmpty() || title.length() > properties.maxTitleLength()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TITLE",
                    "Title must be 1-" + properties.maxTitleLength() + " characters.");
        }
        return title;
    }

    static ApiException groupTooLarge() {
        return new ApiException(HttpStatus.BAD_REQUEST, "GROUP_TOO_LARGE", "This group has reached its member limit.");
    }
}
