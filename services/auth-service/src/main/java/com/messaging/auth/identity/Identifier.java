package com.messaging.auth.identity;

/** A normalized login identifier: lowercase username or email. */
public record Identifier(IdentifierKind kind, String value) {
}
