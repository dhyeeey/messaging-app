package com.messaging.auth.delivery;

public interface EmailProvider {

    void send(String toEmail, String subject, String body);
}
