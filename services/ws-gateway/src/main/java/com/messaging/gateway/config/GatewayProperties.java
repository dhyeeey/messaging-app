package com.messaging.gateway.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param id                this pod's gateway id; deliveries arrive on {@code gw:<id>}
 * @param allowedOrigins    browser origins allowed to open a socket (patterns, e.g. {@code https://*.example.com})
 * @param maxFrameBytes     largest accepted client frame; bigger frames close the socket (1009)
 * @param outboundQueueSize frames buffered per connection before it is closed as a slow consumer
 * @param heartbeatInterval presence lease renewal; must stay well under the presence TTL (90 s)
 * @param idleTimeout       socket closed when no frame arrives for this long (clients ping every 25 s)
 */
@ConfigurationProperties("messaging.gateway")
public record GatewayProperties(
        String id,
        @DefaultValue("http://localhost:3000") List<String> allowedOrigins,
        @DefaultValue("131072") int maxFrameBytes,
        @DefaultValue("256") int outboundQueueSize,
        @DefaultValue("30s") Duration heartbeatInterval,
        @DefaultValue("70s") Duration idleTimeout) {

    public GatewayProperties {
        if (id == null || id.isBlank() || id.contains("|")) {
            throw new IllegalArgumentException("messaging.gateway.id must be non-blank and must not contain '|'");
        }
    }
}
