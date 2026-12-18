package com.messaging.gateway.connection;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Sockets held by this pod, by connection id and by auth session (for revocation). */
@Component
public class ConnectionRegistry {

    private final Map<String, Connection> byConnId = new ConcurrentHashMap<>();
    private final Map<UUID, Set<String>> bySessionId = new ConcurrentHashMap<>();

    public ConnectionRegistry(MeterRegistry meters) {
        Gauge.builder("gateway.connections.active", this, registry -> registry.byConnId.size())
                .description("WebSocket connections held by this gateway pod")
                .register(meters);
    }

    void add(Connection connection) {
        byConnId.put(connection.connId(), connection);
        bySessionId.compute(connection.identity().sessionId(), (sid, ids) -> {
            Set<String> set = ids != null ? ids : ConcurrentHashMap.newKeySet();
            set.add(connection.connId());
            return set;
        });
    }

    void remove(Connection connection) {
        byConnId.remove(connection.connId());
        bySessionId.computeIfPresent(connection.identity().sessionId(), (sid, ids) -> {
            ids.remove(connection.connId());
            return ids.isEmpty() ? null : ids;
        });
    }

    public Connection get(String connId) {
        return byConnId.get(connId);
    }

    public List<Connection> bySession(UUID sessionId) {
        Set<String> ids = bySessionId.get(sessionId);
        if (ids == null) {
            return List.of();
        }
        return ids.stream().map(byConnId::get).filter(c -> c != null).toList();
    }

    public Collection<Connection> all() {
        return List.copyOf(byConnId.values());
    }
}
