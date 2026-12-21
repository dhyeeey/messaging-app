package com.messaging.auth.delivery;

/**
 * Transport for outgoing email. Exactly one implementation is active, chosen by
 * {@code messaging.auth.email.delivery}: {@code smtp} ({@link SmtpEmailProvider}: Mailpit locally, or any SMTP
 * relay such as Gmail, Brevo, Resend or SES by changing the {@code MAIL_*} settings) or {@code log} (local
 * development only).
 *
 * <p>To add a vendor API (e.g. Resend, SES, SendGrid): implement this interface in a {@code @Component}
 * annotated with {@code @ConditionalOnProperty(name = "messaging.auth.email.delivery", havingValue = "<name>")}
 * and set {@code AUTH_EMAIL_DELIVERY=<name>}. Nothing else changes: {@link CodeSender} owns the wording,
 * background sending and failure handling.
 *
 * <p>Contract: blocking (called on a background virtual thread), may throw on failure, and must never log
 * {@code body}, which contains one-time codes (only the local-development {@code log} provider does).
 */
public interface EmailProvider {

    void send(String toEmail, String subject, String body);
}
