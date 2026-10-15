package com.messaging.common.core.id;

import java.util.UUID;

/**
 * Generates primary keys. All ids in the platform are UUIDv7 (time-ordered), assigned by the application
 * before insert so they are known without a database round trip.
 */
public interface IdGenerator {

    UUID newId();
}
