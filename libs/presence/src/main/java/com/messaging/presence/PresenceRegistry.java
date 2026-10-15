package com.messaging.presence;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Which gateway pod holds each open connection of a user. Entries are leases: the gateway registers a
 * connection, renews it with {@link #heartbeat} well within the TTL, and deregisters it on close. A crashed
 * pod's entries simply expire. See docs/architecture/06-presence-and-routing.md.
 */
public interface PresenceRegistry {

    void register(UUID userId, PresenceEntry entry);

    /** Renews every connection held by {@code gatewayId} in one round trip. */
    void heartbeat(String gatewayId, Collection<LocalConnection> connections);

    void deregister(UUID userId, PresenceEntry entry);

    /** Live (non-expired) connections of one user. */
    List<PresenceEntry> lookup(UUID userId);

    /**
     * Live connections of many users in one pipelined round trip (group fan-out, D25). Users without a live
     * connection map to an empty list.
     */
    Map<UUID, List<PresenceEntry>> lookupAll(Collection<UUID> userIds);
}
