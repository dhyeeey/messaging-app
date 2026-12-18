package com.messaging.chat.query;

import static com.messaging.chat.jooq.Tables.CONVERSATIONS;
import static com.messaging.chat.jooq.Tables.CONVERSATION_MEMBERS;
import static com.messaging.chat.jooq.Tables.MESSAGES;

import com.messaging.chat.conversation.ConversationAccess;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationType;
import com.messaging.chat.domain.MemberRole;
import com.messaging.chat.domain.MessageType;
import com.messaging.chat.jooq.tables.ConversationMembers;
import com.messaging.chat.jooq.tables.Conversations;
import com.messaging.chat.jooq.tables.Messages;
import com.messaging.common.web.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.SelectConditionStep;
import org.jooq.impl.DSL;
import org.jooq.impl.SQLDataType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Read side for conversation lists and {@code /sync}. Type-safe SQL with keyset pagination (no OFFSET);
 * every query is scoped to the caller's own membership rows.
 */
@Component
public class ConversationQueries {

    /** Rows committed slightly before {@code serverTime} may become visible after the query; re-read them. */
    private static final Duration SYNC_OVERLAP = Duration.ofSeconds(5);
    private static final UUID MIN_UUID = new UUID(0, 0);
    /** Characters of a TEXT body returned in {@link LastMessagePreview#text()}. */
    static final int PREVIEW_CHARS = 160;

    private final DSLContext dsl;
    private final ConversationMemberRepository members;
    private final Clock clock;
    private final JsonMapper json;

    ConversationQueries(DSLContext dsl, ConversationMemberRepository members, Clock clock, JsonMapper json) {
        this.dsl = dsl;
        this.members = members;
        this.clock = clock;
        this.json = json;
    }

    public record ConversationPage(List<ConversationView> conversations, String nextCursor) {
    }

    public record MemberView(UUID userId, MemberRole role, Instant joinedAt) {
    }

    public record ConversationDetail(ConversationView conversation, List<MemberView> members) {
    }

    public record SyncPage(List<ConversationView> conversations, boolean hasMore, Instant nextSince,
                           UUID nextAfterId, Instant serverTime) {
    }

    private record Row(ConversationView view, Instant activityAt, Instant changedAt) {
    }

    private record Aliases(Conversations c, ConversationMembers m, Messages lm) {
    }

    /** Active conversations, most recent activity first. */
    public ConversationPage list(UUID userId, String cursor, int limit) {
        Aliases a = aliases();
        SelectConditionStep<Record> where = scoped(a, userId).and(a.m.LEFT_SEQ.isNull());
        List<Row> rows;
        if (cursor == null || cursor.isBlank()) {
            rows = where.orderBy(activityAt(a).desc(), a.c.ID.desc())
                    .limit(limit + 1)
                    .fetch(this::mapRow);
        } else {
            Cursor after = Cursor.decode(cursor);
            rows = where.and(DSL.row(activityAt(a), a.c.ID).lt(DSL.row(utc(after.at()), after.id())))
                    .orderBy(activityAt(a).desc(), a.c.ID.desc())
                    .limit(limit + 1)
                    .fetch(this::mapRow);
        }
        boolean hasMore = rows.size() > limit;
        List<Row> page = hasMore ? rows.subList(0, limit) : rows;
        String next = hasMore ? new Cursor(page.getLast().activityAt(), page.getLast().view().id()).encode() : null;
        return new ConversationPage(page.stream().map(Row::view).toList(), next);
    }

    public ConversationDetail detail(UUID userId, UUID conversationId) {
        Aliases a = aliases();
        ConversationView view = scoped(a, userId)
                .and(a.m.CONVERSATION_ID.eq(conversationId))
                .fetchOptional(this::mapRow)
                .map(Row::view)
                .orElseThrow(ConversationAccess::notFound);
        List<MemberView> memberViews = view.active()
                ? members.findByConversationIdAndLeftSeqIsNull(conversationId).stream()
                        .map(m -> new MemberView(m.getUserId(), m.getRole(), m.getJoinedAt()))
                        .sorted(Comparator.comparing(MemberView::joinedAt))
                        .toList()
                : List.of();
        return new ConversationDetail(view, memberViews);
    }

