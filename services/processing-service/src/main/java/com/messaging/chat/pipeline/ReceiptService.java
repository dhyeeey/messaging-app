package com.messaging.chat.pipeline;

import com.messaging.chat.domain.Conversation;
import com.messaging.chat.domain.ConversationMember;
import com.messaging.chat.domain.ConversationMemberId;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.ConversationSql;
import com.messaging.common.kafka.command.InboundReceiptCommand;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies {@code receipt.delivered} / {@code receipt.read}: cursors on {@code conversation_members} only move
 * forward (atomic conditional UPDATE, D9) and never past what the member can see. Receipts of one
 * conversation share a partition, so they are applied one at a time.
 */
@Service
@Profile("!migrate")
class ReceiptService {

    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final ConversationSql conversationSql;
    private final Clock clock;

    ReceiptService(ConversationRepository conversations, ConversationMemberRepository members,
                   ConversationSql conversationSql, Clock clock) {
        this.conversations = conversations;
        this.members = members;
        this.conversationSql = conversationSql;
        this.clock = clock;
    }

    /** @return the new cursors, or empty if nothing changed (invalid, not a member, or already there) */
    @Transactional
    public Optional<ReceiptResult> apply(UUID userId, InboundReceiptCommand command) {
        boolean read = InboundReceiptCommand.OP_READ.equals(command.op());
        if ((!read && !InboundReceiptCommand.OP_DELIVERED.equals(command.op()))
                || command.conversationId() == null || command.seq() < 1) {
            return Optional.empty();
        }
        UUID conversationId = command.conversationId();
        Optional<ConversationMember> found = members.findById(new ConversationMemberId(conversationId, userId));
        Optional<Conversation> conversation = conversations.findById(conversationId);
        if (found.isEmpty() || conversation.isEmpty()) {
            return Optional.empty();
        }
        ConversationMember member = found.get();
        long visibleMax = member.getLeftSeq() != null ? member.getLeftSeq() : conversation.get().getLastSeq();
        long seq = Math.min(command.seq(), visibleMax);
        if (seq <= member.getJoinedSeq()) {
            return Optional.empty();
        }

        Instant now = clock.instant();
        long deliveredSeq;
        long readSeq;
        if (read) {
            if (conversationSql.advanceRead(conversationId, userId, seq, now) == 0) {
                return Optional.empty();
            }
            readSeq = seq;
            deliveredSeq = Math.max(member.getLastDeliveredSeq(), seq);
        } else {
            if (conversationSql.advanceDelivered(conversationId, userId, seq, now) == 0) {
                return Optional.empty();
            }
            deliveredSeq = seq;
            readSeq = member.getLastReadSeq();
        }
        return Optional.of(new ReceiptResult(conversationId, userId, deliveredSeq, readSeq,
                members.findActiveUserIds(conversationId)));
    }
}
