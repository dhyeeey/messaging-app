package com.messaging.auth.registration;

import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
import com.messaging.auth.api.dto.AuthDtos.RegisterRequest;
import com.messaging.auth.api.dto.AuthDtos.RegisterVerificationRequest;
import com.messaging.auth.delivery.CodeSender;
import com.messaging.auth.delivery.PhoneAuthPolicy;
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
import com.messaging.auth.password.PasswordHasher;
import com.messaging.auth.session.SessionService;
import com.messaging.auth.session.SessionService.OpenedSession;
import com.messaging.auth.token.AuthResult;
import com.messaging.auth.token.SessionTokens;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.web.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sign-up (D62). The email (always) and the phone (optional) are each confirmed with a code before the form is
 * submitted; a confirmed challenge is the proof that {@link #register} redeems once. Nothing is created until
 * then, so nobody can squat a username, email or phone they do not control.
 */
@Service
public class RegistrationService {

    /** How long a confirmed code stays usable for sign-up. */
    private static final Duration PROOF_TTL = Duration.ofMinutes(30);

    private final IdentifierNormalizer normalizer;
    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final OtpChallengeRepository challenges;
    private final OtpService otpService;
    private final CodeSender codeSender;
    private final PhoneAuthPolicy phoneAuth;
    private final PasswordHasher passwordHasher;
    private final SessionService sessions;
    private final SessionTokens tokens;
    private final TransactionTemplate tx;
    private final IdGenerator ids;
    private final Clock clock;

    public RegistrationService(IdentifierNormalizer normalizer, UserRepository users,
                               UserIdentityRepository identities, OtpChallengeRepository challenges,
                               OtpService otpService, CodeSender codeSender, PhoneAuthPolicy phoneAuth,
                               PasswordHasher passwordHasher, SessionService sessions, SessionTokens tokens,
                               TransactionTemplate tx, IdGenerator ids, Clock clock) {
        this.normalizer = normalizer;
        this.users = users;
        this.identities = identities;
        this.challenges = challenges;
        this.otpService = otpService;
        this.codeSender = codeSender;
        this.phoneAuth = phoneAuth;
        this.passwordHasher = passwordHasher;
        this.sessions = sessions;
        this.tokens = tokens;
        this.tx = tx;
        this.ids = ids;
        this.clock = clock;
    }

    public ChallengeResponse startVerification(RegisterVerificationRequest request) {
        IdentityType type = request.type();
        String target;
        if (type == IdentityType.PHONE) {
            phoneAuth.requireSms();
            target = normalizer.phone(request.value());
        } else {
            target = normalizer.email(request.value());
        }
        OtpChannel channel = type == IdentityType.EMAIL ? OtpChannel.EMAIL : OtpChannel.SMS;
        OtpPurpose purpose = type == IdentityType.EMAIL ? OtpPurpose.REGISTER_EMAIL : OtpPurpose.REGISTER_PHONE;

        // For an email or phone that already has an account, answer exactly as usual and tell the owner instead.
        boolean targetHasAccount = identities.existsByTypeAndValueNormalized(type, target);
        IssuedOtp otp = otpService.issue(channel, target, purpose, null);
        if (targetHasAccount) {
            codeSender.sendAccountExistsNotice(channel, target);
        } else {
            codeSender.sendCode(channel, target, purpose, otp.code());
        }
        return new ChallengeResponse(otp.challenge().getId(), otp.challenge().getExpiresAt());
    }

    public void confirm(UUID challengeId, String code) {
        Boolean confirmed = tx.execute(status -> {
            OtpChallenge challenge = challenges.findForUpdate(challengeId).orElse(null);
            if (challenge == null || !challenge.getPurpose().isRegistration()) {
                return false;
            }
            return otpService.verify(challenge, challenge.getPurpose(), code); // commit either way
        });
        if (!Boolean.TRUE.equals(confirmed)) {
            throw OtpService.invalidCode();
        }
    }

    /** Check a public handle after email verification. Registration still enforces uniqueness. */
    public boolean usernameAvailable(String rawUsername, UUID emailChallengeId) {
        challenges.findById(emailChallengeId)
                .filter(c -> c.getPurpose() == OtpPurpose.REGISTER_EMAIL && c.isRedeemable(clock.instant(), PROOF_TTL))
                .orElseThrow(RegistrationService::emailNotVerified);
        return !users.existsByUsername(normalizer.username(rawUsername));
    }

    public AuthResult register(RegisterRequest request) {
        String username = normalizer.username(request.username());
        String email = normalizer.email(request.email());
        String phone = notBlank(request.phone()) ? normalizer.phone(request.phone()) : null;
        String displayName = request.displayName().strip();
        if (phone != null && request.phoneChallengeId() == null) {
            throw phoneNotVerified();
        }
        // Usernames are public handles, so revealing that one is taken is unavoidable.
        if (users.existsByUsername(username)) {
            throw usernameTaken();
        }
        String passwordHash = passwordHasher.hash(request.password());

        Registered registered = tx.execute(status -> {
            Instant now = clock.instant();
            redeem(request.emailChallengeId(), OtpPurpose.REGISTER_EMAIL, email, now, emailNotVerified());
            if (phone != null) {
                redeem(request.phoneChallengeId(), OtpPurpose.REGISTER_PHONE, phone, now, phoneNotVerified());
            }
            User user = new User(ids.newId(), username, displayName, passwordHash, now);
            users.save(user);
            identities.save(new UserIdentity(ids.newId(), user.getId(), IdentityType.EMAIL, email, now));
            if (phone != null) {
                identities.save(new UserIdentity(ids.newId(), user.getId(), IdentityType.PHONE, phone, now));
            }
            try {
                users.flush();
            } catch (DataIntegrityViolationException e) {
                throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS",
                        "An account with these details already exists. Try logging in.");
            }
            OpenedSession session = sessions.open(user.getId(), request.device().toDeviceInfo());
            return new Registered(user, session);
        });
        return tokens.issue(registered.user(), registered.session().session(), registered.session().refreshToken());
    }

    private void redeem(UUID challengeId, OtpPurpose purpose, String target, Instant now, ApiException notVerified) {
        OtpChallenge challenge = challenges.findForUpdate(challengeId).orElse(null);
        if (challenge == null || challenge.getPurpose() != purpose || !challenge.getTarget().equals(target)
                || !challenge.isRedeemable(now, PROOF_TTL)) {
            throw notVerified;
        }
        challenge.redeem(now);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static ApiException usernameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "This username is already taken.");
    }

    private static ApiException emailNotVerified() {
        return new ApiException(HttpStatus.BAD_REQUEST, "EMAIL_NOT_VERIFIED",
                "Verify your email first. If you verified it more than 30 minutes ago, verify it again.");
    }

    private static ApiException phoneNotVerified() {
        return new ApiException(HttpStatus.BAD_REQUEST, "PHONE_NOT_VERIFIED",
                "Verify your phone number first, or leave it empty.");
    }

    private record Registered(User user, OpenedSession session) {
    }
}