    /**
     * Memberships (including ones the user has left) whose conversation or membership changed after
     * {@code since} (D19). Pages are ordered by change time; continue with {@code nextSince}/{@code nextAfterId}
     * while {@code hasMore}. The final page returns a {@code nextSince} slightly in the past, so a later call
     * may return a conversation again; clients apply results idempotently.
     */
    public SyncPage sync(UUID userId, Instant since, UUID afterId, int limit) {
        Instant serverTime = clock.instant();
        Aliases a = aliases();
        List<Row> rows = scoped(a, userId)
                .and(DSL.row(changedAt(a), a.c.ID).gt(DSL.row(
                        utc(since == null ? Instant.EPOCH : since),
                        afterId == null ? MIN_UUID : afterId)))
                .orderBy(changedAt(a), a.c.ID)
                .limit(limit + 1)
                .fetch(this::mapRow);
        boolean hasMore = rows.size() > limit;
        List<Row> page = hasMore ? rows.subList(0, limit) : rows;
        Instant nextSince;
        UUID nextAfterId;
        if (hasMore) {
            nextSince = page.getLast().changedAt();
            nextAfterId = page.getLast().view().id();
        } else {
            nextSince = serverTime.minus(SYNC_OVERLAP);
            nextAfterId = null;
        }
        return new SyncPage(page.stream().map(Row::view).toList(), hasMore, nextSince, nextAfterId, serverTime);
    }

    private Aliases aliases() {
        return new Aliases(CONVERSATIONS.as("c"), CONVERSATION_MEMBERS.as("m"), MESSAGES.as("lm"));
    }

    private SelectConditionStep<Record> scoped(Aliases a, UUID userId) {
        ConversationMembers o = CONVERSATION_MEMBERS.as("o");
        Field<UUID> peerUserId = DSL.when(a.c.TYPE.eq("DIRECT"),
                        DSL.field(dsl.select(o.USER_ID)
                                .from(o)
                                .where(o.CONVERSATION_ID.eq(a.c.ID).and(o.USER_ID.ne(a.m.USER_ID)))
                                .limit(1)))
                .as("peer_user_id");
        Field<Long> visibleSeq = DSL.when(a.m.LEFT_SEQ.isNotNull().and(a.c.LAST_SEQ.gt(a.m.LEFT_SEQ)), a.m.LEFT_SEQ)
                .otherwise(a.c.LAST_SEQ);
        // Newest non-deleted message the member may see (D61): soft-deletes must not leave an empty preview.
        Field<Long> previewSeq = dsl.select(DSL.max(MESSAGES.SEQ))
                .from(MESSAGES)
                .where(MESSAGES.CONVERSATION_ID.eq(a.c.ID)
                        .and(MESSAGES.DELETED_AT.isNull())
                        .and(MESSAGES.SEQ.gt(a.m.JOINED_SEQ))
                        .and(MESSAGES.SEQ.le(visibleSeq)))
                .asField();
        return dsl.select(
                        a.c.ID.as("id"),
                        a.c.TYPE.as("type"),
                        a.c.TITLE.as("title"),
                        a.c.LAST_SEQ.as("last_seq"),
                        a.c.LAST_EVENT_SEQ.as("last_event_seq"),
                        a.c.LAST_MESSAGE_ID.as("last_message_id"),
                        a.c.LAST_MESSAGE_AT.as("last_message_at"),
                        a.c.LAST_SENDER_ID.as("last_sender_id"),
                        a.c.CREATED_AT.as("created_at"),
                        a.c.UPDATED_AT.as("updated_at"),
                        a.m.ROLE.as("role"),
                        a.m.JOINED_SEQ.as("joined_seq"),
                        a.m.LEFT_SEQ.as("left_seq"),
                        a.m.LAST_READ_SEQ.as("last_read_seq"),
                        a.m.LAST_DELIVERED_SEQ.as("last_delivered_seq"),
                        a.m.MUTED_UNTIL.as("muted_until"),
                        activityAt(a).as("activity_at"),
                        changedAt(a).as("changed_at"),
                        peerUserId,
                        a.lm.ID.as("lm_id"),
                        a.lm.SEQ.as("lm_seq"),
                        a.lm.SENDER_ID.as("lm_sender_id"),
                        a.lm.TYPE.as("lm_type"),
                        a.lm.SENT_AT.as("lm_sent_at"),
                        a.lm.EDITED_AT.isNotNull().as("lm_edited"),
                        DSL.inline(false).as("lm_deleted"),
                        DSL.when(a.lm.TYPE.eq("TEXT"), DSL.left(a.lm.BODY, PREVIEW_CHARS)).as("lm_text"),
                        DSL.when(a.lm.TYPE.eq("SYSTEM"), DSL.cast(a.lm.PAYLOAD, SQLDataType.CLOB)).as("lm_payload"))
                .from(a.m)
                .join(a.c).on(a.c.ID.eq(a.m.CONVERSATION_ID))
                .leftJoin(a.lm).on(a.lm.CONVERSATION_ID.eq(a.c.ID).and(a.lm.SEQ.eq(previewSeq)))
                .where(a.m.USER_ID.eq(userId));
    }

