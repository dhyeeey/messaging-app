package com.messaging.auth.api.dto;

import com.messaging.auth.identity.IdentityType;
import com.messaging.auth.identity.User;
import com.messaging.auth.token.AuthResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Request and response bodies of the /auth endpoints. */
public final class AuthDtos {

    private static final String CODE_PATTERN = "\\d{6}";

    private AuthDtos() {
    }

    /** Sends a sign-up code to an email ({@code type = EMAIL}) or a phone ({@code type = PHONE}). */
    public record RegisterVerificationRequest(
            @NotNull IdentityType type,
            @NotBlank @Size(max = 254) String value) {
    }

    public record ConfirmCodeRequest(@NotBlank @Pattern(regexp = CODE_PATTERN) String code) {
    }

    /**
     * Creates the account. {@code emailChallengeId} (and {@code phoneChallengeId} when a phone is given) must
     * be sign-up challenges for the same values, already confirmed.
     */
    public record RegisterRequest(
            @NotBlank @Size(max = 64) String displayName,
            @NotBlank @Size(max = 32) String username,
            @NotBlank @Size(max = 254) String email,
            @NotNull UUID emailChallengeId,
            @Size(max = 32) String phone,
            UUID phoneChallengeId,
            @NotNull @Size(min = 8, max = 128) String password,
            @NotNull @Valid DeviceRequest device) {
    }

    /** {@code identifier} is a username or an email. */
    public record LoginRequest(
            @NotBlank @Size(max = 320) String identifier,
            @NotNull @Size(max = 128) String password,
            @NotNull @Valid DeviceRequest device) {
    }

    public record ForgotPasswordRequest(@NotBlank @Size(max = 320) String identifier) {
    }

    public record ResetPasswordRequest(
            @NotNull UUID challengeId,
            @NotBlank @Pattern(regexp = CODE_PATTERN) String code,
            @NotNull @Size(min = 8, max = 128) String newPassword) {
    }

    public record ProfileRequest(@NotBlank @Size(max = 64) String displayName,
                                 @NotBlank @Size(max = 32) String username) {
    }

    public record UsernameCheck(@NotBlank @Size(max = 32) String username, @NotNull UUID emailChallengeId) {
    }

    public record AddEmailRequest(@NotBlank @Size(max = 254) String email) {
    }

    public record AddPhoneRequest(@NotBlank @Size(max = 32) String phone) {
    }

    public record VerifyIdentityRequest(
            @NotNull UUID challengeId,
            @NotBlank @Pattern(regexp = CODE_PATTERN) String code) {
    }

    public record ChallengeResponse(UUID challengeId, Instant expiresAt) {
    }

    public record UserView(UUID id, String username, String displayName, String avatarUrl) {

        public static UserView of(User user) {
            return new UserView(user.getId(), user.getUsername(), user.getDisplayName(), user.getAvatarUrl());
        }
    }

    /** The refresh token is not in the body; it is set as an HttpOnly cookie. */
    public record AuthResponse(String accessToken, String tokenType, Instant expiresAt, UUID sessionId,
                               UserView user) {

        public static AuthResponse of(AuthResult result) {
            return new AuthResponse(result.accessToken().value(), "Bearer", result.accessToken().expiresAt(),
                    result.session().getId(), UserView.of(result.user()));
        }
    }
}
