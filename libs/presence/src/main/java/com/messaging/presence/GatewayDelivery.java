package com.messaging.presence;

import java.util.List;

/**
 * What a gateway receives on {@code gw:{gatewayId}}: one WebSocket frame and the local connections it goes
 * to. Schema: {@code contracts/src/main/resources/schemas/delivery/gateway-delivery.v1.schema.json}.
 */
public record GatewayDelivery(List<String> connIds, Object frame) {

    public GatewayDelivery {
        connIds = List.copyOf(connIds);
    }
}
