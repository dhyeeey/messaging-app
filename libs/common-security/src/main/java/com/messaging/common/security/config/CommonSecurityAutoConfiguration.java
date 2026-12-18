package com.messaging.common.security.config;

import com.messaging.common.security.CurrentUserArgumentResolver;
import com.messaging.common.security.MessagingJwtValidators;
import com.messaging.common.security.SecurityProperties;
import com.messaging.common.security.SessionDenylist;
import com.messaging.common.security.StatelessJwtSecurity;
import com.messaging.common.security.ValkeySessionDenylist;
import java.util.List;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration
@EnableConfigurationProperties(SecurityProperties.class)
public class CommonSecurityAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SessionDenylist sessionDenylist(StringRedisTemplate redis) {
        return new ValkeySessionDenylist(redis);
    }

    /** Services other than processing-service verify tokens against the JWKS published by processing-service. */
    @Bean
    @ConditionalOnMissingBean(JwtDecoder.class)
    @ConditionalOnProperty(prefix = "messaging.security", name = "jwks-uri")
    public JwtDecoder jwksJwtDecoder(SecurityProperties properties, SessionDenylist denylist) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(properties.jwksUri())
                .jwsAlgorithm(SignatureAlgorithm.ES256)
                .build();
        decoder.setJwtValidator(MessagingJwtValidators.create(properties.issuer(), denylist));
        return decoder;
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class ServletSecurityConfiguration {

        @Bean
        @ConditionalOnMissingBean
        StatelessJwtSecurity statelessJwtSecurity() {
            return new StatelessJwtSecurity();
        }

        @Bean
        WebMvcConfigurer currentUserWebMvcConfigurer() {
            return new WebMvcConfigurer() {
                @Override
                public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
                    resolvers.add(new CurrentUserArgumentResolver());
                }
            };
        }
    }
}
