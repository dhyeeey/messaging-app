package com.messaging.chat.pipeline;

import com.messaging.common.core.id.IdGenerator;
import java.time.Clock;
import org.springframework.stereotype.Component;

@Component
class FrameFactory {

    private final IdGenerator ids;
    private final Clock clock;

    FrameFactory(IdGenerator ids, Clock clock) {
        this.ids = ids;
        this.clock = clock;
    }

    Frame create(String type, Object payload) {
        return new Frame(Frame.VERSION, type, ids.newId().toString(), clock.millis(), payload);
    }
}
