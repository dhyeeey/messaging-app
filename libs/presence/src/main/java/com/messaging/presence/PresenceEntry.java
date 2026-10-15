package com.messaging.presence;

/**
 * One open WebSocket connection of a user: which device, on which gateway pod, under which connection id.
 * Stored as the sorted-set member {@code deviceId|gatewayId|connId}, so none of the parts may contain {@code |}.
 */
public record PresenceEntry(String deviceId, String gatewayId, String connId) {

    private static final String SEPARATOR = "|";

    public PresenceEntry {
        requireNoSeparator(deviceId, "deviceId");
        requireNoSeparator(gatewayId, "gatewayId");
        requireNoSeparator(connId, "connId");
    }

    String member() {
        return deviceId + SEPARATOR + gatewayId + SEPARATOR + connId;
    }

    /** @return the entry, or {@code null} for a member that is not in the expected format */
    static PresenceEntry parse(String member) {
        String[] parts = member.split("\\|", -1);
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            return null;
        }
        return new PresenceEntry(parts[0], parts[1], parts[2]);
    }

    private static void requireNoSeparator(String value, String name) {
        if (value == null || value.isEmpty() || value.contains(SEPARATOR)) {
            throw new IllegalArgumentException(name + " must be non-empty and must not contain '|'");
        }
    }
}
