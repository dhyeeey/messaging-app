package com.messaging.auth.otp;

/** A freshly stored challenge and its plain code, which exists only in memory until it is sent. */
public record IssuedOtp(OtpChallenge challenge, String code) {
}
