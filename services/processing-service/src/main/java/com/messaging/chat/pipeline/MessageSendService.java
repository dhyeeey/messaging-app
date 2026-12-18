package com.messaging.chat.pipeline;

import com.messaging.chat.domain.ConversationMember;
import com.messaging.chat.domain.ConversationMemberId;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.ConversationSql;
import com.messaging.chat.domain.Message;
import com.messaging.chat.domain.MessageId;
import com.messaging.chat.domain.MessageRepository;
import com.messaging.chat.domain.MessageType;
import com.messaging.chat.domain.SeqAllocation;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.kafka.command.InboundMessageCommand;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores a {@code msg.send} exactly once (docs/architecture/05-message-flow.md step 3). Runs on the Kafka
 * partition thread; the offset is committed only after this transaction commits.
 */
@Service
@Profile("!migrate")
class MessageSendService {

    static final int MAX_BODY_BYTES = 65_536;

    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final ConversationSql conversationSql;
    private final MessageRepository messages;
    private final IdGenerator ids;
    private final Clock clock;

    MessageSendService(ConversationRepository conversations, ConversationMemberRepository members,
                       ConversationSql conversationSql, MessageRepository messages, IdGenerator ids, Clock clock) {
        this.conversations = conversations;
        this.members = members;
        this.conversationSql = conversationSql;
        this.messages = messages;
        this.ids = ids;
        this.clock = clock;
    }

    /** @throws CommandRejectedException for a command that can never succeed (nothing is written) */
    @Transactional
    public SendResult send(UUID senderId, InboundMessageCommand command) {
        validateShape(command);
        UUID conversationId = command.conversationId();

        // Before any counter changes, so a retried send never takes a second seq (D24).
        Optional<Message> existing = messages.findByConversationIdAndSenderIdAndClientMsgId(
                conversationId, senderId, command.clientMsgId());
        if (existing.isPresent()) {
            return new SendResult(existing.get(), members.findActiveUserIds(conversationId), true);
        }

        // Same lock as membership changes: a removal that committed first is seen here, one that comes
        // later waits until this message has its seq.
        if (conversations.findForUpdate(conversationId).isEmpty()) {
            throw new CommandRejectedException(Rejection.NOT_A_MEMBER, "Not a member of this conversation");
        }
        ConversationMember sender = members.findById(new ConversationMemberId(conversationId, senderId))
                .filter(ConversationMember::isActive)
                .orElseThrow(() -> new CommandRejectedException(Rejection.NOT_A_MEMBER,
                        "Not a member of this conversation"));
        validateReply(command, sender);

        Instant now = clock.instant();
        UUID messageId = ids.newId();
        SeqAllocation allocation = conversationSql.allocateMessageSeq(conversationId, messageId, senderId, now);
        Message message = Message.builder()
                .conversationId(conversationId)
                .messageId(messageId)
                .seq(allocation.seq())
                .senderId(senderId)
                .clientMsgId(command.clientMsgId())
                .type(MessageType.TEXT)
                .body(command.body())
                .replyToMessageId(command.replyToMessageId())
                .sentAt(now)
                .build();
        message.touch(allocation.eventSeq());
        messages.save(message);
        // The sender has read everything up to their own message (D36).
        conversationSql.advanceRead(conversationId, senderId, allocation.seq(), now);

        return new SendResult(message, members.findActiveUserIds(conversationId), false);
    }

    private static void validateShape(InboundMessageCommand command) {
        if (!InboundMessageCommand.OP_SEND.equals(command.op()) || command.clientMsgId() == null
                || command.conversationId() == null) {
            throw new CommandRejectedException(Rejection.INVALID_MESSAGE, "op, clientMsgId and conversationId are required");
        }
        if ((command.uploadIds() != null && !command.uploadIds().isEmpty())
                || !MessageType.TEXT.name().equals(command.type())) {
            throw new CommandRejectedException(Rejection.UNSUPPORTED_TYPE, "Only TEXT messages are supported");
        }
        String body = command.body();
        if (body == null || body.isBlank()) {
            throw new CommandRejectedException(Rejection.INVALID_MESSAGE, "body must not be empty");
        }
        if (body.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
            throw new CommandRejectedException(Rejection.INVALID_MESSAGE,
                    "body must be at most " + MAX_BODY_BYTES + " bytes");
        }
    }

    private void validateReply(InboundMessageCommand command, ConversationMember sender) {
        UUID replyTo = command.replyToMessageId();
        if (replyTo == null) {
            return;
        }
        boolean visible = messages.findById(new MessageId(command.conversationId(), replyTo))
                .filter(m -> !m.isDeleted() && sender.canSee(m.getSeq()))
                .isPresent();
        if (!visible) {
            throw new CommandRejectedException(Rejection.INVALID_REPLY, "replyToMessageId is not a visible message");
        }
    }
}
