package com.messaging.chat.conversation;

/** {@code event} values of SYSTEM message payloads ({@code contracts/schemas/messages/system-payload.v1}). */
public enum SystemEvent {
    GROUP_CREATED,
    TITLE_CHANGED,
    MEMBERS_ADDED,
    MEMBER_REMOVED,
    MEMBER_LEFT
}
