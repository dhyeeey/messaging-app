package com.messaging.gateway.config;

import com.messaging.gateway.connection.GatewayWebSocketHandler;
import com.messaging.gateway.handshake.TicketHandshakeInterceptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

@Configuration(proxyBeanMethods = false)
@EnableWebSocket
@EnableConfigurationProperties(GatewayProperties.class)
class WebSocketConfig implements WebSocketConfigurer {

    static final String PATH = "/ws";

    private final GatewayWebSocketHandler handler;
    private final TicketHandshakeInterceptor ticketInterceptor;
    private final GatewayProperties properties;

    WebSocketConfig(GatewayWebSocketHandler handler, TicketHandshakeInterceptor ticketInterceptor,
                    GatewayProperties properties) {
        this.handler = handler;
        this.ticketInterceptor = ticketInterceptor;
        this.properties = properties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(handler, PATH)
                .addInterceptors(ticketInterceptor)
                .setAllowedOriginPatterns(properties.allowedOrigins().toArray(String[]::new));
    }

    /** Container limits: oversized frames close the socket with 1009, idle sockets are closed. */
    @Bean
    static ServletServerContainerFactoryBean webSocketContainer(GatewayProperties properties) {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(properties.maxFrameBytes());
        container.setMaxBinaryMessageBufferSize(1024);
        container.setMaxSessionIdleTimeout(properties.idleTimeout().toMillis());
        return container;
    }
}
