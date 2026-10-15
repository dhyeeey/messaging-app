--liquibase formatted sql

--changeset messaging:chat-0001-conversations
--comment: last_seq = gapless message positions; last_event_seq = every change, drives sync (D18).
CREATE TABLE chat.conversations (
    id               uuid         PRIMARY KEY,
    type             varchar(16)  NOT NULL,
    title            varchar(128),
    direct_key       varchar(73),
    created_by       uuid         NOT NULL,
    last_seq         bigint       NOT NULL DEFAULT 0,
    last_event_seq   bigint       NOT NULL DEFAULT 0,
    last_message_id  uuid,
    last_message_at  timestamptz,
    last_sender_id   uuid,
    created_at       timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,
    CONSTRAINT conversations_type_check CHECK (type IN ('DIRECT', 'GROUP', 'CHANNEL')),
    CONSTRAINT conversations_direct_key_check CHECK ((type = 'DIRECT') = (direct_key IS NOT NULL)),
    CONSTRAINT conversations_seq_check CHECK (last_seq >= 0 AND last_event_seq >= last_seq)
);
CREATE UNIQUE INDEX conversations_direct_key_uk ON chat.conversations (direct_key) WHERE direct_key IS NOT NULL;
--rollback DROP TABLE chat.conversations;

--changeset messaging:chat-0001-conversation-members
--comment: A member sees messages with seq > joined_seq and, after leaving, seq <= left_seq (D32).
CREATE TABLE chat.conversation_members (
    conversation_id     uuid         NOT NULL REFERENCES chat.conversations (id) ON DELETE CASCADE,
    user_id             uuid         NOT NULL,
    role                varchar(16)  NOT NULL,
    last_delivered_seq  bigint       NOT NULL DEFAULT 0,
    last_read_seq       bigint       NOT NULL DEFAULT 0,
    joined_seq          bigint       NOT NULL DEFAULT 0,
    left_seq            bigint,
    muted_until         timestamptz,
    joined_at           timestamptz  NOT NULL,
    left_at             timestamptz,
    updated_at          timestamptz  NOT NULL,
    PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT conversation_members_role_check CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    CONSTRAINT conversation_members_left_check CHECK ((left_seq IS NULL) = (left_at IS NULL)),
    CONSTRAINT conversation_members_cursor_check CHECK (last_delivered_seq >= 0 AND last_read_seq >= 0)
);
CREATE INDEX conversation_members_user_updated_idx ON chat.conversation_members (user_id, updated_at DESC);
--rollback DROP TABLE chat.conversation_members;

--changeset messaging:chat-0001-messages
--comment: PK includes conversation_id so hash partitioning later needs no PK change (D31). body is opaque (E2EE-ready).
CREATE TABLE chat.messages (
    conversation_id                 uuid         NOT NULL REFERENCES chat.conversations (id) ON DELETE CASCADE,
    id                              uuid         NOT NULL,
    seq                             bigint       NOT NULL,
    mod_seq                         bigint       NOT NULL,
    sender_id                       uuid         NOT NULL,
    client_msg_id                   uuid         NOT NULL,
    type                            varchar(16)  NOT NULL,
    body                            text,
    payload                         jsonb,
    reply_to_message_id             uuid,
    forwarded_from_conversation_id  uuid,
    forwarded_from_message_id       uuid,
    sent_at                         timestamptz  NOT NULL,
    edited_at                       timestamptz,
    deleted_at                      timestamptz,
    version                         integer      NOT NULL DEFAULT 0,
    PRIMARY KEY (conversation_id, id),
    CONSTRAINT messages_type_check CHECK (type IN ('TEXT', 'IMAGE', 'VIDEO', 'AUDIO', 'FILE', 'SYSTEM')),
    CONSTRAINT messages_seq_check CHECK (seq > 0 AND mod_seq >= seq),
    CONSTRAINT messages_body_size_check CHECK (body IS NULL OR octet_length(body) <= 65536),
    CONSTRAINT messages_forward_check CHECK ((forwarded_from_conversation_id IS NULL) = (forwarded_from_message_id IS NULL))
);
CREATE UNIQUE INDEX messages_conversation_seq_uk ON chat.messages (conversation_id, seq);
CREATE UNIQUE INDEX messages_client_msg_uk ON chat.messages (conversation_id, sender_id, client_msg_id);
CREATE INDEX messages_conversation_mod_seq_idx ON chat.messages (conversation_id, mod_seq);
--rollback DROP TABLE chat.messages;

--changeset messaging:chat-0001-message-reactions
CREATE TABLE chat.message_reactions (
    conversation_id  uuid         NOT NULL,
    message_id       uuid         NOT NULL,
    user_id          uuid         NOT NULL,
    emoji            varchar(32)  NOT NULL,
    created_at       timestamptz  NOT NULL,
    PRIMARY KEY (conversation_id, message_id, user_id, emoji),
    FOREIGN KEY (conversation_id, message_id) REFERENCES chat.messages (conversation_id, id) ON DELETE CASCADE
);
--rollback DROP TABLE chat.message_reactions;

--changeset messaging:chat-0001-uploads
--comment: Media uploads issued by chat-api (D39). Bytes live in object storage; this row tracks ownership and state.
CREATE TABLE chat.uploads (
    id            uuid          PRIMARY KEY,
    owner_id      uuid          NOT NULL,
    object_key    varchar(512)  NOT NULL,
    mime          varchar(128)  NOT NULL,
    size_bytes    bigint        NOT NULL,
    status        varchar(16)   NOT NULL,
    width         integer,
    height        integer,
    duration_ms   integer,
    thumb_key     varchar(512),
    created_at    timestamptz   NOT NULL,
    completed_at  timestamptz,
    CONSTRAINT uploads_status_check CHECK (status IN ('PENDING', 'READY', 'REJECTED')),
    CONSTRAINT uploads_size_check CHECK (size_bytes > 0)
);
CREATE UNIQUE INDEX uploads_object_key_uk ON chat.uploads (object_key);
CREATE INDEX uploads_owner_created_idx ON chat.uploads (owner_id, created_at DESC);
CREATE INDEX uploads_pending_idx ON chat.uploads (created_at) WHERE status = 'PENDING';
--rollback DROP TABLE chat.uploads;

--changeset messaging:chat-0001-attachments
CREATE TABLE chat.attachments (
    id               uuid          PRIMARY KEY,
    conversation_id  uuid          NOT NULL,
    message_id       uuid          NOT NULL,
    upload_id        uuid          NOT NULL REFERENCES chat.uploads (id),
    object_key       varchar(512)  NOT NULL,
    mime             varchar(128)  NOT NULL,
    size_bytes       bigint        NOT NULL,
    width            integer,
    height           integer,
    duration_ms      integer,
    thumb_key        varchar(512),
    created_at       timestamptz   NOT NULL,
    FOREIGN KEY (conversation_id, message_id) REFERENCES chat.messages (conversation_id, id) ON DELETE CASCADE
);
CREATE INDEX attachments_message_idx ON chat.attachments (conversation_id, message_id);
CREATE INDEX attachments_upload_idx ON chat.attachments (upload_id);
--rollback DROP TABLE chat.attachments;
