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
import org.springframework.web.util.HtmlUtils;

/**
 * Sends email through the SMTP server configured under {@code spring.mail} (Mailpit locally, Gmail, Brevo or
 * any other server for real delivery). Message contents are never logged: they contain one-time codes.
 */
@Component
@ConditionalOnProperty(name = "messaging.auth.email.delivery", havingValue = "smtp")
class SmtpEmailProvider implements EmailProvider {

    private final JavaMailSender mailSender;
    private final String from;

    SmtpEmailProvider(JavaMailSender mailSender, AuthProperties properties) {
        this.mailSender = mailSender;
        this.from = properties.email().from();
    }

    @Override
    public void send(String toEmail, String subject, String body) {
        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(toEmail);
            helper.setSubject(subject);
            helper.setText(body, html(body));
        } catch (MessagingException e) {
            throw new MailPreparationException("Could not build the email", e);
        }
        mailSender.send(message);
    }

    private static String html(String body) {
        return """
                <div style="font-family:Segoe UI,Helvetica,Arial,sans-serif;font-size:15px;line-height:1.5;color:#111b21">
                  <p>%s</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(body));
    }
}
