package com.messaging.auth.delivery;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.web.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Whether flows that send an SMS are available ({@code messaging.auth.sms.delivery} is not {@code disabled}).
 * Logging in with a phone number and a password needs no SMS and stays allowed.
 */
@Component
public class PhoneAuthPolicy {

    private final boolean smsAvailable;

    public PhoneAuthPolicy(AuthProperties properties) {
        this.smsAvailable = properties.sms() != null && properties.sms().enabled();
    }

    public boolean smsAvailable() {
        return smsAvailable;
    }

    public void requireSms() {
        if (!smsAvailable) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PHONE_AUTH_UNAVAILABLE",
                    "Phone sign-up is coming soon. Please use your email for now.");
        }
    }
}
