package com.messaging.gateway.connection;

import com.messaging.common.core.id.IdGenerator;
import com.messaging.gateway.config.GatewayProperties;
import com.messaging.gateway.frame.ClientFrame;
import com.messaging.gateway.frame.ErrorCode;
import com.messaging.gateway.frame.FrameTypes;
import com.messaging.gateway.frame.FrameWriter;
import com.messaging.gateway.handshake.ClientIdentity;
import com.messaging.gateway.inbound.InboundForwarder;
import com.messaging.presence.PresenceEntry;
import com.messaging.presence.PresenceRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Socket lifecycle and client frames. The socket is already authenticated by the ticket handshake; the first
 * frame it receives is {@code auth.ok}. Presence is best effort: if Valkey is down the socket still works for
 * sending, it just receives no live deliveries until the next heartbeat succeeds.
 */
@Component
public class GatewayWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayWebSocketHandler.class);

    private final ConnectionRegistry connections;
    private final PresenceRegistry presence;
    private final InboundForwarder forwarder;
    private final FrameWriter frames;
    private final IdGenerator ids;
    private final JsonMapper json;
    private final GatewayProperties properties;

    GatewayWebSocketHandler(ConnectionRegistry connections, PresenceRegistry presence, InboundForwarder forwarder,
                            FrameWriter frames, IdGenerator ids, JsonMapper json, GatewayProperties properties) {
        this.connections = connections;
        this.presence = presence;
        this.forwarder = forwarder;
        this.frames = frames;
        this.ids = ids;
        this.json = json;
        this.properties = properties;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        if (!(session.getAttributes().get(ClientIdentity.ATTRIBUTE) instanceof ClientIdentity identity)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        Connection connection = new Connection(identity, ids.newId().toString(), session,
                properties.outboundQueueSize());
        session.getAttributes().put(Connection.ATTRIBUTE, connection);
        connections.add(connection);
        connection.start();
        try {
            presence.register(identity.userId(), entry(connection));
        } catch (RuntimeException e) {
            log.warn("Presence register failed for {}: {}", connection.connId(), e.getMessage());
        }
        connection.send(frames.authOk(identity.userId(), identity.deviceId(), connection.connId()));
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        if (!(session.getAttributes().get(Connection.ATTRIBUTE) instanceof Connection connection)) {
            return;
        }
        ClientFrame frame;
        try {
            frame = json.readValue(message.getPayload(), ClientFrame.class);
        } catch (JacksonException e) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "Malformed frame", null, null, null));
            return;
        }
        if (frame == null || !frame.isWellFormed()) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "Frame needs v=1, t and id",
                    frame == null ? null : frame.id(), null, null));
            return;
        }
        switch (frame.t()) {
            case FrameTypes.PING -> connection.send(frames.pong());
            case FrameTypes.MSG_SEND -> forwarder.messageSend(connection, frame);
            case FrameTypes.MSG_DELETE -> forwarder.messageDelete(connection, frame);
            case FrameTypes.RECEIPT_DELIVERED, FrameTypes.RECEIPT_READ -> forwarder.receipt(connection, frame);
            default -> connection.send(frames.error(ErrorCode.UNSUPPORTED_TYPE,
                    "Unsupported frame type", frame.id(), null, null));
        }
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.debug("Transport error on {}: {}", session.getId(), exception.getMessage());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        if (!(session.getAttributes().get(Connection.ATTRIBUTE) instanceof Connection connection)) {
            return;
        }
        connection.markClosed();
        connections.remove(connection);
        try {
            presence.deregister(connection.identity().userId(), entry(connection));
        } catch (RuntimeException e) {
            log.warn("Presence deregister failed for {}: {}", connection.connId(), e.getMessage());
        }
    }

    private PresenceEntry entry(Connection connection) {
        return new PresenceEntry(connection.identity().deviceId(), properties.id(), connection.connId());
    }
}
