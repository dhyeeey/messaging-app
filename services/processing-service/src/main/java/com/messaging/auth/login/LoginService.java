package com.messaging.auth.login;

import com.messaging.auth.api.dto.AuthDtos.LoginRequest;
import com.messaging.auth.identity.Identifier;
import com.messaging.auth.identity.IdentifierKind;
import com.messaging.auth.identity.IdentifierNormalizer;
import com.messaging.auth.identity.IdentityType;
import com.messaging.auth.identity.User;
import com.messaging.auth.identity.UserIdentityRepository;
import com.messaging.auth.identity.UserRepository;
import com.messaging.auth.password.PasswordHasher;
import com.messaging.auth.session.DeviceSession;
import com.messaging.auth.session.RevocationReason;
import com.messaging.auth.session.SessionService;
import com.messaging.auth.session.SessionService.OpenedSession;
import com.messaging.auth.session.SessionService.RefreshOutcome;
import com.messaging.auth.token.AuthResult;
import com.messaging.auth.token.SessionTokens;
import com.messaging.common.web.error.ApiException;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LoginService {

    private final IdentifierNormalizer normalizer;
    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final PasswordHasher passwordHasher;
    private final SessionService sessions;
    private final SessionTokens tokens;
    private final TransactionTemplate tx;

    public LoginService(IdentifierNormalizer normalizer, UserRepository users, UserIdentityRepository identities,
                        PasswordHasher passwordHasher, SessionService sessions, SessionTokens tokens,
                        TransactionTemplate tx) {
        this.normalizer = normalizer;
        this.users = users;
        this.identities = identities;
        this.passwordHasher = passwordHasher;
        this.sessions = sessions;
        this.tokens = tokens;
        this.tx = tx;
    }

    /** Every failure gives the same answer, and unknown accounts cost the same time as wrong passwords. */
    public AuthResult login(LoginRequest request) {
        Identifier identifier;
        try {
            identifier = normalizer.usernameOrEmail(request.identifier());
        } catch (ApiException e) {
            throw invalidCredentials();
        }
        User user = findUser(identifier).filter(User::isActive).orElse(null);
        if (user == null) {
            passwordHasher.burn(request.password());
            throw invalidCredentials();
        }
        if (!passwordHasher.matches(request.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        OpenedSession opened = tx.execute(status -> sessions.open(user.getId(), request.device().toDeviceInfo()));
        return tokens.issue(user, opened.session(), opened.refreshToken());
    }

    public AuthResult refresh(String refreshToken) {
        RefreshOutcome outcome = sessions.refresh(refreshToken);
        DeviceSession session;
        String newRefreshToken;
        switch (outcome) {
            case RefreshOutcome.Rotated rotated -> {
                session = rotated.session();
                newRefreshToken = rotated.refreshToken();
            }
            case RefreshOutcome.Grace grace -> {
                session = grace.session();
                newRefreshToken = null;
            }
            case RefreshOutcome.Rejected _ -> throw invalidRefreshToken();
        }
        User user = users.findById(session.getUserId()).orElse(null);
        if (user == null || !user.isActive()) {
            sessions.revokeAll(session.getUserId(), RevocationReason.LOGOUT_ALL);
            throw invalidRefreshToken();
        }
        return tokens.issue(user, session, newRefreshToken);
    }

    private Optional<User> findUser(Identifier identifier) {
        if (identifier.kind() == IdentifierKind.USERNAME) {
            return users.findByUsername(identifier.value());
        }
        return identities.findByTypeAndValueNormalized(IdentityType.EMAIL, identifier.value())
                .flatMap(identity -> users.findById(identity.getUserId()));
    }

    private static ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials.");
    }

    private static ApiException invalidRefreshToken() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN",
                "Session expired. Please log in again.");
    }
}
