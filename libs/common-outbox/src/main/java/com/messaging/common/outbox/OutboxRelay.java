package com.messaging.common.outbox;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes outbox rows to Kafka. Each batch is claimed with {@code FOR UPDATE SKIP LOCKED}, sent, and marked
 * published in the same transaction, so several pods can relay in parallel without sending a row twice in
 * the normal case. Delivery is at least once: a crash after sending but before commit resends the batch,
 * so consumers must be idempotent (records carry an {@code event-id} header). Ordering is only guaranteed
 * per key within one pod; with several pods, events of the same key may be published out of order.
 */
public class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private static final Pattern TABLE_NAME = Pattern.compile("^[a-z_][a-z0-9_]*\\.[a-z_][a-z0-9_]*$");
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration ERROR_BACKOFF = Duration.ofSeconds(5);
    private static final Duration CLEANUP_INTERVAL = Duration.ofHours(1);
    private static final String EVENT_ID_HEADER = "event-id";
    private static final String EVENT_TYPE_HEADER = "event-type";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final KafkaTemplate<String, String> kafka;
    private final OutboxProperties properties;
    private final String selectSql;
    private final String markSql;
    private final String cleanupSql;

    private volatile boolean running;
    private Thread worker;
    private Instant nextCleanup = Instant.EPOCH;

    public OutboxRelay(JdbcClient jdbc, TransactionTemplate tx, KafkaTemplate<String, String> kafka,
                       OutboxProperties properties) {
        if (properties.table() == null || !TABLE_NAME.matcher(properties.table()).matches()) {
            throw new IllegalStateException("messaging.outbox.table must be 'schema.table', got: " + properties.table());
        }
        this.jdbc = jdbc;
        this.tx = tx;
        this.kafka = kafka;
        this.properties = properties;
        String table = properties.table();
        this.selectSql = """
                SELECT id, type, topic, message_key, payload::text AS payload
                FROM %s
                WHERE published_at IS NULL
                ORDER BY created_at
                LIMIT :limit
                FOR UPDATE SKIP LOCKED
                """.formatted(table);
        this.markSql = "UPDATE %s SET published_at = now() WHERE id IN (:ids)".formatted(table);
        this.cleanupSql = "DELETE FROM %s WHERE published_at < :before".formatted(table);
    }

    private record Row(UUID id, String type, String topic, String key, String payload) {
    }

    @Override
    public void start() {
        running = true;
        worker = Thread.ofVirtual().name("outbox-relay").start(this::loop);
        log.info("Outbox relay started for {}", properties.table());
    }

    @Override
    public void stop() {
        running = false;
        Thread thread = worker;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(SEND_TIMEOUT.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void loop() {
        while (running) {
            try {
                int sent = relayBatch();
                cleanupIfDue();
                if (sent < properties.batchSize()) {
                    Thread.sleep(properties.pollInterval());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                log.warn("Outbox relay batch failed, retrying in {}: {}", ERROR_BACKOFF, e.getMessage());
                try {
                    Thread.sleep(ERROR_BACKOFF);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private int relayBatch() {
        Integer sent = tx.execute(status -> {
            List<Row> rows = jdbc.sql(selectSql)
                    .param("limit", properties.batchSize())
                    .query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getString("type"),
                            rs.getString("topic"), rs.getString("message_key"), rs.getString("payload")))
                    .list();
            if (rows.isEmpty()) {
                return 0;
            }
            List<CompletableFuture<?>> futures = new ArrayList<>(rows.size());
            for (Row row : rows) {
                ProducerRecord<String, String> record = new ProducerRecord<>(row.topic(), row.key(), row.payload());
                record.headers().add(EVENT_ID_HEADER, row.id().toString().getBytes(StandardCharsets.UTF_8));
                record.headers().add(EVENT_TYPE_HEADER, row.type().getBytes(StandardCharsets.UTF_8));
                futures.add(kafka.send(record));
            }
            try {
                CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                        .get(SEND_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while publishing outbox batch", e);
            } catch (Exception e) {
                throw new IllegalStateException("Publishing outbox batch failed", e);
            }
            jdbc.sql(markSql).param("ids", rows.stream().map(Row::id).toList()).update();
            return rows.size();
        });
        return sent == null ? 0 : sent;
    }

    private void cleanupIfDue() {
        Instant now = Instant.now();
        if (now.isBefore(nextCleanup)) {
            return;
        }
        nextCleanup = now.plus(CLEANUP_INTERVAL);
        OffsetDateTime before = now.minus(properties.retention()).atOffset(ZoneOffset.UTC);
        int deleted = jdbc.sql(cleanupSql).param("before", before).update();
        if (deleted > 0) {
            log.info("Deleted {} published outbox rows from {}", deleted, properties.table());
        }
    }
}
