package com.messaging.gateway.presence;

import com.messaging.gateway.config.GatewayProperties;
import com.messaging.gateway.connection.Connection;
import com.messaging.gateway.connection.ConnectionRegistry;
import com.messaging.presence.LocalConnection;
import com.messaging.presence.PresenceEntry;
import com.messaging.presence.PresenceRegistry;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;

/**
 * Renews the presence lease of every open socket on this pod in one pipelined call per interval. On shutdown
 * (first lifecycle bean to stop) closes all sockets with 1012 so clients reconnect to another pod right away,
 * and removes their presence entries instead of waiting for the TTL.
 */
@Component
public class PresenceHeartbeat implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(PresenceHeartbeat.class);

    private final ConnectionRegistry connections;
    private final PresenceRegistry presence;
    private final GatewayProperties properties;
    private volatile ScheduledExecutorService scheduler;

    PresenceHeartbeat(ConnectionRegistry connections, PresenceRegistry presence, GatewayProperties properties) {
        this.connections = connections;
        this.presence = presence;
        this.properties = properties;
    }

    @Override
    public void start() {
        ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("presence-heartbeat").daemon(true).factory());
        long intervalMs = properties.heartbeatInterval().toMillis();
        executor.scheduleWithFixedDelay(this::renew, intervalMs, intervalMs, TimeUnit.MILLISECONDS);
        scheduler = executor;
    }

    @Override
    public void stop() {
        ScheduledExecutorService executor = scheduler;
        scheduler = null;
        if (executor != null) {
            executor.shutdownNow();
        }
        for (Connection connection : connections.all()) {
            connection.close(CloseStatus.SERVICE_RESTARTED);
            try {
                presence.deregister(connection.identity().userId(), new PresenceEntry(
                        connection.identity().deviceId(), properties.id(), connection.connId()));
            } catch (RuntimeException e) {
                log.debug("Presence deregister on shutdown failed: {}", e.getMessage());
            }
        }
    }

    @Override
    public boolean isRunning() {
        return scheduler != null;
    }

    @Override
    public int getPhase() {
        return SmartLifecycle.DEFAULT_PHASE;
    }

    private void renew() {
        List<LocalConnection> open = connections.all().stream()
                .filter(Connection::isOpen)
                .map(c -> new LocalConnection(c.identity().userId(), c.identity().deviceId(), c.connId()))
                .toList();
        if (open.isEmpty()) {
            return;
        }
        try {
            presence.heartbeat(properties.id(), open);
        } catch (RuntimeException e) {
            log.warn("Presence heartbeat for {} connections failed: {}", open.size(), e.getMessage());
        }
    }
}
