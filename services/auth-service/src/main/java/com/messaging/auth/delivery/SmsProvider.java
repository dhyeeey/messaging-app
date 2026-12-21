package com.messaging.auth.delivery;

/**
 * Transport for outgoing SMS. Exactly one implementation is active, chosen by
 * {@code messaging.auth.sms.delivery}: {@code disabled} (phone verification is rejected, see
 * {@link PhoneAuthPolicy}), {@code mailpit} ({@link MailpitSmsProvider}, local development) or {@code log}
 * (local development).
 *
 * <p>To add a vendor (e.g. Twilio, MSG91): implement this interface in a {@code @Component} annotated with
 * {@code @ConditionalOnProperty(name = "messaging.auth.sms.delivery", havingValue = "<name>")} and set
 * {@code AUTH_SMS_DELIVERY=<name>}. Same contract as {@link EmailProvider}.
 */
public interface SmsProvider {

    /** {@code toPhone} is E.164. */
    void send(String toPhone, String body);
}
