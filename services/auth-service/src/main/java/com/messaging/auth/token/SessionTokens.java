package com.messaging.auth.token;

import com.messaging.auth.identity.User;
import com.messaging.auth.session.DeviceSession;
import org.springframework.stereotype.Component;

@Component
public class SessionTokens {

    private final JwtIssuer jwtIssuer;

    public SessionTokens(JwtIssuer jwtIssuer) {
        this.jwtIssuer = jwtIssuer;
    }

    public AuthResult issue(User user, DeviceSession session, String refreshToken) {
        AccessToken accessToken = jwtIssuer.issue(user.getId(), session.getId(), session.getDeviceId());
        return new AuthResult(user, session, accessToken, refreshToken);
    }
}
