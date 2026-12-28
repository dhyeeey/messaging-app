package com.messaging.auth.password;

import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
import com.messaging.auth.api.dto.AuthDtos.ResetPasswordRequest;
import com.messaging.auth.delivery.CodeSender;
import com.messaging.auth.identity.Identifier;
import com.messaging.auth.identity.IdentifierKind;
import com.messaging.auth.identity.IdentifierNormalizer;
import com.messaging.auth.identity.IdentityType;
import com.messaging.auth.identity.User;
import com.messaging.auth.identity.UserIdentity;
import com.messaging.auth.identity.UserIdentityRepository;
import com.messaging.auth.identity.UserRepository;
import com.messaging.auth.otp.IssuedOtp;
import com.messaging.auth.otp.OtpChallenge;
import com.messaging.auth.otp.OtpChallengeRepository;
import com.messaging.auth.otp.OtpChannel;
import com.messaging.auth.otp.OtpPurpose;
import com.messaging.auth.otp.OtpService;
import com.messaging.auth.session.RevocationReason;
import com.messaging.auth.session.SessionService;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Sends reset codes to the verified account email. A successful reset logs out every device. */
@Service
public class PasswordResetService {

    private final IdentifierNormalizer normalizer;
    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final OtpChallengeRepository challenges;
    private final OtpService otpService;
    private final CodeSender codeSender;
    private final PasswordHasher passwordHasher;
    private final SessionService sessions;
    private final TransactionTemplate tx;
    private final Clock clock;

    public PasswordResetService(IdentifierNormalizer normalizer, UserRepository users,
                                UserIdentityRepository identities, OtpChallengeRepository challenges,
                                OtpService otpService, CodeSender codeSender, PasswordHasher passwordHasher,
                                SessionService sessions, TransactionTemplate tx, Clock clock) {
        this.normalizer = normalizer;
        this.users = users;
        this.identities = identities;
        this.challenges = challenges;
        this.otpService = otpService;
        this.codeSender = codeSender;
        this.passwordHasher = passwordHasher;
        this.sessions = sessions;
        this.tx = tx;
        this.clock = clock;
    }

    public ChallengeResponse forgot(String rawIdentifier) {
        Identifier identifier = normalizer.usernameOrEmail(rawIdentifier);
        Recipient to = findRecipient(identifier).orElseThrow(identifier::accountNotFound);
        IssuedOtp otp = otpService.issue(OtpChannel.EMAIL, to.email(), OtpPurpose.PASSWORD_RESET, to.user().getId());
        codeSender.sendCode(OtpChannel.EMAIL, to.email(), OtpPurpose.PASSWORD_RESET, otp.code());
        return new ChallengeResponse(otp.challenge().getId(), otp.challenge().getExpiresAt());
    }

    public void reset(ResetPasswordRequest request) {
        String newHash = passwordHasher.hash(request.newPassword());
        Boolean done = tx.execute(status -> {
            OtpChallenge challenge = challenges.findForUpdate(request.challengeId()).orElse(null);
            if (!otpService.verify(challenge, OtpPurpose.PASSWORD_RESET, request.code())) {
                return false; // commit, so the failed attempt is counted
            }
            User user = users.findById(challenge.getUserId()).orElse(null);
            if (user == null) {
                return false;
            }
            user.setPasswordHash(newHash);
            user.setUpdatedAt(clock.instant());
            sessions.revokeAll(user.getId(), RevocationReason.PASSWORD_RESET);
            return true;
        });
        if (!Boolean.TRUE.equals(done)) {
            throw OtpService.invalidCode();
        }
    }

    private Optional<Recipient> findRecipient(Identifier identifier) {
        Optional<User> user = identifier.kind() == IdentifierKind.EMAIL
                ? identities.findByTypeAndValueNormalized(IdentityType.EMAIL, identifier.value())
                        .flatMap(identity -> users.findById(identity.getUserId()))
                : users.findByUsername(identifier.value());
        return user.filter(User::isActive)
                .flatMap(u -> identities.findByUserId(u.getId()).stream()
                        .filter(i -> i.getType() == IdentityType.EMAIL)
                        .findFirst()
                        .map(UserIdentity::getValueNormalized)
                        .map(email -> new Recipient(u, email)));
    }

    private record Recipient(User user, String email) {
    }
}
