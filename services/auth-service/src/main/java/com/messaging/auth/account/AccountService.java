package com.messaging.auth.account;

import com.messaging.auth.api.dto.AuthDtos.ChallengeResponse;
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
import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.web.error.ApiException;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** The logged-in user's own account: profile, adding or replacing a verified email or phone. */
@Service
public class AccountService {

    private final UserRepository users;
    private final UserIdentityRepository identities;
    private final OtpChallengeRepository challenges;
    private final OtpService otpService;
    private final CodeSender codeSender;
    private final PhoneAuthPolicy phoneAuth;
    private final IdentifierNormalizer normalizer;
    private final TransactionTemplate tx;
    private final IdGenerator ids;
    private final Clock clock;

    public AccountService(UserRepository users, UserIdentityRepository identities,
                          OtpChallengeRepository challenges, OtpService otpService, CodeSender codeSender,
                          PhoneAuthPolicy phoneAuth, IdentifierNormalizer normalizer, TransactionTemplate tx,
                          IdGenerator ids, Clock clock) {
        this.users = users;
        this.identities = identities;
        this.challenges = challenges;
        this.otpService = otpService;
        this.codeSender = codeSender;
        this.phoneAuth = phoneAuth;
        this.normalizer = normalizer;
        this.tx = tx;
        this.ids = ids;
        this.clock = clock;
    }

    public record Me(User user, List<UserIdentity> identities) {
    }

    @Transactional(readOnly = true)
    public Me me(UUID userId) {
        User user = users.findById(userId).orElseThrow(AccountService::notFound);
        return new Me(user, identities.findByUserId(userId));
    }

    @Transactional
    public void updateProfile(UUID userId, String displayName, String username) {
        User user = users.findForUpdate(userId).orElseThrow(AccountService::notFound);
        user.setUsername(normalizer.username(username));
        user.setDisplayName(displayName.strip());
        user.setUpdatedAt(clock.instant());
        try {
            users.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "This username is already taken.");
        }
    }

    @Transactional
    public void removePhone(UUID userId) {
        users.findForUpdate(userId).orElseThrow(AccountService::notFound);
        List<UserIdentity> contacts = identities.findByUserId(userId);
        if (contacts.stream().noneMatch(identity -> identity.getType() == IdentityType.EMAIL)) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_REQUIRED", "Verify an email before removing your phone.");
        }
        contacts.stream().filter(identity -> identity.getType() == IdentityType.PHONE).forEach(identities::delete);
        challenges.deleteByUserIdAndPurpose(userId, OtpPurpose.VERIFY_PHONE);
    }

    public ChallengeResponse startEmailVerification(UUID userId, String rawEmail) {
        return startVerification(userId, IdentityType.EMAIL, normalizer.email(rawEmail));
    }

    public ChallengeResponse startPhoneVerification(UUID userId, String rawPhone) {
        phoneAuth.requireSms();
        return startVerification(userId, IdentityType.PHONE, normalizer.phone(rawPhone));
    }

    /** Adds or replaces the user's email or phone once the code sent to it is confirmed. */
    public void verifyIdentity(UUID userId, UUID challengeId, String code) {
        Boolean verified = tx.execute(status -> {
            users.findForUpdate(userId).orElseThrow(AccountService::notFound);
            OtpChallenge challenge = challenges.findForUpdate(challengeId).orElse(null);
            if (challenge == null || !userId.equals(challenge.getUserId())
                    || (challenge.getPurpose() != OtpPurpose.VERIFY_EMAIL
                    && challenge.getPurpose() != OtpPurpose.VERIFY_PHONE)) {
                return false;
            }
            if (!otpService.verify(challenge, challenge.getPurpose(), code)) {
                return false; // commit, so the failed attempt is counted
            }
            IdentityType type = challenge.getPurpose() == OtpPurpose.VERIFY_EMAIL
                    ? IdentityType.EMAIL : IdentityType.PHONE;
            identities.findByUserId(userId).stream()
                    .filter(identity -> identity.getType() == type)
                    .forEach(identities::delete);
            identities.flush();
            identities.save(new UserIdentity(ids.newId(), userId, type, challenge.getTarget(), clock.instant()));
            try {
                identities.flush();
            } catch (DataIntegrityViolationException e) {
                throw taken(type);
            }
            // A previously issued code must not replace the newly verified contact.
            challenges.deleteByUserIdAndPurpose(userId, challenge.getPurpose());
            return true;
        });
        if (!Boolean.TRUE.equals(verified)) {
            throw OtpService.invalidCode();
        }
    }

    private ChallengeResponse startVerification(UUID userId, IdentityType type, String value) {
        identities.findByTypeAndValueNormalized(type, value).ifPresent(existing -> {
            if (existing.getUserId().equals(userId)) {
                throw new ApiException(HttpStatus.CONFLICT, "ALREADY_VERIFIED", "This is already verified on your account.");
            }
            throw taken(type);
        });
        OtpChannel channel = type == IdentityType.EMAIL ? OtpChannel.EMAIL : OtpChannel.SMS;
        OtpPurpose purpose = type == IdentityType.EMAIL ? OtpPurpose.VERIFY_EMAIL : OtpPurpose.VERIFY_PHONE;
        IssuedOtp otp = otpService.issue(channel, value, purpose, userId);
        codeSender.sendCode(channel, value, purpose, otp.code());
        return new ChallengeResponse(otp.challenge().getId(), otp.challenge().getExpiresAt());
    }

    private static ApiException taken(IdentityType type) {
        return type == IdentityType.EMAIL
                ? new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email belongs to another account.")
                : new ApiException(HttpStatus.CONFLICT, "PHONE_TAKEN", "This phone number belongs to another account.");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found.");
    }
}
