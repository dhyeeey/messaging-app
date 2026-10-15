package com.messaging.auth.token;

import com.messaging.auth.config.AuthProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;

/**
 * The refresh token travels only in an {@code HttpOnly; SameSite=Strict} cookie scoped to {@code /auth},
 * so page scripts cannot read it and other origins cannot send it.
 */
@Component
public class RefreshCookie {

    private final AuthProperties.Cookie config;
    private final Duration maxAge;

    public RefreshCookie(AuthProperties properties) {
        this.config = properties.cookie();
        this.maxAge = properties.refreshTokenTtl();
    }

    public String read(HttpServletRequest request) {
        Cookie cookie = WebUtils.getCookie(request, config.name());
        return cookie == null || cookie.getValue().isBlank() ? null : cookie.getValue();
    }

    public HttpHeaders set(String refreshToken) {
        return header(build(refreshToken, maxAge));
    }

    public HttpHeaders clear() {
        return header(build("", Duration.ZERO));
    }

    private ResponseCookie build(String value, Duration age) {
        return ResponseCookie.from(config.name(), value)
                .httpOnly(true)
                .secure(config.secure())
                .sameSite("Strict")
                .path(config.path())
                .maxAge(age)
                .build();
    }

    private static HttpHeaders header(ResponseCookie cookie) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.SET_COOKIE, cookie.toString());
        return headers;
    }
}
