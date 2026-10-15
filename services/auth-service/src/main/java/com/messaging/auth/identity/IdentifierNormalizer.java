package com.messaging.auth.identity;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber.PhoneNumber;
import com.messaging.auth.config.AuthProperties;
import com.messaging.common.web.error.ApiException;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Normalizes user input before it is stored or looked up (D42): usernames and emails to lowercase,
 * phones to E.164.
 */
@Component
public class IdentifierNormalizer {

    /** Same rule as the database CHECK, plus at least one letter so a username never looks like a phone. */
    private static final Pattern USERNAME = Pattern.compile("^(?=.*[a-z])[a-z0-9_.]{3,32}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE_LIKE = Pattern.compile("^\\+?[0-9 ()\\-]{6,24}$");
    private static final int EMAIL_MAX_LENGTH = 254;

    private final PhoneNumberUtil phoneUtil = PhoneNumberUtil.getInstance();
    private final String defaultRegion;

    public IdentifierNormalizer(AuthProperties properties) {
        this.defaultRegion = properties.defaultPhoneRegion();
    }

    public String username(String raw) {
        String value = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
        if (!USERNAME.matcher(value).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_USERNAME",
                    "Username must be 3-32 characters of a-z, 0-9, '_' or '.', with at least one letter.");
        }
        return value;
    }

    public String email(String raw) {
        String value = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
        if (value.length() > EMAIL_MAX_LENGTH || !EMAIL.matcher(value).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Email address is not valid.");
        }
        return value;
    }

    public String phone(String raw) {
        if (raw == null || raw.isBlank()) {
            throw invalidPhone();
        }
        try {
            PhoneNumber number = phoneUtil.parse(raw.strip(), defaultRegion);
            if (!phoneUtil.isValidNumber(number)) {
                throw invalidPhone();
            }
            return phoneUtil.format(number, PhoneNumberUtil.PhoneNumberFormat.E164);
        } catch (NumberParseException e) {
            throw invalidPhone();
        }
    }

    /** Detects what kind of identifier was typed into the single login / password-reset field. */
    public Identifier any(String raw) {
        String value = raw == null ? "" : raw.strip();
        if (value.contains("@")) {
            return new Identifier(IdentifierKind.EMAIL, email(value));
        }
        if (PHONE_LIKE.matcher(value).matches()) {
            return new Identifier(IdentifierKind.PHONE, phone(value));
        }
        return new Identifier(IdentifierKind.USERNAME, username(value));
    }

    private static ApiException invalidPhone() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PHONE",
                "Phone number is not valid. Include the country code, e.g. +91...");
    }
}
