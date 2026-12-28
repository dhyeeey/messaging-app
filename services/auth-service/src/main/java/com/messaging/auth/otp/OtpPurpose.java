package com.messaging.auth.otp;

public enum OtpPurpose {
    /** Sign-up email check; the account does not exist yet. A confirmed challenge is redeemed by sign-up. */
    REGISTER_EMAIL,
    /** Sign-up phone check, same lifecycle as {@link #REGISTER_EMAIL}. */
    REGISTER_PHONE,
    VERIFY_EMAIL,
    VERIFY_PHONE,
    PASSWORD_RESET;

    public boolean isRegistration() {
        return this == REGISTER_EMAIL || this == REGISTER_PHONE;
    }
}
