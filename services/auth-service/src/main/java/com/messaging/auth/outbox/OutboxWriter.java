package com.messaging.auth.outbox;

import com.messaging.common.core.id.IdGenerator;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Appends an event to the outbox in the caller's transaction, so it is published only if the change commits. */
@Component
public class OutboxWriter {

    private final OutboxEventRepository repository;
    private final JsonMapper json;
    private final IdGenerator ids;
    private final Clock clock;

    public OutboxWriter(OutboxEventRepository repository, JsonMapper json, IdGenerator ids, Clock clock) {
        this.repository = repository;
        this.json = json;
        this.ids = ids;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(UUID eventId, UUID aggregateId, String type, String topic, String key, Object payload) {
        repository.save(new OutboxEvent(eventId, aggregateId, type, topic, key,
                json.writeValueAsString(payload), clock.instant()));
    }

    public UUID newEventId() {
        return ids.newId();
    }
}
