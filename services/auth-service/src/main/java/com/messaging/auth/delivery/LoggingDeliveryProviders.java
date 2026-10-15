package com.messaging.auth.delivery;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Local development providers: messages (including verification codes) are written to the log instead of
 * being sent. Never enable outside local development.
 */
@Configuration(proxyBeanMethods = false)
class LoggingDeliveryProviders {

    private static final Logger log = LoggerFactory.getLogger(LoggingDeliveryProviders.class);

    @Bean
    @ConditionalOnProperty(name = "messaging.auth.email.delivery", havingValue = "log", matchIfMissing = true)
    EmailProvider loggingEmailProvider() {
        log.warn("Email delivery is in LOG mode: messages are written to the log, not sent.");
        return (to, subject, body) -> log.info("[DEV EMAIL] to={} subject=\"{}\" body=\"{}\"", to, subject, body);
    }

    @Bean
    @ConditionalOnProperty(name = "messaging.auth.sms.delivery", havingValue = "log")
    SmsProvider loggingSmsProvider() {
        log.warn("SMS delivery is in LOG mode: messages are written to the log, not sent.");
        return (to, body) -> log.info("[DEV SMS] to={} body=\"{}\"", to, body);
    }

    /** No SMS provider yet: every flow that would send an SMS is rejected before it gets here. */
    @Bean
    @ConditionalOnProperty(name = "messaging.auth.sms.delivery", havingValue = "disabled", matchIfMissing = true)
    SmsProvider disabledSmsProvider() {
        log.info("SMS delivery is disabled: phone sign-up and phone verification are unavailable.");
        return (to, body) -> {
            throw new IllegalStateException("SMS delivery is disabled");
        };
    }
}
