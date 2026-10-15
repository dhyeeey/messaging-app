# 08 — Troubleshooting

## Build

**`release version 25 not supported` / `invalid target release: 25`**
Maven runs on an older JDK. `mvn -version` must report Java 25; fix `JAVA_HOME` ([01](01-prerequisites.md)).

**Lombok errors (`cannot find symbol getX()`)**
Enable annotation processing in the IDE and rebuild. On the command line, `mvn clean install` handles it.

**`Could not find artifact com.messaging:common-...`** when running one service
The shared libraries are not in your local repository yet. Run `mvn clean install` from the root first.

## Startup

**`Schema-validation: missing table [...]` / `missing column [...]`**
Migrations have not been applied. Run the service once with the `migrate` profile ([05](05-database-migrations.md)).

**`password authentication failed for user`** or `DB_USERNAME` not resolved
Set `DB_USERNAME` / `DB_PASSWORD` in the terminal or run configuration ([02](02-local-setup.md#3-set-the-environment-for-the-services)).

**`FATAL: invalid value for parameter "TimeZone": "Asia/Calcutta"`**
The JDBC driver sends the JVM's time zone to Postgres, and Postgres 18 does not know legacy names such as `Asia/Calcutta`. auth-service and chat-service set the JVM zone to UTC in `main()`; rebuild (`.\scripts\build.ps1`) if you still see this. Other tools: start the JVM with `-Duser.timezone=UTC`.

**`i.lettuce.core.protocol.CommandHandler : Unexpected exception during request: java.net.SocketException: Connection reset`** every few seconds, followed by `Reconnected to localhost:6379`
Lettuce 7 enables TCP keepalive by default (first probe after 13 s idle), and Docker Desktop's localhost port proxy on Windows answers the probe with a reset, so every idle Valkey connection drops. Valkey itself is fine (`INFO server` uptime keeps growing). `.env.dev` sets `VALKEY_TCP_KEEPALIVE=false`; the scripts load it. Running a service another way (IntelliJ, `mvn`), set the same variable.

**`Connection refused` to 54321 / 9092 / 6379**
Infrastructure is not running: `docker compose ... up -d` and check `docker compose ... ps`.

**`Port 8081 was already in use`**
Another instance is still running. Stop it, or start with `$env:PORT = "18081"` (update the Postman environment too).

**`Set both JWT_PRIVATE_KEY_PATH and JWT_PUBLIC_KEY_PATH, or neither.`** / `Cannot load JWT signing key from PEM files` / `must be on curve P-256`
Set both paths; the private key must be PKCS#8 (`BEGIN PRIVATE KEY`), not SEC1 (`BEGIN EC PRIVATE KEY`), on curve `prime256v1`. See [04](04-jwt-signing-keys.md).

**Kafka topic errors at startup** (`UnknownTopicOrPartition`)
Topics are created by the services (`KafkaTopicsConfig`); the broker never auto-creates them. Start the producing service normally (not `migrate`) at least once.

## Auth testing

**Refresh returns 401 `INVALID_REFRESH_TOKEN` right after sign-up/login**
The cookie was not stored or sent. Over plain http the `Secure` cookie is dropped: start auth-service with `AUTH_COOKIE_SECURE=false`. In Postman, check *Cookies* for `localhost` → `refresh_token` with path `/auth`.

**All tokens invalid after restarting auth-service**
No signing key configured, so a new one was generated. Configure stable keys ([04](04-jwt-signing-keys.md)).

**Verification code always `INVALID_CODE` after a restart**
`OTP_HMAC_SECRET` is not set, so codes issued before the restart cannot be checked. Set it, or request a new code.

**`INVALID_CODE` with the right code**
The challenge has expired (10 min), was already used, ran out of attempts (5), or `challengeId` points to an older challenge. Request a new one.

**Logout returns 204 but the access token still works**
It should not: the session is denylisted. If it does, Valkey was unreachable when the request was checked (the check fails open). Confirm `auth:deny:{sid}` exists.

**Sign-up with an existing email returns 202 but no code arrives**
By design: the owner of that email gets an "account already exists" notice instead, so the API does not reveal which emails are registered. Check Mailpit (http://localhost:8025) or the `[DEV EMAIL]` line.

**No email in Mailpit / real inbox**
Emails are sent in the background, so the API still answers 202. Look for `Failed to deliver email message: ...` in the auth-service log: `MailConnectException` / `ConnectException` means the SMTP server is unreachable (is the `mailpit` container up? are `MAIL_HOST` / `MAIL_PORT` right?); `AuthenticationFailedException` means wrong `MAIL_USERNAME` / `MAIL_PASSWORD` (Gmail needs an app password, not your normal password). If neither appears, auth-service runs with `AUTH_EMAIL_DELIVERY=log` and the email is in its log as `[DEV EMAIL]`. Real inboxes: check spam. See [03](03-configuration.md#sending-real-email-no-purchase-needed).

**503 `PHONE_AUTH_UNAVAILABLE`**
Expected: no SMS provider is configured (`AUTH_SMS_DELIVERY=disabled`, D55), so phone sign-up and adding a phone are switched off; the web client shows "Coming soon". Use an email. To try the phone flows locally, start auth-service with `AUTH_SMS_DELIVERY=log` and read `[DEV SMS]` from its log.

**Password reset by phone number: 202 but no code**
Same cause: with SMS disabled the reset answers like an unknown account and sends nothing. Reset by username or email instead (by username, the code goes to the account's email if it has one).

**503 `BUSY`**
The password-hashing pool is saturated (e.g. load testing). Retry; increase `PASSWORD_HASHING_THREADS` if needed.
