package com.messaging.auth.api.dto;

import com.messaging.auth.session.DeviceInfo;
import com.messaging.auth.session.DevicePlatform;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** {@code deviceId} is generated once by the client (UUID) and kept in local storage. */
public record DeviceRequest(
        @NotNull UUID deviceId,
        @Size(max = 128) String name,
        DevicePlatform platform) {

    public DeviceInfo toDeviceInfo() {
        String trimmed = name == null || name.isBlank() ? null : name.strip();
        return new DeviceInfo(deviceId, trimmed, platform == null ? DevicePlatform.WEB : platform);
    }
}
