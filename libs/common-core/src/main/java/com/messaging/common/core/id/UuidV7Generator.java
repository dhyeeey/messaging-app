package com.messaging.common.core.id;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;

/**
 * RFC 9562 UUID version 7: 48-bit Unix epoch milliseconds, version, 74 random bits, variant.
 * Ids sort by creation time (millisecond precision); order within one millisecond is random.
 */
public final class UuidV7Generator implements IdGenerator {

    private static final long VERSION_7 = 0x7000L;
    private static final long VARIANT_MASK = 0x3FFF_FFFF_FFFF_FFFFL;
    private static final long VARIANT_RFC_9562 = 0x8000_0000_0000_0000L;

    private final Clock clock;
    private final SecureRandom random;

    public UuidV7Generator(Clock clock) {
        this(clock, new SecureRandom());
    }

    UuidV7Generator(Clock clock, SecureRandom random) {
        this.clock = clock;
        this.random = random;
    }

    @Override
    public UUID newId() {
        long millis = clock.millis();
        byte[] bytes = new byte[10];
        random.nextBytes(bytes);

        long randA = ((bytes[0] & 0x0FL) << 8) | (bytes[1] & 0xFFL);
        long msb = ((millis & 0xFFFF_FFFF_FFFFL) << 16) | VERSION_7 | randA;

        long randB = 0;
        for (int i = 2; i < 10; i++) {
            randB = (randB << 8) | (bytes[i] & 0xFFL);
        }
        long lsb = (randB & VARIANT_MASK) | VARIANT_RFC_9562;

        return new UUID(msb, lsb);
    }
}
