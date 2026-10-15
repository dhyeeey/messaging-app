package com.messaging.presence;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * @param ttl lease length of a connection entry; the gateway heartbeats at about a third of it
 */
@ConfigurationProperties("messaging.presence")
public record PresenceProperties(@DefaultValue("90s") Duration ttl) {
}