    private static Field<OffsetDateTime> activityAt(Aliases a) {
        return DSL.coalesce(a.c.LAST_MESSAGE_AT, a.c.CREATED_AT);
    }

    private static Field<OffsetDateTime> changedAt(Aliases a) {
        return DSL.greatest(a.c.UPDATED_AT, a.m.UPDATED_AT);
    }

    private Row mapRow(Record rec) {
        long lastSeq = rec.get("last_seq", Long.class);
        long joinedSeq = rec.get("joined_seq", Long.class);
        Long leftSeq = rec.get("left_seq", Long.class);
        long lastReadSeq = rec.get("last_read_seq", Long.class);
        boolean active = leftSeq == null;
        // A former member must not learn about messages after they left.
        boolean hideLast = !active && lastSeq > leftSeq;
        long visibleLastSeq = hideLast ? leftSeq : lastSeq;
        long unread = Math.max(0, visibleLastSeq - Math.max(lastReadSeq, joinedSeq));

        ConversationView view = new ConversationView(
                rec.get("id", UUID.class),
                ConversationType.valueOf(rec.get("type", String.class)),
                rec.get("title", String.class),
                rec.get("peer_user_id", UUID.class),
                visibleLastSeq,
                rec.get("last_event_seq", Long.class),
                hideLast ? null : rec.get("last_message_id", UUID.class),
                hideLast ? null : instant(rec, "last_message_at"),
                hideLast ? null : rec.get("last_sender_id", UUID.class),
                instant(rec, "created_at"),
                instant(rec, "updated_at"),
                MemberRole.valueOf(rec.get("role", String.class)),
                active,
                joinedSeq,
                leftSeq,
                lastReadSeq,
                rec.get("last_delivered_seq", Long.class),
                unread,
                instant(rec, "muted_until"),
                preview(rec));
        return new Row(view, instant(rec, "activity_at"), instant(rec, "changed_at"));
    }

    private LastMessagePreview preview(Record rec) {
        UUID id = rec.get("lm_id", UUID.class);
        if (id == null) {
            return null;
        }
        String payload = rec.get("lm_payload", String.class);
        return new LastMessagePreview(
                id,
                rec.get("lm_seq", Long.class),
                rec.get("lm_sender_id", UUID.class),
                MessageType.valueOf(rec.get("lm_type", String.class)),
                rec.get("lm_text", String.class),
                payload == null ? null : json.readTree(payload),
                instant(rec, "lm_sent_at"),
                Boolean.TRUE.equals(rec.get("lm_edited", Boolean.class)),
                Boolean.TRUE.equals(rec.get("lm_deleted", Boolean.class)));
    }

    private static Instant instant(Record rec, String column) {
        OffsetDateTime value = rec.get(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    /** Opaque keyset cursor for the conversation list: {@code activityAt|conversationId}, base64url. */
    private record Cursor(Instant at, UUID id) {

        String encode() {
            String raw = at + "|" + id;
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        static Cursor decode(String value) {
            try {
                String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
                int bar = raw.indexOf('|');
                return new Cursor(Instant.parse(raw.substring(0, bar)), UUID.fromString(raw.substring(bar + 1)));
            } catch (IllegalArgumentException | DateTimeParseException | IndexOutOfBoundsException e) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "The cursor is not valid.");
            }
        }
    }
}
