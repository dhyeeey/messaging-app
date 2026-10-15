package com.messaging.auth.password;

import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
import com.messaging.auth.api.dto.AuthDtos.ResetPasswordRequest;
import com.messaging.auth.config.AuthProperties;
import com.messaging.auth.delivery.CodeSender;
import com.messaging.auth.delivery.PhoneAuthPolicy;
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
import com.messaging.common.core.id.IdGenerator;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forgot / reset password. "Forgot" always answers the same way, whether or not the account exists, so it
 * cannot be used to discover accounts. A successful reset logs out every device.
 */
@Service
public class PasswordResetService {

    private final IdentifierNormalizer normalizer;
    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final OtpChallengeRepository challenges;
    private final OtpService otpService;
    private final CodeSender codeSender;
    private final PhoneAuthPolicy phoneAuth;
    private final PasswordHasher passwordHasher;
    private final SessionService sessions;
    private final TransactionTemplate tx;
    private final IdGenerator ids;
    private final Clock clock;
    private final Duration codeTtl;

    public PasswordResetService(IdentifierNormalizer normalizer, UserRepository users,
                                UserIdentityRepository identities, OtpChallengeRepository challenges,
                                OtpService otpService, CodeSender codeSender, PhoneAuthPolicy phoneAuth,
                                PasswordHasher passwordHasher, SessionService sessions, TransactionTemplate tx,
                                IdGenerator ids, Clock clock, AuthProperties properties) {
        this.normalizer = normalizer;
        this.users = users;
        this.identities = identities;
        this.challenges = challenges;
        this.otpService = otpService;
        this.codeSender = codeSender;
        this.phoneAuth = phoneAuth;
        this.passwordHasher = passwordHasher;
        this.sessions = sessions;
        this.tx = tx;
        this.ids = ids;
        this.clock = clock;
        this.codeTtl = properties.otp().ttl();
    }

    public ChallengeResponse forgot(String rawIdentifier) {
        Identifier identifier = normalizer.any(rawIdentifier);
        Optional<Recipient> recipient = findRecipient(identifier);
        if (recipient.isEmpty()) {
            return decoy();
        }
        Recipient to = recipient.get();
        if (to.channel() == OtpChannel.SMS && !phoneAuth.smsAvailable()) {
            // No SMS provider: answer like any other request rather than revealing the account.
            return decoy();
        }
        IssuedOtp otp = otpService.issue(to.channel(), to.target(), OtpPurpose.PASSWORD_RESET, to.user().getId(), null);
        codeSender.sendCode(to.channel(), to.target(), OtpPurpose.PASSWORD_RESET, otp.code());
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

    /** Email or phone typed in: send there. Username: prefer the verified email, else the phone. */
    private Optional<Recipient> findRecipient(Identifier identifier) {
        if (identifier.kind() != IdentifierKind.USERNAME) {
            return identities.findByTypeAndValueNormalized(identifier.identityType(), identifier.value())
                    .flatMap(identity -> users.findById(identity.getUserId())
                            .filter(User::isActive)
                            .map(user -> new Recipient(user, channelOf(identity.getType()), identity.getValueNormalized())));
        }
        return users.findByUsername(identifier.value())
                .filter(User::isActive)
                .flatMap(user -> {
                    List<UserIdentity> owned = identities.findByUserId(user.getId());
                    return owned.stream().filter(i -> i.getType() == IdentityType.EMAIL).findFirst()
                            .or(() -> owned.stream().filter(i -> i.getType() == IdentityType.PHONE).findFirst())
                            .map(identity -> new Recipient(user, channelOf(identity.getType()),
                                    identity.getValueNormalized()));
                });
    }

    private ChallengeResponse decoy() {
        return new ChallengeResponse(ids.newId(), clock.instant().plus(codeTtl));
    }

    private static OtpChannel channelOf(IdentityType type) {
        return type == IdentityType.EMAIL ? OtpChannel.EMAIL : OtpChannel.SMS;
    }

    private record Recipient(User user, OtpChannel channel, String target) {
    }
}
