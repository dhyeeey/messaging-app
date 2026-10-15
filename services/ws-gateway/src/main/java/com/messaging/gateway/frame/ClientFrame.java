package com.messaging.gateway.frame;

import tools.jackson.databind.JsonNode;

/** A frame received from a client; {@code d} is bound to a payload record once {@code t} is known. */
public record ClientFrame(Integer v, String t, String id, JsonNode d) {

    public static final int VERSION = 1;
    public static final int MAX_ID_LENGTH = 64;

    public boolean isWellFormed() {
        return v != null && v == VERSION && t != null && !t.isBlank()
                && id != null && !id.isBlank() && id.length() <= MAX_ID_LENGTH;
    }
}
