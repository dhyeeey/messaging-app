package com.messaging.gateway.delivery;

import com.messaging.gateway.config.GatewayProperties;
import com.messaging.gateway.connection.Connection;
import com.messaging.gateway.connection.ConnectionRegistry;
import com.messaging.gateway.frame.FrameWriter;
import com.messaging.presence.DeliveryTransport;
import io.lettuce.core.AbstractRedisClient;
import io.lettuce.core.RedisChannelHandler;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisConnectionStateListener;
import io.lettuce.core.cluster.RedisClusterClient;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import java.net.SocketAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives deliveries for this pod on the sharded channel {@code gw:<gatewayId>} (D28) and queues each frame,
 * unchanged, on the listed local connections. Unknown connection ids (socket already gone) are ignored; the
 * client catches up with REST sync. Uses its own Lettuce pub/sub connection, because Spring Data Redis has no
 * sharded Pub/Sub API.
 *
 * <p>Self-healing (D49): an unexpected {@code SUNSUBSCRIBE} (e.g. the slot moved during cluster resharding) is
 * answered with a new {@code SSUBSCRIBE}, and after a reconnect the channel is subscribed again (harmless if
 * Lettuce already did) and every local socket gets a {@code resync} frame, because deliveries published while
 * disconnected are lost. Listener callbacks run on the Lettuce event loop and never block.
 *
 * <p>Starts before the web server accepts sockets and stops after it.
 */
@Component
public class DeliverySubscriber implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(DeliverySubscriber.class);
    private static final String DEFAULT_GATEWAY_ID = "local-gateway";

    private final RedisConnectionFactory connectionFactory;
    private final ConnectionRegistry connections;
    private final FrameWriter frames;
    private final JsonMapper json;
    private final String gatewayId;
    private final String channel;
    private volatile StatefulRedisPubSubConnection<String, String> pubSub;

    DeliverySubscriber(RedisConnectionFactory connectionFactory, ConnectionRegistry connections, FrameWriter frames,
                       JsonMapper json, GatewayProperties properties) {
        this.connectionFactory = connectionFactory;
        this.connections = connections;
        this.frames = frames;
        this.json = json;
        this.gatewayId = properties.id();
        this.channel = DeliveryTransport.channel(properties.id());
    }

    @Override
    public void start() {
        if (DEFAULT_GATEWAY_ID.equals(gatewayId)) {
            log.warn("GATEWAY_ID is the default '{}'; every gateway instance needs its own id, or they share one "
                    + "delivery channel and one revocation consumer group", gatewayId);
        }
        StatefulRedisPubSubConnection<String, String> connection = connect();
        connection.addListener(new RedisPubSubAdapter<>() {
            @Override
            public void smessage(String shardChannel, String message) {
                deliver(message);
            }

            @Override
            public void sunsubscribed(String shardChannel, long count) {
                if (pubSub != null && channel.equals(shardChannel)) {
                    log.warn("Delivery channel {} was unsubscribed by the server; subscribing again", channel);
                    resubscribe();
                }
            }
        });
        if (connection instanceof RedisChannelHandler<?, ?> handler) {
            handler.addListener(new RedisConnectionStateListener() {
                @Override
                public void onRedisConnected(RedisChannelHandler<?, ?> source, SocketAddress address) {
                    if (pubSub != null) {
                        log.info("Delivery connection to Valkey restored; resubscribing and asking clients to resync");
                        resubscribe();
                        requestResync();
                    }
                }

                @Override
                public void onRedisDisconnected(RedisChannelHandler<?, ?> source) {
                    if (pubSub != null) {
                        log.warn("Delivery connection to Valkey lost; live deliveries pause until it reconnects");
                    }
                }
            });
        }
        connection.sync().ssubscribe(channel);
        pubSub = connection;
        log.info("Subscribed to delivery channel {}", channel);
    }

    private void resubscribe() {
        StatefulRedisPubSubConnection<String, String> connection = pubSub;
        if (connection == null) {
            return;
        }
        connection.async().ssubscribe(channel).whenComplete((ok, error) -> {
            if (error != null) {
                log.warn("Re-subscribing to {} failed: {}", channel, error.getMessage());
            }
        });
    }

    private void requestResync() {
        String resync = frames.resync();
        connections.all().forEach(c -> c.send(resync));
    }

    @Override
    public void stop() {
        StatefulRedisPubSubConnection<String, String> connection = pubSub;
        pubSub = null;
        if (connection != null) {
            connection.close();
        }
    }

    @Override
    public boolean isRunning() {
        return pubSub != null;
    }

    @Override
    public int getPhase() {
        return SmartLifecycle.DEFAULT_PHASE - 4096;
    }

    private StatefulRedisPubSubConnection<String, String> connect() {
        if (!(connectionFactory instanceof LettuceConnectionFactory lettuce)) {
            throw new IllegalStateException("ws-gateway needs the Lettuce Redis client for sharded Pub/Sub");
        }
        AbstractRedisClient client = lettuce.getRequiredNativeClient();
        if (client instanceof RedisClusterClient cluster) {
            return cluster.connectPubSub();
        }
        if (client instanceof RedisClient standalone) {
            return standalone.connectPubSub();
        }
        throw new IllegalStateException("Unsupported Lettuce client " + client.getClass().getName());
    }

    /** Runs on the Lettuce event loop: parse and queue only, never block. */
    private void deliver(String message) {
        JsonNode delivery;
        try {
            delivery = json.readTree(message);
        } catch (JacksonException e) {
            log.warn("Dropping malformed delivery on {}", channel);
            return;
        }
        JsonNode connIds = delivery.get("connIds");
        JsonNode frame = delivery.get("frame");
        if (connIds == null || !connIds.isArray() || frame == null || !frame.isObject()) {
            log.warn("Dropping delivery without connIds/frame on {}", channel);
            return;
        }
        String serialized = json.writeValueAsString(frame);
        for (JsonNode connId : connIds) {
            Connection target = connections.get(connId.asString(""));
            if (target != null) {
                target.send(serialized);
            }
        }
    }
}
