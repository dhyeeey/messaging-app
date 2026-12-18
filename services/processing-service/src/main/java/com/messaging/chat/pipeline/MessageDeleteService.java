package com.messaging.chat.pipeline;

import com.messaging.chat.domain.Conversation;
import com.messaging.chat.domain.ConversationMemberId;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.ConversationSql;
import com.messaging.chat.domain.ConversationType;
import com.messaging.chat.domain.Message;
import com.messaging.chat.domain.MessageId;
import com.messaging.chat.domain.MessageRepository;
import com.messaging.chat.domain.MessageType;
import com.messaging.common.kafka.command.InboundMessageCommand;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Soft-deletes a message for everyone (D26, D61). The row stays as a tombstone ({@code deleted_at}) so
 * {@code seq} stays gapless and {@code /changes} can propagate the removal; history pages omit it.
 */
@Service
@Profile("!migrate")
class MessageDeleteService {

    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final ConversationSql conversationSql;
    private final MessageRepository messages;
    private final Clock clock;

    MessageDeleteService(ConversationRepository conversations, ConversationMemberRepository members,
                         ConversationSql conversationSql, MessageRepository messages, Clock clock) {
        this.conversations = conversations;
        this.members = members;
        this.conversationSql = conversationSql;
        this.messages = messages;
        this.clock = clock;
    }

    /** @throws CommandRejectedException for a command that can never succeed (nothing is written) */
    @Transactional
    public DeleteResult delete(UUID actorId, InboundMessageCommand command) {
        if (!InboundMessageCommand.OP_DELETE.equals(command.op()) || command.conversationId() == null
                || command.messageId() == null) {
            throw new CommandRejectedException(Rejection.INVALID_MESSAGE,
                    "op, conversationId and messageId are required");
        }
        UUID conversationId = command.conversationId();

        Conversation conversation = conversations.findForUpdate(conversationId)
                .orElseThrow(() -> new CommandRejectedException(Rejection.NOT_A_MEMBER,
                        "Not a member of this conversation"));
        if (members.findById(new ConversationMemberId(conversationId, actorId))
                .filter(m -> m.isActive())
                .isEmpty()) {
            throw new CommandRejectedException(Rejection.NOT_A_MEMBER, "Not a member of this conversation");
        }

        Message message = messages.findById(new MessageId(conversationId, command.messageId()))
                .orElseThrow(() -> new CommandRejectedException(Rejection.INVALID_MESSAGE, "Message not found"));
        if (message.getType() == MessageType.SYSTEM) {
            throw new CommandRejectedException(Rejection.NOT_ALLOWED, "System messages cannot be deleted");
        }
        authorize(actorId, conversation, message);

        var memberIds = members.findActiveUserIds(conversationId);
        if (message.isDeleted()) {
            return new DeleteResult(message, memberIds, true);
        }

        Instant now = clock.instant();
        long eventSeq = conversationSql.allocateEventSeq(conversationId, now);
        message.deleteForEveryone(eventSeq, now);
        // History and list previews skip tombstones; keep last_message_* on the newest visible row.
        conversationSql.refreshLastVisibleMessage(conversationId, now);
        return new DeleteResult(message, memberIds, false);
    }

    private static void authorize(UUID actorId, Conversation conversation, Message message) {
        if (conversation.getType() == ConversationType.DIRECT) {
            return;
        }
        if (!actorId.equals(message.getSenderId())) {
            throw new CommandRejectedException(Rejection.NOT_ALLOWED,
                    "You can only delete your own messages in this conversation");
        }
    }
}
