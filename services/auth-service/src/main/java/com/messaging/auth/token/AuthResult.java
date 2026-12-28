package com.messaging.auth.token;

import com.messaging.auth.identity.User;
import com.messaging.auth.session.DeviceSession;

/**
 * Outcome of a successful login, sign-up or refresh. {@code refreshToken} is null when the client keeps its
 * current cookie (refresh within the grace window).
 */
public record AuthResult(User user, DeviceSession session, AccessToken accessToken, String refreshToken) {
}
