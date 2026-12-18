package com.messaging.gateway.handshake;

import java.util.UUID;

/** Who opened the socket, taken from the WS ticket that processing-service issued (D35). */
public record ClientIdentity(UUID userId, UUID sessionId, String deviceId) {

    /** WebSocket session attribute holding the identity after a successful handshake. */
    public static final String ATTRIBUTE = ClientIdentity.class.getName();
}
