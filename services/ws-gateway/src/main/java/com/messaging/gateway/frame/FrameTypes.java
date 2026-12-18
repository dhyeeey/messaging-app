package com.messaging.gateway.frame;

/** Frame types ({@code t}) the gateway handles itself; see docs/architecture/09-websocket-protocol.md. */
public final class FrameTypes {

    public static final String PING = "ping";
    public static final String PONG = "pong";
    public static final String AUTH_OK = "auth.ok";
    public static final String ERROR = "error";
    public static final String RESYNC = "resync";
    public static final String MSG_SEND = "msg.send";
    public static final String MSG_DELETE = "msg.delete";
    public static final String RECEIPT_DELIVERED = "receipt.delivered";
    public static final String RECEIPT_READ = "receipt.read";

    private FrameTypes() {
    }
}
