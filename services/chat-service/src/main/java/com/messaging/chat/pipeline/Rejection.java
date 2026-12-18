package com.messaging.chat.pipeline;

/** Final rejection of a command, reported to the sender as an {@code error} frame (never retried). */
enum Rejection {
    /** Not an active member, or the conversation does not exist (indistinguishable on purpose). */
    NOT_A_MEMBER,
    /** Missing or invalid fields, empty or oversized body, unknown message id. */
    INVALID_MESSAGE,
    /** {@code replyToMessageId} is not a message the sender can see in this conversation. */
    INVALID_REPLY,
    /** Message type other than TEXT, or attachments (media comes in a later phase). */
    UNSUPPORTED_TYPE,
    /** Actor is a member but may not delete this message (D61: groups = own only; system messages). */
    NOT_ALLOWED
}
