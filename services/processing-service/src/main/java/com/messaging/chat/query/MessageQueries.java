package com.messaging.chat.query;

import com.messaging.chat.conversation.ConversationAccess;
import com.messaging.chat.domain.ConversationMember;
import com.messaging.chat.domain.ConversationRepository;
import com.messaging.chat.domain.Message;
import com.messaging.chat.domain.MessageId;
import com.messaging.chat.domain.MessageRepository;
import com.messaging.common.web.error.ApiException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * History and incremental sync of one conversation, clamped to what the caller may see: messages with
 * {@code joinedSeq < seq <= leftSeq} (D32). Former members keep read access up to the point they left.
 */
@Component
public class MessageQueries {

    private final ConversationAccess access;
    private final ConversationRepository conversations;
    private final MessageRepository messages;

    MessageQueries(ConversationAccess access, ConversationRepository conversations, MessageRepository messages) {
        this.access = access;
        this.conversations = conversations;
        this.messages = messages;
    }

    /** Messages in ascending {@code seq}. {@code hasMore} means older (before) or newer (after) messages exist. */
    public record HistoryPage(List<MessageView> messages, boolean hasMore) {
    }

    /**
     * @param nextSinceEventSeq pass back as {@code sinceEventSeq}; once {@code hasMore} is false it is the
     *                          conversation's event position at the time of the call
     */
    public record ChangesPage(List<MessageView> messages, boolean hasMore, long nextSinceEventSeq) {
    }

    /** Without {@code before}/{@code after} returns the newest page. */
    public HistoryPage history(UUID userId, UUID conversationId, Long before, Long after, int limit) {
        if (before != null && after != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Use either before or after, not both.");
        }
        ConversationMember member = access.requireMember(conversationId, userId);
        long minSeq = member.getJoinedSeq();
        long maxSeq = member.getLeftSeq() == null ? Long.MAX_VALUE : member.getLeftSeq();

        if (after != null) {
            List<Message> rows = messages.pageAfter(conversationId, Math.max(after, minSeq), maxSeq, Limit.of(limit + 1));
            boolean hasMore = rows.size() > limit;
            return new HistoryPage(views(hasMore ? rows.subList(0, limit) : rows), hasMore);
        }
        long beforeSeq = before == null ? Long.MAX_VALUE : before;
        if (maxSeq != Long.MAX_VALUE) {
            beforeSeq = Math.min(beforeSeq, maxSeq + 1);
        }
        List<Message> rows = messages.pageBefore(conversationId, minSeq, beforeSeq, Limit.of(limit + 1));
        boolean hasMore = rows.size() > limit;
        List<Message> page = new ArrayList<>(hasMore ? rows.subList(0, limit) : rows);
        Collections.reverse(page);
        return new HistoryPage(views(page), hasMore);
    }

    /**
     * One message the caller may see; used to resolve reply quotes and jump targets outside the loaded window.
     * Soft-deleted messages are not returned (D61); use {@link #changes} for tombstones after a missed live
     * {@code msg.deleted}.
     */
    public MessageView message(UUID userId, UUID conversationId, UUID messageId) {
        ConversationMember member = access.requireMember(conversationId, userId);
        long maxSeq = member.getLeftSeq() == null ? Long.MAX_VALUE : member.getLeftSeq();
        return messages.findById(new MessageId(conversationId, messageId))
                .filter(m -> !m.isDeleted() && m.getSeq() > member.getJoinedSeq() && m.getSeq() <= maxSeq)
                .map(MessageView::of)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "MESSAGE_NOT_FOUND", "Message not found."));
    }

    /**
     * Messages created, edited, deleted or reacted to after {@code sinceEventSeq}, in event order (D18).
     * Includes tombstones so a client that missed {@code msg.deleted} can drop the bubble. History pages omit
     * deleted rows. The conversation's event position is read before the messages: events are committed in
     * order (the conversation row lock is held until commit), so everything up to that position is already visible.
     */
    public ChangesPage changes(UUID userId, UUID conversationId, long sinceEventSeq, int limit) {
        ConversationMember member = access.requireMember(conversationId, userId);
        long lastEventSeq = conversations.findById(conversationId)
                .orElseThrow(ConversationAccess::notFound)
                .getLastEventSeq();
        long maxSeq = member.getLeftSeq() == null ? Long.MAX_VALUE : member.getLeftSeq();

        List<Message> rows = messages.changesAfter(conversationId, sinceEventSeq, member.getJoinedSeq(), maxSeq,
                Limit.of(limit + 1));
        boolean hasMore = rows.size() > limit;
        List<Message> page = hasMore ? rows.subList(0, limit) : rows;
        long next = page.isEmpty() ? sinceEventSeq : page.getLast().getModSeq();
        if (!hasMore) {
            next = Math.max(next, Math.max(sinceEventSeq, lastEventSeq));
        }
        return new ChangesPage(views(page), hasMore, next);
    }

    private static List<MessageView> views(List<Message> rows) {
        return rows.stream().map(MessageView::of).toList();
    }
}
