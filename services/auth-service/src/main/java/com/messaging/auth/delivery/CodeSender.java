package com.messaging.auth.delivery;

import com.messaging.auth.config.AuthProperties;
import com.messaging.auth.otp.OtpChannel;
import com.messaging.auth.otp.OtpPurpose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Formats and sends verification messages in the background, so a slow mail server never delays the API
 * answer and every answer takes the same time whether or not a message goes out. Failures are logged and
 * swallowed: the answer must not reveal whether a message went out, and the user can request a new code.
 */
@Component
public class CodeSender {

    private static final Logger log = LoggerFactory.getLogger(CodeSender.class);
    private static final String APP_NAME = "Messaging";
    /** Caps parallel connections to the mail server; further sends wait for a free slot. */
    private static final int MAX_CONCURRENT_SENDS = 32;

    private final EmailProvider email;
    private final SmsProvider sms;
    private final long ttlMinutes;
    private final SimpleAsyncTaskExecutor executor;

    public CodeSender(EmailProvider email, SmsProvider sms, AuthProperties properties) {
        this.email = email;
        this.sms = sms;
        this.ttlMinutes = properties.otp().ttl().toMinutes();
        this.executor = new SimpleAsyncTaskExecutor("code-sender-");
        this.executor.setVirtualThreads(true);
        this.executor.setConcurrencyLimit(MAX_CONCURRENT_SENDS);
    }

    public void sendCode(OtpChannel channel, String target, OtpPurpose purpose, String code) {
        String text = "%s: your %s code is %s. It expires in %d minutes. Do not share it."
                .formatted(APP_NAME, describe(purpose), code, ttlMinutes);
        send(channel, target, APP_NAME + " verification code", text);
    }

    /** Sent instead of a code when someone tries to register an email or phone that already has an account. */
    public void sendAccountExistsNotice(OtpChannel channel, String target) {
        String text = "%s: someone tried to create an account with this %s, but you already have one. "
                + "If it was you, log in or reset your password.";
        send(channel, target, APP_NAME + " account",
                text.formatted(APP_NAME, channel == OtpChannel.EMAIL ? "email" : "phone number"));
    }

    private void send(OtpChannel channel, String target, String subject, String text) {
        executor.execute(() -> {
            try {
                switch (channel) {
                    case EMAIL -> email.send(target, subject, text);
                    case SMS -> sms.send(target, text);
                }
            } catch (RuntimeException e) {
                // Exception messages from mail servers can echo the recipient; keep only the types.
                log.error("Failed to deliver {} message: {} (cause: {})", channel, e.getClass().getName(),
                        NestedExceptionUtils.getMostSpecificCause(e).getClass().getName());
            }
        });
    }

    private static String describe(OtpPurpose purpose) {
        return switch (purpose) {
            case REGISTER_EMAIL, REGISTER_PHONE -> "sign-up";
            case VERIFY_EMAIL -> "email verification";
            case VERIFY_PHONE -> "phone verification";
            case PASSWORD_RESET -> "password reset";
        };
    }
}
