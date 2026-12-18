package com.messaging.presence;

import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.output.IntegerOutput;
import java.nio.charset.StandardCharsets;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnection;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes with {@code SPUBLISH gw:<gatewayId>} (sharded Pub/Sub, D28): in a cluster the message only
 * reaches the shard owning the channel instead of every node. Spring Data Redis has no sharded Pub/Sub API,
 * so the command is sent raw; the subscriber side (ws-gateway) uses Lettuce's {@code ssubscribe} directly.
 */
public class ValkeyDeliveryTransport implements DeliveryTransport {

    private static final String SPUBLISH = "SPUBLISH";

    private final RedisConnectionFactory redis;
    private final JsonMapper json;

    public ValkeyDeliveryTransport(RedisConnectionFactory redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    @Override
    public void publish(String gatewayId, GatewayDelivery delivery) {
        byte[] channel = DeliveryTransport.channel(gatewayId).getBytes(StandardCharsets.UTF_8);
        byte[] payload = json.writeValueAsBytes(delivery);
        // SPUBLISH returns a subscriber count. Lettuce's default raw command decoder expects bytes
        // and can report an error even though the gateway already received the message.
        try (var connection = redis.getConnection()) {
            ((LettuceConnection) connection).execute(SPUBLISH, new IntegerOutput<>(ByteArrayCodec.INSTANCE),
                    channel, payload);
        }
    }
}
