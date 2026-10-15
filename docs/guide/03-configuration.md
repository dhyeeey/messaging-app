# 03 — Configuration

Services read environment variables; defaults suit the local Docker Compose setup. Never commit real secrets — `.env.dev` holds local-only values.

## Shared

| Variable | Default | Used by |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:54321/messaging` | auth, chat |
| `DB_USERNAME`, `DB_PASSWORD` | none (required) | auth, chat; locally `root` / `root` (from `.env.dev`) |
| `DB_POOL_SIZE` | `10` | auth, chat |
| `VALKEY_HOST`, `VALKEY_PORT` | `localhost`, `6379` | all |
| `VALKEY_TCP_KEEPALIVE` | unset (Lettuce default: keepalive on, first probe after 13 s idle) | all; `false` turns TCP keepalive off. Set in `.env.dev` because Docker Desktop's port proxy on Windows resets connections on keepalive probes. Leave unset in Kubernetes |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | all |
| `KAFKA_TOPIC_REPLICAS` | `1` | auth, chat (topic creation) |
| `PORT` | per service | all |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | unset (plain text) | all; set `ecs` for one-JSON-object-per-line logs (Kubernetes / log collectors) |

## auth-service

| Variable | Default | Notes |
|---|---|---|
| `AUTH_ISSUER` | `messaging-auth` | `iss` of access tokens; other services must expect the same value |
| `JWT_PRIVATE_KEY_PATH`, `JWT_PUBLIC_KEY_PATH` | empty | ES256 PEM files ([04](04-jwt-signing-keys.md)). Empty = new random key on every start |
| `OTP_HMAC_SECRET` | empty | Key for hashing verification codes. Empty = random on every start (pending codes become invalid) |
| `AUTH_COOKIE_SECURE` | `true` | `false` locally when testing over http with Postman/curl |
| `AUTH_EMAIL_DELIVERY` | `log` | `log` prints emails (with codes) to the service log; `smtp` sends them through `MAIL_*` (D55). The scripts use `smtp` to Mailpit |
| `MAIL_HOST`, `MAIL_PORT` | `localhost`, `1025` | SMTP server (Mailpit locally) |
| `MAIL_USERNAME`, `MAIL_PASSWORD` | empty | SMTP login; empty = none |
| `MAIL_SMTP_AUTH`, `MAIL_STARTTLS` | `false`, `false` | `true` for real providers (port 587) |
| `MAIL_FROM` | `Messaging <no-reply@messaging.local>` | Sender; with Gmail it must be your Gmail address |
| `AUTH_SMS_DELIVERY` | `disabled` | `disabled` = no SMS provider: phone sign-up and adding a phone return 503 `PHONE_AUTH_UNAVAILABLE`; `log` prints SMS codes (dev only) |
| `DEFAULT_PHONE_REGION` | `IN` | Region assumed for phone numbers typed without `+` |
| `PASSWORD_HASHING_THREADS` | `0` | Argon2 pool size; `0` = CPU count (min 2) |
| `KAFKA_REVOCATION_PARTITIONS` | `6` | Partitions of `auth.session.revoked` |

Fixed in `application.yml`: access token 10 min, refresh token 60 days, refresh grace 10 s, max 10 devices, WS ticket 30 s, code TTL 10 min / 5 attempts, SMTP timeouts 5 s connect / 3 s read / 5 s write. Emails are sent in the background; a failed send is logged (exception type only) and the user requests a new code. There are no rate limits (D46).

### Sending real email (no purchase needed)

Locally every email lands in **Mailpit** (`http://localhost:8025`). To deliver to real inboxes, put these lines in `scripts\.env.local` (git-ignored, overrides `.env.dev`) and restart auth-service.

**Gmail** (free, about 500 emails/day): turn on 2-Step Verification for the account, then create an *App password* under Google Account → Security → App passwords.

```
MAIL_HOST=smtp.gmail.com
MAIL_PORT=587
MAIL_SMTP_AUTH=true
MAIL_STARTTLS=true
MAIL_USERNAME=you@gmail.com
MAIL_PASSWORD=<16-character app password>
MAIL_FROM=Messaging <you@gmail.com>
```

**Brevo** (free tier, 300 emails/day): create an account, verify a sender address, and take the SMTP key from *SMTP & API*.

```
MAIL_HOST=smtp-relay.brevo.com
MAIL_PORT=587
MAIL_SMTP_AUTH=true
MAIL_STARTTLS=true
MAIL_USERNAME=<your Brevo SMTP login>
MAIL_PASSWORD=<SMTP key>
MAIL_FROM=Messaging <verified-sender@example.com>
```

Without SPF/DKIM for your own domain, mail may land in spam; verifying a domain with Brevo (or Resend) fixes that.

## chat-service

| Variable | Default | Notes |
|---|---|---|
| `AUTH_ISSUER` | `messaging-auth` | Must match auth-service's issuer |
| `AUTH_JWKS_URI` | `http://localhost:8081/.well-known/jwks.json` | Where access-token signing keys are fetched |
| `AUTH_BASE_URL` | `http://localhost:8081` | User directory (`POST /users/batch`) used to check users exist |
| `CHAT_MAX_GROUP_SIZE` | `256` | Members per group, owner included |
| `KAFKA_INBOUND_PARTITIONS` | `48` | `chat.messages.inbound`, `chat.receipts.inbound` |
| `KAFKA_DLQ_PARTITIONS` | `6` | `.dlq` topics |
| `WORKER_CONCURRENCY` | `4` | `worker` profile: Kafka consumer threads per listener |

Profile `api` listens on 8082, `worker` on 8092, `migrate` applies Liquibase and exits. auth-service must be running for chat-api to validate tokens and look up users.

Fixed in `application.yml` (`messaging.chat`): directory timeouts 2 s connect / 3 s read, history and changes pages max 100, conversation list and `/sync` pages max 200, membership-cache TTL 24 h.

## ws-gateway

| Variable | Default | Notes |
|---|---|---|
| `GATEWAY_ID` | `HOSTNAME`, else `local-gateway` | Pod identity for delivery routing (`gw:<id>`) and the revocation consumer group; must not contain `\|`. Give each locally started gateway a different id; the gateway logs a warning at startup while the default is in use |
| `GATEWAY_ALLOWED_ORIGINS` | `http://localhost:3000` | Comma-separated browser origins (patterns allowed) that may open a socket. Requests without an `Origin` header (Postman, CLI tools) are not affected |
| `PORT` | `8083` | HTTP / WebSocket port |
| `VALKEY_HOST`, `VALKEY_PORT` | `localhost`, `6379` | |
| `KAFKA_BOOTSTRAP` | `localhost:9092` | |

Fixed in `application.yml` (`messaging.gateway`): max frame 128 KiB, outbound queue 256 frames per socket, presence heartbeat 30 s, idle timeout 70 s. Kafka sends fail after 5–15 s and are reported to the client as `UNAVAILABLE`.

## Setting several variables at once (PowerShell)

```powershell
$env:DB_USERNAME = "root"; $env:DB_PASSWORD = "root"; $env:AUTH_COOKIE_SECURE = "false"
```

IntelliJ: put the same values in the run configuration's *Environment variables* field.
