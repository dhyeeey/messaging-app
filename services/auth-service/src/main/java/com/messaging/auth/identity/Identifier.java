package com.messaging.auth.identity;

import com.messaging.common.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** A normalized login identifier: lowercase username or email. */
public record Identifier(IdentifierKind kind, String value) {

    public ApiException accountNotFound() {
        String field = kind == IdentifierKind.EMAIL ? "email address" : "username";
        return new ApiException(HttpStatus.NOT_FOUND, "ACCOUNT_NOT_FOUND", "No account found with that " + field + ".");
    }
}
