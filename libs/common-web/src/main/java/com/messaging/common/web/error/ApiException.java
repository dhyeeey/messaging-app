package com.messaging.common.web.error;

import org.springframework.http.HttpStatus;

/**
 * Business error returned to clients as an RFC 9457 problem detail. {@code code} is a stable,
 * machine-readable identifier (e.g. {@code USERNAME_TAKEN}); {@code message} is safe to show to users.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
