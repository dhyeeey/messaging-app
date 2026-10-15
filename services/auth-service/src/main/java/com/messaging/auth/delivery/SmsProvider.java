package com.messaging.auth.delivery;

public interface SmsProvider {

    /** {@code toPhone} is E.164. */
    void send(String toPhone, String body);
}
