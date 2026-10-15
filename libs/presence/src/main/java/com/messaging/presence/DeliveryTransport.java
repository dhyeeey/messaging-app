package com.messaging.presence;

/**
 * Sends frames to the gateway pod that holds the target connections. Fire-and-forget: Postgres plus REST
 * sync is the durable path, so a lost delivery only delays a message until the client syncs.
 */
public interface DeliveryTransport {

    void publish(String gatewayId, GatewayDelivery delivery);

    static String channel(String gatewayId) {
        return "gw:" + gatewayId;
    }
}
