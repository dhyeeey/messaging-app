package com.messaging.auth.identity;

/** A normalized login identifier: lowercase username or email, or E.164 phone. */
public record Identifier(IdentifierKind kind, String value) {

    public IdentityType identityType() {
        return switch (kind) {
            case EMAIL -> IdentityType.EMAIL;
            case PHONE -> IdentityType.PHONE;
            case USERNAME -> throw new IllegalStateException("Usernames are not identities");
        };
    }
}
