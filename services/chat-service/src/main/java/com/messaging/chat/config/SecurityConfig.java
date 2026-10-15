package com.messaging.chat.config;

import com.messaging.common.security.StatelessJwtSecurity;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** Every chat endpoint requires an access token; only health probes are public. */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

    @Bean
    @ConditionalOnWebApplication
    SecurityFilterChain securityFilterChain(HttpSecurity http, StatelessJwtSecurity security) throws Exception {
        return security.build(http);
    }
}
