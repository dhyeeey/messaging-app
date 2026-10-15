package com.messaging.presence;

import java.util.UUID;

/** A connection held by the calling gateway pod, as passed to {@link PresenceRegistry#heartbeat}. */
public record LocalConnection(UUID userId, String deviceId, String connId) {
}
