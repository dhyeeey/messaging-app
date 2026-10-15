package com.messaging.gateway.frame;

/** Error codes the gateway sends itself (the worker sends the domain ones); schema {@code ws/error.v1}. */
public enum ErrorCode {
    /** Malformed frame or payload. */
    INVALID_MESSAGE,
    /** Frame type the gateway does not handle (yet). */
    UNSUPPORTED_TYPE,
    /** Kafka did not accept the command; the client retries with the same {@code clientMsgId}. */
    UNAVAILABLE
}
