package com.messaging.gateway.frame;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.messaging.common.core.id.IdGenerator;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Builds and serializes the frames the gateway originates ({@code auth.ok}, {@code pong}, {@code error}). */
@Component
public class FrameWriter {

    private final IdGenerator ids;
    private final Clock clock;
    private final JsonMapper json;

    FrameWriter(IdGenerator ids, Clock clock, JsonMapper json) {
        this.ids = ids;
        this.clock = clock;
        this.json = json;
    }

    public String authOk(UUID userId, String deviceId, String connId) {
        return write(FrameTypes.AUTH_OK, new AuthOk(userId, deviceId, connId));
    }

    public String pong() {
        return write(FrameTypes.PONG, Map.of());
    }

    /** Live deliveries may have been missed; the client should catch up via REST sync. */
    public String resync() {
        return write(FrameTypes.RESYNC, Map.of());
    }

    public String error(ErrorCode code, String message, String frameId, UUID clientMsgId, UUID conversationId) {
        return write(FrameTypes.ERROR, new ErrorPayload(code.name(), message, frameId, clientMsgId, conversationId));
    }

    private String write(String type, Object payload) {
        return json.writeValueAsString(new ServerFrame(ClientFrame.VERSION, type, ids.newId().toString(),
                clock.millis(), payload));
    }

    record AuthOk(UUID userId, String deviceId, String connId) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ErrorPayload(String code, String message, String frameId, UUID clientMsgId, UUID conversationId) {
    }
}
