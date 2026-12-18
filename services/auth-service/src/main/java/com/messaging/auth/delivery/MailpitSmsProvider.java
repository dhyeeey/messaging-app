package com.messaging.auth.delivery;

import com.messaging.auth.config.AuthProperties;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Local development stand-in for an SMS vendor: each SMS is delivered as an email to
 * {@code <digits>@sms.local} through {@code spring.mail}, so phone codes appear in the Mailpit inbox next to
 * email codes. Never enable against a real mail server.
 */
@Component
@ConditionalOnProperty(name = "messaging.auth.sms.delivery", havingValue = "mailpit")
class MailpitSmsProvider implements SmsProvider {

    private final JavaMailSender mailSender;
    private final String from;

    MailpitSmsProvider(JavaMailSender mailSender, AuthProperties properties) {
        this.mailSender = mailSender;
        this.from = properties.email().from();
    }

    @Override
    public void send(String toPhone, String body) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(toPhone.replace("+", "") + "@sms.local");
            helper.setSubject("SMS to " + toPhone);
            helper.setText(body);
        } catch (MessagingException e) {
            throw new MailPreparationException("Could not build the SMS email", e);
        }
        mailSender.send(message);
    }
}
