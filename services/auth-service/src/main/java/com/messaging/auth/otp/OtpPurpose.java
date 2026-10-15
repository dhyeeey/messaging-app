package com.messaging.auth.otp;

public enum OtpPurpose {
    /** Sign-up; the account does not exist yet and its data is kept in the challenge payload. */
    REGISTER,
    VERIFY_EMAIL,
    VERIFY_PHONE,
    PASSWORD_RESET
}
