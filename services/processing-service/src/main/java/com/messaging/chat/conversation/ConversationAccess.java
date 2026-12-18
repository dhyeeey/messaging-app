package com.messaging.chat.conversation;

import com.messaging.chat.domain.Conversation;
import com.messaging.chat.domain.ConversationMember;
import com.messaging.chat.domain.ConversationMemberId;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.ConversationType;
import com.messaging.chat.domain.MemberRole;
import com.messaging.common.web.error.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Authorization checks shared by every conversation endpoint. Users who never belonged to a conversation
 * get 404, so ids cannot be probed; former members keep read access to what they could see (D32).
 */
@Component
public class ConversationAccess {

    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;

    ConversationAccess(ConversationRepository conversations, ConversationMemberRepository members) {
        this.conversations = conversations;
        this.members = members;
    }

    /** Current or former member. */
    public ConversationMember requireMember(UUID conversationId, UUID userId) {
        return members.findById(new ConversationMemberId(conversationId, userId))
                .orElseThrow(ConversationAccess::notFound);
    }

    public ConversationMember requireActiveMember(UUID conversationId, UUID userId) {
        ConversationMember member = requireMember(conversationId, userId);
        if (!member.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_A_MEMBER", "You are no longer a member of this conversation.");
        }
        return member;
    }

    public record LockedGroup(Conversation conversation, ConversationMember actor) {
    }

    /**
     * Locks the conversation row for the rest of the transaction, so membership changes of one group are
     * serialized, then checks that the actor is an active member and that it is a group.
     */
    public LockedGroup lockGroup(UUID conversationId, UUID actorId) {
        Conversation conversation = conversations.findForUpdate(conversationId)
                .orElseThrow(ConversationAccess::notFound);
        ConversationMember actor = requireActiveMember(conversationId, actorId);
        if (conversation.getType() != ConversationType.GROUP) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NOT_A_GROUP", "This action is only available in groups.");
        }
        return new LockedGroup(conversation, actor);
    }

    public static void requireRole(ConversationMember member, MemberRole... allowed) {
        for (MemberRole role : allowed) {
            if (member.getRole() == role) {
                return;
            }
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "NOT_ALLOWED", "You do not have permission to do this.");
    }

    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "CONVERSATION_NOT_FOUND", "Conversation not found.");
    }
}
