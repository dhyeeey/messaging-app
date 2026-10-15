package com.messaging.gateway.connection;

import com.messaging.gateway.handshake.ClientIdentity;
import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

/**
 * One open socket. Outbound frames go through a bounded queue drained by a single virtual thread (D48), so
 * callers (Valkey event loop, Kafka callbacks, the inbound thread) never block on a slow client and frames
 * reach the client in the order they were queued. A full queue closes the socket as a slow consumer.
 */
public final class Connection {

    private static final Logger log = LoggerFactory.getLogger(Connection.class);

    public static final String ATTRIBUTE = Connection.class.getName();
    public static final CloseStatus SLOW_CONSUMER = CloseStatus.POLICY_VIOLATION.withReason("slow consumer");
    public static final CloseStatus SESSION_REVOKED = new CloseStatus(4401, "session revoked");

    private static final long POLL_MS = 1000;

    private final ClientIdentity identity;
    private final String connId;
    private final WebSocketSession session;
    private final BlockingQueue<String> outbound;
    private volatile boolean closed;

    Connection(ClientIdentity identity, String connId, WebSocketSession session, int queueSize) {
        this.identity = identity;
        this.connId = connId;
        this.session = session;
        this.outbound = new ArrayBlockingQueue<>(queueSize);
    }

    void start() {
        Thread.ofVirtual().name("ws-out-" + connId).start(this::drain);
    }

    public ClientIdentity identity() {
        return identity;
    }

    public String connId() {
        return connId;
    }

    public boolean isOpen() {
        return !closed && session.isOpen();
    }

    /** Queues a serialized frame; never blocks. */
    public void send(String frame) {
        if (closed) {
            return;
        }
        if (!outbound.offer(frame)) {
            log.info("Closing slow consumer {}", connId);
            close(SLOW_CONSUMER);
        }
    }

    /** Closes the socket; cleanup happens in the handler's {@code afterConnectionClosed}. */
    public void close(CloseStatus status) {
        if (closed) {
            return;
        }
        closed = true;
        try {
            session.close(status);
        } catch (IOException | RuntimeException e) {
            log.debug("Closing {} failed: {}", connId, e.getMessage());
        }
    }

    /** The socket is already closed (by the client or the container); stops the writer. */
    void markClosed() {
        closed = true;
        outbound.clear();
    }

    private void drain() {
        try {
            while (!closed) {
                String frame = outbound.poll(POLL_MS, TimeUnit.MILLISECONDS);
                if (frame != null && !closed) {
                    session.sendMessage(new TextMessage(frame));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException e) {
            log.debug("Write to {} failed: {}", connId, e.getMessage());
            close(CloseStatus.SESSION_NOT_RELIABLE);
        }
    }
}
