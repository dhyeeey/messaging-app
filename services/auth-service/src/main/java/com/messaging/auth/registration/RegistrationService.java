package com.messaging.auth.registration;

import com.messaging.auth.account.AccountService;
import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
import com.messaging.auth.api.dto.AuthDtos.RegisterStartRequest;
import com.messaging.auth.api.dto.AuthDtos.RegisterVerifyRequest;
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
import com.messaging.auth.otp.PendingRegistration;
import com.messaging.auth.password.PasswordHasher;
import com.messaging.auth.session.SessionService;
import com.messaging.auth.session.SessionService.OpenedSession;
import com.messaging.auth.token.AuthResult;
import com.messaging.auth.token.SessionTokens;
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.web.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sign-up (D41). Nothing is created until the code is confirmed, so nobody can squat a username, email or
 * phone they do not control. Flow A verifies the email, flow B the phone.
 */
@Service
public class RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);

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
    private final AccountService accounts;
    private final TransactionTemplate tx;
    private final IdGenerator ids;
    private final Clock clock;

    public RegistrationService(IdentifierNormalizer normalizer, UserRepository users,
                               UserIdentityRepository identities, OtpChallengeRepository challenges,
                               OtpService otpService, CodeSender codeSender, PhoneAuthPolicy phoneAuth,
                               PasswordHasher passwordHasher, SessionService sessions, SessionTokens tokens,
                               AccountService accounts, TransactionTemplate tx, IdGenerator ids, Clock clock) {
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
        this.accounts = accounts;
        this.tx = tx;
        this.ids = ids;
        this.clock = clock;
    }

    public ChallengeResponse start(RegisterStartRequest request) {
        boolean phoneFlow = notBlank(request.phone());
        if (phoneFlow) {
            phoneAuth.requireSms();
        }
        String username = notBlank(request.username()) ? normalizer.username(request.username()) : null;
        String email = notBlank(request.email()) ? normalizer.email(request.email()) : null;
        String phone = phoneFlow ? normalizer.phone(request.phone()) : null;
        if (!phoneFlow && (username == null || email == null)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "USERNAME_AND_EMAIL_REQUIRED",
                    "Sign up with a username and an email, or with a phone number.");
        }
        String displayName = request.displayName().strip();

        OtpChannel channel = phoneFlow ? OtpChannel.SMS : OtpChannel.EMAIL;
        String target = phoneFlow ? phone : email;

        // Usernames are public handles, so revealing that one is taken is unavoidable.
        if (username != null && users.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "This username is already taken.");
        }
        // For an email or phone that already has an account, answer exactly as usual and tell the owner instead.
        boolean targetHasAccount = identities.existsByTypeAndValueNormalized(
                phoneFlow ? IdentityType.PHONE : IdentityType.EMAIL, target);

        String passwordHash = passwordHasher.hash(request.password());
        PendingRegistration pending = new PendingRegistration(username, email, phone, displayName, passwordHash);
        IssuedOtp otp = otpService.issue(channel, target, OtpPurpose.REGISTER, null, pending);

        if (targetHasAccount) {
            codeSender.sendAccountExistsNotice(channel, target);
        } else {
            codeSender.sendCode(channel, target, OtpPurpose.REGISTER, otp.code());
        }
        return new ChallengeResponse(otp.challenge().getId(), otp.challenge().getExpiresAt());
    }

    public AuthResult verify(RegisterVerifyRequest request) {
        Registered registered = tx.execute(status -> {
            OtpChallenge challenge = challenges.findForUpdate(request.challengeId()).orElse(null);
            if (!otpService.verify(challenge, OtpPurpose.REGISTER, request.code())) {
                return null; // commit, so the failed attempt is counted
            }
            return createAccount(challenge, request);
        });
        if (registered == null) {
            throw OtpService.invalidCode();
        }

        // Flow B: an email given at sign-up becomes a recovery channel once its own code is confirmed.
        if (registered.pendingEmail() != null) {
            try {
                accounts.startEmailVerification(registered.user().getId(), registered.pendingEmail());
            } catch (ApiException e) {
                log.info("Skipped verification of the sign-up email: {}", e.code());
            }
        }
        return tokens.issue(registered.user(), registered.session().session(), registered.session().refreshToken());
    }

    private Registered createAccount(OtpChallenge challenge, RegisterVerifyRequest request) {
        PendingRegistration pending = challenge.getPayload();
        Instant now = clock.instant();
        if (pending.username() != null && users.existsByUsername(pending.username())) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "This username is already taken.");
        }
        IdentityType verifiedType = challenge.getChannel() == OtpChannel.SMS ? IdentityType.PHONE : IdentityType.EMAIL;

        User user = new User(ids.newId(), pending.username(), pending.displayName(), pending.passwordHash(), now);
        users.save(user);
        identities.save(new UserIdentity(ids.newId(), user.getId(), verifiedType, challenge.getTarget(), now));
        try {
            users.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_EXISTS",
                    "An account with these details already exists. Try logging in.");
        }
        OpenedSession session = sessions.open(user.getId(), request.device().toDeviceInfo());
        String pendingEmail = verifiedType == IdentityType.PHONE ? pending.email() : null;
        return new Registered(user, session, pendingEmail);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private record Registered(User user, OpenedSession session, String pendingEmail) {
    }
}
