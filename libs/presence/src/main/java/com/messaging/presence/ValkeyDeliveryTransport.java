package com.messaging.presence;

import java.nio.charset.StandardCharsets;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes with {@code SPUBLISH gw:<gatewayId>} (sharded Pub/Sub, D28): in a cluster the message only
 * reaches the shard owning the channel instead of every node. Spring Data Redis has no sharded Pub/Sub API,
 * so the command is sent raw; the subscriber side (ws-gateway) uses Lettuce's {@code ssubscribe} directly.
 */
public class ValkeyDeliveryTransport implements DeliveryTransport {

    private static final String SPUBLISH = "SPUBLISH";

    private final StringRedisTemplate redis;
    private final JsonMapper json;

    public ValkeyDeliveryTransport(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @Override
    public void publish(String gatewayId, GatewayDelivery delivery) {
        byte[] channel = DeliveryTransport.channel(gatewayId).getBytes(StandardCharsets.UTF_8);
        byte[] payload = json.writeValueAsBytes(delivery);
        redis.execute((RedisCallback<Object>) connection -> connection.execute(SPUBLISH, channel, payload));
    }
}
