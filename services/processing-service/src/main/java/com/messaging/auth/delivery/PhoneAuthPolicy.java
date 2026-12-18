package com.messaging.auth.delivery;

import com.messaging.auth.config.AuthProperties;
import com.messaging.common.web.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Whether flows that send an SMS (verifying a phone at sign-up or in settings) are available, i.e.
 * {@code messaging.auth.sms.delivery} is not {@code disabled}.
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
                    "Phone verification is not available yet. Leave the phone number empty for now.");
        }
    }
}
