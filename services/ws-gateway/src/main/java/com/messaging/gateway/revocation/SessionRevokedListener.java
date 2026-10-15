package com.messaging.gateway.revocation;

import com.messaging.common.kafka.Topics;
import com.messaging.common.kafka.event.SessionRevokedEvent;
import com.messaging.gateway.connection.Connection;
import com.messaging.gateway.connection.ConnectionRegistry;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Closes sockets of revoked sessions (logout, device revoke, password reset...). Every pod uses its own consumer
 * group (D27) so each one sees every revocation, and starts at the latest offset: sockets opened before this pod
 * started do not exist here, and new sockets are checked against the denylist at handshake.
 */
@Component
class SessionRevokedListener {

    private static final Logger log = LoggerFactory.getLogger(SessionRevokedListener.class);

    private final ConnectionRegistry connections;
    private final JsonMapper json;

    SessionRevokedListener(ConnectionRegistry connections, JsonMapper json) {
        this.connections = connections;
        this.json = json;
    }

    @KafkaListener(topics = Topics.AUTH_SESSION_REVOKED, groupId = "ws-gateway-${messaging.gateway.id}",
            properties = "auto.offset.reset=latest")
    void onRecord(ConsumerRecord<String, String> record) {
        SessionRevokedEvent event;
        try {
            event = json.readValue(record.value(), SessionRevokedEvent.class);
        } catch (JacksonException | IllegalArgumentException e) {
            log.warn("Skipping malformed {} record at offset {}", record.topic(), record.offset());
            return;
        }
        if (event.sessionIds() == null) {
            return;
        }
        int closed = 0;
        for (UUID sessionId : event.sessionIds()) {
            for (Connection connection : connections.bySession(sessionId)) {
                connection.close(Connection.SESSION_REVOKED);
                closed++;
            }
        }
        if (closed > 0) {
            log.info("Closed {} sockets of revoked sessions ({})", closed, event.reason());
        }
    }
}
