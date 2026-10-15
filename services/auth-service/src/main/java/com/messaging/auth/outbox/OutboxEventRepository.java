package com.messaging.auth.outbox;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Write side only; rows are relayed to Kafka by {@code common-outbox}. */
public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {
}
