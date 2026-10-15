package com.messaging.gateway.frame;

/** Envelope of frames the gateway itself creates (contracts {@code schemas/ws/envelope.schema.json}). */
record ServerFrame(int v, String t, String id, long ts, Object d) {
}
