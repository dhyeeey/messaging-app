package com.messaging.auth.otp;

/**
 * Sign-up data held in a REGISTER challenge until the code is verified. The password is already hashed;
 * either {@code username} + {@code email} (email flow) or {@code phone} (+ optional {@code email}) is set.
 */
public record PendingRegistration(
        String username,
        String email,
        String phone,
        String displayName,
        String passwordHash) {
}
