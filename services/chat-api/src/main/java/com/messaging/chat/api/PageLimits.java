package com.messaging.chat.api;

import com.messaging.common.web.error.ApiException;
import org.springframework.http.HttpStatus;

final class PageLimits {

    static final int DEFAULT = 50;

    private PageLimits() {
    }

    /** {@code null} means {@link #DEFAULT}; values above {@code max} are capped. */
    static int resolve(Integer requested, int max) {
        if (requested == null) {
            return Math.min(DEFAULT, max);
        }
        if (requested < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_LIMIT", "limit must be at least 1.");
        }
        return Math.min(requested, max);
    }
}
