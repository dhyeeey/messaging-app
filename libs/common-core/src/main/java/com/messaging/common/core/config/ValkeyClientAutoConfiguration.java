package com.messaging.common.core.config;

import io.lettuce.core.SocketOptions;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;

/**
 * {@code VALKEY_TCP_KEEPALIVE=false} turns off Lettuce's TCP keepalive (on by default, first probe after 13 s
 * idle). Docker Desktop's localhost port proxy on Windows answers keepalive probes with a reset, which drops
 * every idle Valkey connection; keep the default everywhere else.
 */
@AutoConfiguration
@ConditionalOnClass(LettuceClientOptionsBuilderCustomizer.class)
public class ValkeyClientAutoConfiguration {

    @Bean
    @ConditionalOnProperty(name = "VALKEY_TCP_KEEPALIVE", havingValue = "false")
    LettuceClientOptionsBuilderCustomizer valkeyKeepAliveOff() {
        return builder -> builder.socketOptions(SocketOptions.builder().keepAlive(false).build());
    }
}
