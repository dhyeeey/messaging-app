package com.messaging.chat.query;

import com.messaging.chat.conversation.ConversationAccess;
import com.messaging.chat.domain.ConversationMemberRepository;
import com.messaging.chat.domain.ConversationType;
import com.messaging.chat.domain.MemberRole;
import com.messaging.chat.domain.MessageType;
import com.messaging.common.web.error.ApiException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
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
import javax.sql.DataSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Read side for conversation lists and {@code /sync}. Plain SQL with keyset pagination (no OFFSET);
 * every query is scoped to the caller's own membership rows.
 */
@Component
public class ConversationQueries {

    /** Rows committed slightly before {@code serverTime} may become visible after the query; re-read them. */
    private static final Duration SYNC_OVERLAP = Duration.ofSeconds(5);
    private static final UUID MIN_UUID = new UUID(0, 0);
    /** Characters of a TEXT body returned in {@link LastMessagePreview#text()}. */
    static final int PREVIEW_CHARS = 160;

    private static final String SELECT = """
            SELECT c.id, c.type, c.title, c.last_seq, c.last_event_seq, c.last_message_id, c.last_message_at,
                   c.last_sender_id, c.created_at, c.updated_at,
                   m.role, m.joined_seq, m.left_seq, m.last_read_seq, m.last_delivered_seq, m.muted_until,
                   COALESCE(c.last_message_at, c.created_at) AS activity_at,
                   GREATEST(c.updated_at, m.updated_at) AS changed_at,
                   CASE WHEN c.type = 'DIRECT' THEN (
                       SELECT o.user_id FROM chat.conversation_members o
                       WHERE o.conversation_id = c.id AND o.user_id <> m.user_id
                       LIMIT 1)
                   END AS peer_user_id,
                   lm.id AS lm_id, lm.seq AS lm_seq, lm.sender_id AS lm_sender_id, lm.type AS lm_type,
                   lm.sent_at AS lm_sent_at, lm.edited_at IS NOT NULL AS lm_edited,
                   lm.deleted_at IS NOT NULL AS lm_deleted,
                   CASE WHEN lm.deleted_at IS NULL AND lm.type = 'TEXT' THEN left(lm.body, %d) END AS lm_text,
                   CASE WHEN lm.deleted_at IS NULL AND lm.type = 'SYSTEM' THEN lm.payload::text END AS lm_payload
            FROM chat.conversation_members m
            JOIN chat.conversations c ON c.id = m.conversation_id
            LEFT JOIN chat.messages lm
                   ON lm.conversation_id = c.id
                  AND lm.seq = CASE WHEN m.left_seq IS NOT NULL AND c.last_seq > m.left_seq
                                    THEN m.left_seq ELSE c.last_seq END
                  AND lm.seq > m.joined_seq
            WHERE m.user_id = :userId
            """.formatted(PREVIEW_CHARS);

    private final JdbcClient jdbc;
    private final ConversationMemberRepository members;
    private final Clock clock;
    private final JsonMapper json;

    ConversationQueries(DataSource dataSource, ConversationMemberRepository members, Clock clock, JsonMapper json) {
        this.jdbc = JdbcClient.create(dataSource);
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

    /** Active conversations, most recent activity first. */
    public ConversationPage list(UUID userId, String cursor, int limit) {
        String sql = SELECT + " AND m.left_seq IS NULL";
        JdbcClient.StatementSpec statement;
        if (cursor == null || cursor.isBlank()) {
            statement = jdbc.sql(sql + " ORDER BY activity_at DESC, c.id DESC LIMIT :limit");
        } else {
            Cursor after = Cursor.decode(cursor);
            statement = jdbc.sql(sql + """
                     AND (COALESCE(c.last_message_at, c.created_at), c.id) < (:cursorAt, :cursorId)
                    ORDER BY activity_at DESC, c.id DESC LIMIT :limit""")
                    .param("cursorAt", utc(after.at()))
                    .param("cursorId", after.id());
        }
        List<Row> rows = statement.param("userId", userId).param("limit", limit + 1).query(this::mapRow).list();
        boolean hasMore = rows.size() > limit;
        List<Row> page = hasMore ? rows.subList(0, limit) : rows;
        String next = hasMore ? new Cursor(page.getLast().activityAt(), page.getLast().view().id()).encode() : null;
        return new ConversationPage(page.stream().map(Row::view).toList(), next);
    }

    public ConversationDetail detail(UUID userId, UUID conversationId) {
        ConversationView view = jdbc.sql(SELECT + " AND m.conversation_id = :conversationId")
                .param("userId", userId)
                .param("conversationId", conversationId)
                .query(this::mapRow)
                .optional()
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
        List<Row> rows = jdbc.sql(SELECT + """
                 AND (GREATEST(c.updated_at, m.updated_at), c.id) > (:since, :afterId)
                ORDER BY changed_at, c.id LIMIT :limit""")
                .param("userId", userId)
                .param("since", utc(since == null ? Instant.EPOCH : since))
                .param("afterId", afterId == null ? MIN_UUID : afterId)
                .param("limit", limit + 1)
                .query(this::mapRow)
                .list();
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

    private Row mapRow(ResultSet rs, int rowNum) throws SQLException {
        long lastSeq = rs.getLong("last_seq");
        long joinedSeq = rs.getLong("joined_seq");
        Long leftSeq = (Long) rs.getObject("left_seq");
        long lastReadSeq = rs.getLong("last_read_seq");
        boolean active = leftSeq == null;
        // A former member must not learn about messages after they left.
        boolean hideLast = !active && lastSeq > leftSeq;
        long visibleLastSeq = hideLast ? leftSeq : lastSeq;
        long unread = Math.max(0, visibleLastSeq - Math.max(lastReadSeq, joinedSeq));

        ConversationView view = new ConversationView(
                rs.getObject("id", UUID.class),
                ConversationType.valueOf(rs.getString("type")),
                rs.getString("title"),
                rs.getObject("peer_user_id", UUID.class),
                visibleLastSeq,
                rs.getLong("last_event_seq"),
                hideLast ? null : rs.getObject("last_message_id", UUID.class),
                hideLast ? null : instant(rs, "last_message_at"),
                hideLast ? null : rs.getObject("last_sender_id", UUID.class),
                instant(rs, "created_at"),
                instant(rs, "updated_at"),
                MemberRole.valueOf(rs.getString("role")),
                active,
                joinedSeq,
                leftSeq,
                lastReadSeq,
                rs.getLong("last_delivered_seq"),
                unread,
                instant(rs, "muted_until"),
                preview(rs));
        return new Row(view, instant(rs, "activity_at"), instant(rs, "changed_at"));
    }

    private LastMessagePreview preview(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("lm_id", UUID.class);
        if (id == null) {
            return null;
        }
        String payload = rs.getString("lm_payload");
        return new LastMessagePreview(
                id,
                rs.getLong("lm_seq"),
                rs.getObject("lm_sender_id", UUID.class),
                MessageType.valueOf(rs.getString("lm_type")),
                rs.getString("lm_text"),
                payload == null ? null : json.readTree(payload),
                instant(rs, "lm_sent_at"),
                rs.getBoolean("lm_edited"),
                rs.getBoolean("lm_deleted"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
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
