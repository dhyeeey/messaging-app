package com.messaging.auth.session;

import java.util.UUID;

/** Client-supplied device description; {@code deviceId} is generated once by the client and persisted. */
public record DeviceInfo(UUID deviceId, String name, DevicePlatform platform) {
}
