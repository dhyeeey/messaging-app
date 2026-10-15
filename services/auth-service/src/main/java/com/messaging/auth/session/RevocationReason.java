package com.messaging.auth.session;

public enum RevocationReason {
    LOGOUT,
    LOGOUT_ALL,
    SESSION_REVOKED,
    PASSWORD_RESET,
    REFRESH_TOKEN_REUSE,
    DEVICE_REPLACED,
    DEVICE_LIMIT
}
