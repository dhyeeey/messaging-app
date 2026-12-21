package com.messaging.auth.outbox;

import com.messaging.auth.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An event written in the same transaction as the state change and relayed to Kafka afterwards.
 * {@code payload} is the serialized JSON body sent as the Kafka record value.
 */
@Entity
@Table(schema = "identity", name = "outbox_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent extends BaseEntity<UUID> {

    @Id
    private UUID id;

    @Column(name = "aggregate_id", nullable = false, updatable = false)
    private UUID aggregateId;

    @Column(nullable = false, length = 64, updatable = false)
    private String type;

    @Column(nullable = false, length = 128, updatable = false)
    private String topic;

    @Column(name = "message_key", nullable = false, length = 128, updatable = false)
    private String messageKey;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb", updatable = false)
    private String payload;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    public OutboxEvent(UUID id, UUID aggregateId, String type, String topic, String messageKey,
                       String payload, Instant now) {
        this.id = id;
        this.aggregateId = aggregateId;
        this.type = type;
        this.topic = topic;
        this.messageKey = messageKey;
        this.payload = payload;
        this.createdAt = now;
    }
}
