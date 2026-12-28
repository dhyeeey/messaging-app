package com.messaging.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.messaging.auth.api.dto.AuthDtos.LoginRequest;
import com.messaging.auth.config.AuthProperties;
import com.messaging.auth.delivery.CodeSender;
import com.messaging.auth.identity.IdentifierNormalizer;
import com.messaging.auth.identity.User;
import com.messaging.auth.identity.UserIdentityRepository;
import com.messaging.auth.identity.UserRepository;
import com.messaging.auth.login.LoginService;
import com.messaging.auth.otp.OtpChallenge;
import com.messaging.auth.otp.OtpChannel;
import com.messaging.auth.otp.OtpPurpose;
import com.messaging.auth.otp.OtpService;
import com.messaging.auth.password.PasswordHasher;
import com.messaging.auth.password.PasswordResetService;
import com.messaging.common.web.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AuthenticationTest {

    private final UserRepository users = mock(UserRepository.class);
    private final UserIdentityRepository identities = mock(UserIdentityRepository.class);
    private final PasswordHasher passwords = mock(PasswordHasher.class);
    private final CodeSender sender = mock(CodeSender.class);
    private final AuthProperties properties = mock(AuthProperties.class);
    private final IdentifierNormalizer normalizer = new IdentifierNormalizer(properties);
    private final LoginService login = new LoginService(normalizer, users, identities, passwords, null, null, null);

    @Test
    void unknownAccountsFailLoginAndRecoveryWithoutSendingCodes() {
        OtpService otp = mock(OtpService.class);
        PasswordResetService reset = new PasswordResetService(normalizer, users, identities, null, otp, sender,
                passwords, null, null, Clock.systemUTC());
        for (String identifier : List.of("unknown", "unknown@example.test")) {
            ApiException failure = assertThrows(ApiException.class,
                    () -> login.login(new LoginRequest(identifier, "guess", null)));
            assertEquals("ACCOUNT_NOT_FOUND", failure.code());
            ApiException recovery = assertThrows(ApiException.class, () -> reset.forgot(identifier));
            assertEquals(failure.code(), recovery.code());
            assertTrue(recovery.getMessage().contains(identifier.contains("@") ? "email address" : "username"));
        }
        verifyNoInteractions(otp, sender);
    }

    @Test
    void incorrectPasswordIsDistinctFromUnknownAccount() {
        User user = new User(UUID.randomUUID(), "member", "Member", "hash", Instant.EPOCH);
        when(users.findByUsername("member")).thenReturn(Optional.of(user));
        ApiException failure = assertThrows(ApiException.class,
                () -> login.login(new LoginRequest("Member", "guess", null)));
        assertEquals("INCORRECT_PASSWORD", failure.code());
        verify(passwords).matches("guess", "hash");
    }

    @Test
    void resetCodeExpiresAtDeadlineWithoutCountingAnotherAttempt() {
        Instant deadline = Instant.EPOCH.plusSeconds(60);
        when(properties.otp()).thenReturn(new AuthProperties.Otp("", Duration.ofMinutes(1), 5));
        OtpService otp = new OtpService(null, null, null, Clock.fixed(deadline, ZoneOffset.UTC), properties);
        OtpChallenge challenge = new OtpChallenge(UUID.randomUUID(), OtpChannel.EMAIL, "user@example.test",
                OtpPurpose.PASSWORD_RESET, UUID.randomUUID(), "hash", Instant.EPOCH, deadline);
        ApiException failure = assertThrows(ApiException.class,
                () -> otp.verify(challenge, OtpPurpose.PASSWORD_RESET, "123456"));
        assertEquals("CODE_EXPIRED", failure.code());
        assertEquals(0, challenge.getAttempts());
        assertNull(challenge.getConsumedAt());
    }
}
