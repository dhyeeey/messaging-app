package com.messaging.presence.config;

import com.messaging.presence.DeliveryTransport;
import com.messaging.presence.PresenceProperties;
import com.messaging.presence.PresenceRegistry;
import com.messaging.presence.ValkeyDeliveryTransport;
import com.messaging.presence.ValkeyPresenceRegistry;
import java.time.Clock;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration
@EnableConfigurationProperties(PresenceProperties.class)
public class PresenceAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public PresenceRegistry presenceRegistry(StringRedisTemplate redis, Clock clock, PresenceProperties properties) {
        return new ValkeyPresenceRegistry(redis, clock, properties.ttl());
    }

    @Bean
    @ConditionalOnMissingBean
    public DeliveryTransport deliveryTransport(RedisConnectionFactory redis, JsonMapper json) {
        return new ValkeyDeliveryTransport(redis, json);
    }
}
