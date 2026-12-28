package com.messaging.auth.api;

import com.messaging.auth.api.dto.AuthDtos.AuthResponse;
import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
import com.messaging.auth.api.dto.AuthDtos.ConfirmCodeRequest;
import com.messaging.auth.api.dto.AuthDtos.ForgotPasswordRequest;
import com.messaging.auth.api.dto.AuthDtos.LoginRequest;
import com.messaging.auth.api.dto.AuthDtos.RegisterRequest;
import com.messaging.auth.api.dto.AuthDtos.RegisterVerificationRequest;
import com.messaging.auth.api.dto.AuthDtos.ResetPasswordRequest;
import com.messaging.auth.api.dto.AuthDtos.UsernameCheck;
import com.messaging.auth.login.LoginService;
import com.messaging.auth.password.PasswordResetService;
import com.messaging.auth.registration.RegistrationService;
import com.messaging.auth.session.RevocationReason;
import com.messaging.auth.session.SessionService;
import com.messaging.auth.token.AuthResult;
import com.messaging.auth.token.RefreshCookie;
import com.messaging.common.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
class AuthController {

    private final RegistrationService registration;
    private final LoginService login;
    private final PasswordResetService passwordReset;
    private final SessionService sessions;
    private final RefreshCookie refreshCookie;

    AuthController(RegistrationService registration, LoginService login, PasswordResetService passwordReset,
                   SessionService sessions, RefreshCookie refreshCookie) {
        this.registration = registration;
        this.login = login;
        this.passwordReset = passwordReset;
        this.sessions = sessions;
        this.refreshCookie = refreshCookie;
    }

    @PostMapping("/register/verifications")
    ResponseEntity<ChallengeResponse> registerVerification(@Valid @RequestBody RegisterVerificationRequest body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(registration.startVerification(body));
    }

    @PostMapping("/register/verifications/{challengeId}/confirm")
    ResponseEntity<Void> confirmRegisterCode(@PathVariable UUID challengeId,
                                             @Valid @RequestBody ConfirmCodeRequest body) {
        registration.confirm(challengeId, body.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/register/username")
    boolean usernameAvailable(@Valid @RequestBody UsernameCheck body) {
        return registration.usernameAvailable(body.username(), body.emailChallengeId());
    }

    @PostMapping("/register")
    ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest body) {
        return authenticated(registration.register(body));
    }

    @PostMapping("/login")
    ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest body) {
        return authenticated(login.login(body));
    }

    @PostMapping("/refresh")
    ResponseEntity<AuthResponse> refresh(HttpServletRequest request) {
        return authenticated(login.refresh(refreshCookie.read(request)));
    }

    /** Works with the refresh cookie alone, so a client whose access token expired can still log out. */
    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest request, CurrentUser user) {
        sessions.logout(refreshCookie.read(request), user == null ? null : user.sessionId());
        return ResponseEntity.noContent().headers(refreshCookie.clear()).build();
    }

    @PostMapping("/logout-all")
    ResponseEntity<Void> logoutAll(CurrentUser user) {
        sessions.revokeAll(user.userId(), RevocationReason.LOGOUT_ALL);
        return ResponseEntity.noContent().headers(refreshCookie.clear()).build();
    }

    @PostMapping("/password/forgot")
    ResponseEntity<ChallengeResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(passwordReset.forgot(body.identifier()));
    }

    @PostMapping("/password/reset")
    ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest body) {
        passwordReset.reset(body);
        return ResponseEntity.noContent().headers(refreshCookie.clear()).build();
    }

    private ResponseEntity<AuthResponse> authenticated(AuthResult result) {
        HttpHeaders headers = result.refreshToken() == null ? new HttpHeaders() : refreshCookie.set(result.refreshToken());
        return ResponseEntity.ok().headers(headers).body(AuthResponse.of(result));
    }
}
