package com.messaging.chat.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param authBaseUrl             base URL of auth-service, used for the user directory
 * @param maxGroupSize            members per group including the owner (D25)
 * @param historyPageMax          upper bound for {@code limit} on history and change pages
 * @param syncPageMax             upper bound for {@code limit} on {@code /sync}
 * @param membershipCacheTtl      safety-net expiry of {@code conv:members:{id}} sets
 */
@ConfigurationProperties("messaging.chat")
public record ChatProperties(
        String authBaseUrl,
        Duration directoryConnectTimeout,
        Duration directoryReadTimeout,
        int maxGroupSize,
        int maxTitleLength,
        int historyPageMax,
        int syncPageMax,
        Duration membershipCacheTtl) {
}
