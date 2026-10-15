package com.messaging.common.kafka;

/**
 * A record that can never be processed (malformed value, missing headers). The error handler sends it to
 * the DLQ immediately instead of retrying.
 */
public class NonRetryableRecordException extends RuntimeException {

    public NonRetryableRecordException(String message) {
        super(message);
    }

    public NonRetryableRecordException(String message, Throwable cause) {
        super(message, cause);
    }
}
