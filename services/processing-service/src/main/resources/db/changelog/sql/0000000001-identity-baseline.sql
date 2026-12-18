--liquibase formatted sql

--changeset messaging:identity-0001-users
--comment: Accounts. Usernames are lowercase handles normalized by the application (D42).
CREATE TABLE identity.users (
    id             uuid         PRIMARY KEY,
    username       varchar(32)  NOT NULL,
    display_name   varchar(64)  NOT NULL,
    avatar_url     varchar(512),
    password_hash  varchar(255) NOT NULL,
    active         boolean      NOT NULL DEFAULT true,
    created_at     timestamptz  NOT NULL,
    updated_at     timestamptz  NOT NULL,
    CONSTRAINT users_username_format CHECK (username ~ '^[a-z0-9_.]{3,32}$'),
    CONSTRAINT users_display_name_not_blank CHECK (length(btrim(display_name)) > 0)
);
CREATE UNIQUE INDEX users_username_uk ON identity.users (username);
--rollback DROP TABLE identity.users;

--changeset messaging:identity-0001-user-identities
--comment: Verified email/phone per user (D44, D62). Rows exist only after verification; every account has an email.
CREATE TABLE identity.user_identities (
    id                uuid         PRIMARY KEY,
    user_id           uuid         NOT NULL REFERENCES identity.users (id) ON DELETE CASCADE,
    type              varchar(16)  NOT NULL,
    value_normalized  varchar(320) NOT NULL,
    verified_at       timestamptz  NOT NULL,
    created_at        timestamptz  NOT NULL,
    CONSTRAINT user_identities_type_check CHECK (type IN ('EMAIL', 'PHONE')),
    CONSTRAINT user_identities_value_lower CHECK (value_normalized = lower(value_normalized)),
    CONSTRAINT user_identities_phone_e164 CHECK (type <> 'PHONE' OR value_normalized ~ '^\+[1-9][0-9]{6,14}$')
);
CREATE UNIQUE INDEX user_identities_type_value_uk ON identity.user_identities (type, value_normalized);
CREATE UNIQUE INDEX user_identities_user_type_uk ON identity.user_identities (user_id, type);
--rollback DROP TABLE identity.user_identities;

--changeset messaging:identity-0001-otp-challenges
--comment: Verification codes for sign-up, adding an identifier and password reset (D62). A confirmed
--comment: REGISTER_* challenge (consumed_at set) is the proof that sign-up redeems once (redeemed_at).
CREATE TABLE identity.otp_challenges (
    id           uuid         PRIMARY KEY,
    channel      varchar(8)   NOT NULL,
    target       varchar(320) NOT NULL,
    purpose      varchar(32)  NOT NULL,
    user_id      uuid         REFERENCES identity.users (id) ON DELETE CASCADE,
    code_hash    varchar(128) NOT NULL,
    attempts     integer      NOT NULL DEFAULT 0,
    expires_at   timestamptz  NOT NULL,
    consumed_at  timestamptz,
    redeemed_at  timestamptz,
    created_at   timestamptz  NOT NULL,
    CONSTRAINT otp_challenges_channel_check CHECK (channel IN ('EMAIL', 'SMS')),
    CONSTRAINT otp_challenges_purpose_check CHECK (purpose IN
        ('REGISTER_EMAIL', 'REGISTER_PHONE', 'VERIFY_EMAIL', 'VERIFY_PHONE', 'PASSWORD_RESET')),
    CONSTRAINT otp_challenges_target_lower CHECK (target = lower(target)),
    CONSTRAINT otp_challenges_attempts_check CHECK (attempts >= 0),
    CONSTRAINT otp_challenges_user_check CHECK
        ((purpose IN ('REGISTER_EMAIL', 'REGISTER_PHONE')) = (user_id IS NULL)),
    CONSTRAINT otp_challenges_redeemed_check CHECK
        (redeemed_at IS NULL OR (consumed_at IS NOT NULL AND purpose IN ('REGISTER_EMAIL', 'REGISTER_PHONE')))
);
CREATE INDEX otp_challenges_target_purpose_idx ON identity.otp_challenges (target, purpose, created_at DESC);
CREATE INDEX otp_challenges_expires_idx ON identity.otp_challenges (expires_at);
--rollback DROP TABLE identity.otp_challenges;

--changeset messaging:identity-0001-device-sessions
--comment: One row per logged-in device; id is the JWT sid. Refresh tokens are stored as SHA-256 hex.
CREATE TABLE identity.device_sessions (
    id                       uuid         PRIMARY KEY,
    user_id                  uuid         NOT NULL REFERENCES identity.users (id) ON DELETE CASCADE,
    device_id                uuid         NOT NULL,
    device_name              varchar(128),
    platform                 varchar(16)  NOT NULL,
    refresh_token_hash       varchar(64)  NOT NULL,
    family_id                uuid         NOT NULL,
    prev_refresh_token_hash  varchar(64),
    prev_valid_until         timestamptz,
    created_at               timestamptz  NOT NULL,
    last_used_at             timestamptz  NOT NULL,
    expires_at               timestamptz  NOT NULL,
    revoked_at               timestamptz,
    CONSTRAINT device_sessions_platform_check CHECK (platform IN ('WEB', 'ANDROID', 'IOS'))
);
CREATE UNIQUE INDEX device_sessions_refresh_hash_uk ON identity.device_sessions (refresh_token_hash);
CREATE INDEX device_sessions_prev_refresh_hash_idx ON identity.device_sessions (prev_refresh_token_hash)
    WHERE prev_refresh_token_hash IS NOT NULL;
CREATE INDEX device_sessions_user_active_idx ON identity.device_sessions (user_id) WHERE revoked_at IS NULL;
CREATE INDEX device_sessions_family_idx ON identity.device_sessions (family_id);
--rollback DROP TABLE identity.device_sessions;

--changeset messaging:identity-0001-outbox-events
--comment: Events that must reach Kafka (auth.session.revoked). Relayed with FOR UPDATE SKIP LOCKED.
CREATE TABLE identity.outbox_events (
    id            uuid         PRIMARY KEY,
    aggregate_id  uuid         NOT NULL,
    type          varchar(64)  NOT NULL,
    topic         varchar(128) NOT NULL,
    message_key   varchar(128) NOT NULL,
    payload       jsonb        NOT NULL,
    created_at    timestamptz  NOT NULL,
    published_at  timestamptz
);
CREATE INDEX outbox_events_unpublished_idx ON identity.outbox_events (created_at) WHERE published_at IS NULL;
--rollback DROP TABLE identity.outbox_events;
