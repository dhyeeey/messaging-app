package com.messaging.auth.api;

import com.messaging.auth.account.AccountService;
import com.messaging.auth.api.dto.AuthDtos.AddEmailRequest;
import com.messaging.auth.api.dto.AuthDtos.AddPhoneRequest;
import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
import com.messaging.auth.api.dto.AuthDtos.ProfileRequest;
import com.messaging.auth.api.dto.AuthDtos.VerifyIdentityRequest;
import com.messaging.auth.identity.IdentityType;
import com.messaging.auth.identity.UserIdentity;
import com.messaging.auth.session.DevicePlatform;
import com.messaging.auth.session.SessionService;
import com.messaging.common.security.CurrentUser;
import com.messaging.common.web.error.ApiException;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own account and devices. Every endpoint acts only on the authenticated user. */
@RestController
@RequestMapping("/auth")
class AccountController {

    private final AccountService accounts;
    private final SessionService sessions;

    AccountController(AccountService accounts, SessionService sessions) {
        this.accounts = accounts;
        this.sessions = sessions;
    }

    record MeResponse(UUID id, String username, String displayName, String avatarUrl, String email, String phone) {
    }

    record SessionResponse(UUID id, UUID deviceId, String deviceName, DevicePlatform platform, Instant createdAt,
                           Instant lastUsedAt, boolean current) {
    }

    @GetMapping("/me")
    MeResponse me(CurrentUser user) {
        AccountService.Me me = accounts.me(user.userId());
        return new MeResponse(me.user().getId(), me.user().getUsername(), me.user().getDisplayName(),
                me.user().getAvatarUrl(), valueOf(me.identities(), IdentityType.EMAIL),
                valueOf(me.identities(), IdentityType.PHONE));
    }

    @PostMapping("/profile")
    ResponseEntity<Void> updateProfile(CurrentUser user, @Valid @RequestBody ProfileRequest body) {
        accounts.updateProfile(user.userId(), body.displayName(), body.username());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/identities/phone")
    ResponseEntity<Void> removePhone(CurrentUser user) {
        accounts.removePhone(user.userId());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/identities/email")
    ResponseEntity<ChallengeResponse> addEmail(CurrentUser user, @Valid @RequestBody AddEmailRequest body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(accounts.startEmailVerification(user.userId(), body.email()));
    }

    @PostMapping("/identities/phone")
    ResponseEntity<ChallengeResponse> addPhone(CurrentUser user, @Valid @RequestBody AddPhoneRequest body) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(accounts.startPhoneVerification(user.userId(), body.phone()));
    }

    @PostMapping("/identities/verify")
    ResponseEntity<Void> verifyIdentity(CurrentUser user, @Valid @RequestBody VerifyIdentityRequest body) {
        accounts.verifyIdentity(user.userId(), body.challengeId(), body.code());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/sessions")
    List<SessionResponse> sessions(CurrentUser user) {
        return sessions.listActive(user.userId()).stream()
                .map(s -> new SessionResponse(s.getId(), s.getDeviceId(), s.getDeviceName(), s.getPlatform(),
                        s.getCreatedAt(), s.getLastUsedAt(), s.getId().equals(user.sessionId())))
                .toList();
    }

    @DeleteMapping("/sessions/{sessionId}")
    ResponseEntity<Void> revokeSession(CurrentUser user, @PathVariable UUID sessionId) {
        if (!sessions.revokeOne(user.userId(), sessionId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Session not found.");
        }
        return ResponseEntity.noContent().build();
    }

    private static String valueOf(List<UserIdentity> identities, IdentityType type) {
        return identities.stream()
                .filter(i -> i.getType() == type)
                .map(UserIdentity::getValueNormalized)
                .findFirst()
                .orElse(null);
    }
}
