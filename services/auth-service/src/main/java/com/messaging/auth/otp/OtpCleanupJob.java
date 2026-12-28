package com.messaging.auth.otp;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes challenges a day after they expired (kept briefly for troubleshooting). Safe to run on every pod
 * at once: concurrent deletes of the same rows are harmless.
 */
@Component
@Profile("!migrate")
class OtpCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(OtpCleanupJob.class);
    private static final Duration RETENTION = Duration.ofDays(1);

    private final OtpChallengeRepository challenges;
    private final Clock clock;

    OtpCleanupJob(OtpChallengeRepository challenges, Clock clock) {
        this.challenges = challenges;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    @Transactional
    void purgeExpired() {
        int deleted = challenges.deleteExpiredBefore(clock.instant().minus(RETENTION));
        if (deleted > 0) {
            log.info("Purged {} expired verification challenges", deleted);
        }
    }
}
