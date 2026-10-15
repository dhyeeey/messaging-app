package com.messaging.common.security;

/** Custom claim names carried by access tokens, in addition to the registered ones. */
public final class TokenClaims {

    public static final String SESSION_ID = "sid";
    public static final String DEVICE_ID = "did";
    public static final String SCOPE = "scope";

    private TokenClaims() {
    }
}
