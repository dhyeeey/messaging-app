# 08 — Authentication and sessions

## Registration (D41)
Two ways to sign up. Every account has a password; the verified email or phone is the recovery channel.

| | Flow A: username account | Flow B: phone account |
|---|---|---|
| Required | `username`, `email`, `password`, `displayName` | `phone`, `password`, `displayName` |
| Optional | — | `email` (can also be added later), `username` (can be claimed later) |
| Verified by | 6-digit code sent to the email | 6-digit code sent by SMS |
| Recovery channel | email | phone (and email once added) |

**Verify before create.** No `users` row exists until the code is confirmed, so nobody can squat a username, email or phone they don't own:
1. `POST /auth/register/start` validates the input, checks uniqueness, hashes the password (Argon2id), stores the pending registration in an `otp_challenges` row (purpose `REGISTER`) and sends the code to the email (A) or phone (B).
2. `POST /auth/register/verify {challengeId, code}` creates the `users` row and its verified `user_identities` rows in one transaction, re-checking uniqueness, then logs the user in (tokens as below).
3. In flow B, an email entered at sign-up is stored unverified on the challenge; after the account exists, a verification code is sent to it, and it becomes a recovery channel once confirmed. The same "add email" path is available from settings at any time.

## Login
- One form: **identifier + password**, where the identifier is a username, an email or a phone number. Phones are normalized to E.164 with libphonenumber; emails and usernames are lowercased before storing and before lookup (D42).
- Login never sends a code, so SMS is only spent on sign-up, adding a phone, and password reset.
- Generic error for any failure ("invalid credentials"). Rate limits and lockout are deferred for the POC (D46).

## Password reset and adding identifiers
- `POST /auth/password/forgot {identifier}` sends a code to the account's verified email or phone (always answers "if the account exists, a code was sent"); `POST /auth/password/reset {challengeId, code, newPassword}` sets the password and revokes all sessions.
- A logged-in user can add an email or phone (code to the new address, purpose `VERIFY_EMAIL` / `VERIFY_PHONE`) and claim a username if they don't have one.

## Codes and providers
- `EmailProvider` and `SmsProvider` interfaces (D55). Email goes over SMTP (`SmtpEmailProvider`; Mailpit locally, any SMTP relay such as Gmail or Brevo for real inboxes) or to the log. SMS is disabled until a vendor is chosen (`12-open-items.md`): phone sign-up and adding a phone fail with 503 `PHONE_AUTH_UNAVAILABLE`. Codes are sent on background virtual threads (at most 32 sends at a time), so a slow SMTP server never holds the request; a failed send is logged without the recipient or code.
- Code rules: 6 digits, stored hashed, 10-minute expiry, max 5 wrong attempts per code, constant-time compare. No resend cooldown or request rate limits in the POC (D46).
- Enumeration: username availability is shown at sign-up (unavoidable for handles). For an email or phone that already has an account, `register/start` responds normally and the code message says "you already have an account" instead of revealing it in the API.

## Tokens and sessions
- **Access JWT:** 10 minutes, asymmetric (EdDSA or ES256), `kid`, published at a JWKS endpoint; every service validates statelessly (Spring Security resource server). Claims: `sub`, `sid`, `did`, `jti`, `iat`, `exp`, `scope`.
- **Refresh token:** opaque 256-bit random; only its SHA-256 hash is stored; **rotated on every use**; sliding idle expiry (~60 days) so active users are never logged out.
- **Race safety:** the previous refresh token stays valid ~10 s so concurrent refreshes (multi-tab) are not mistaken for theft.
- **Reuse detection:** a rotated token reused outside the grace window revokes the whole `family_id`.
- **Multi-device:** one `device_sessions` row per device; configurable max devices (default 10); list and revoke other devices.
- **Logout button:** `POST /auth/logout` revokes the current session, puts `sid` on a Valkey **denylist** (TTL = remaining access-token life), emits `auth.session.revoked`; `ws-gateway` closes that session's sockets immediately. `POST /auth/logout-all` does the same for every session.
- **Web:** refresh token in an `HttpOnly; Secure; SameSite=Strict` cookie scoped to `/auth`; access token in memory only.
- **WebSocket auth:** a one-time **WS ticket** (30 s, stored in Valkey and consumed with `GETDEL`, D35) from REST, passed as `?ticket=` when opening the socket and checked during the upgrade (D48). Never a long-lived JWT in the URL.
- **JWT signing keys:** rotated; the JWKS publishes several `kid`s during rotation; private keys come from External Secrets (env/file locally).
- **Passwords:** Argon2id on a small dedicated bounded executor so CPU-heavy hashing cannot starve other requests (503 `BUSY` when the queue is full).
- **Later, not in the POC:** key rotation with several published `kid`s (the POC serves one key); passwordless SMS-code login; OAuth/social login (Spring Authorization Server or Keycloak as issuer, social identities become `user_identities` rows; `device_sessions` remains the source of truth).

## Implementation (auth-service, port 8081)

Errors are RFC 9457 problem details with a stable `code` (e.g. `INVALID_CREDENTIALS`, `USERNAME_TAKEN`, `INVALID_CODE`).

| Method and path | Auth | Body → response |
|---|---|---|
| `POST /auth/register/start` | public | `{username?, email?, phone?, displayName, password}` → 202 `{challengeId, expiresAt}`. `phone` present = flow B |
| `POST /auth/register/verify` | public | `{challengeId, code, device:{deviceId, name?, platform?}}` → 200 auth response + refresh cookie |
| `POST /auth/login` | public | `{identifier, password, device}` → 200 auth response + refresh cookie |
| `POST /auth/refresh` | refresh cookie | → 200 auth response; new cookie unless within the grace window |
| `POST /auth/logout` | refresh cookie (or bearer) | → 204, cookie cleared |
| `POST /auth/logout-all` | bearer | → 204, every session revoked |
| `POST /auth/password/forgot` | public | `{identifier}` → 202 `{challengeId, expiresAt}` (same answer whether or not the account exists) |
| `POST /auth/password/reset` | public | `{challengeId, code, newPassword}` → 204, every session revoked |
| `GET /auth/me` | bearer | → `{id, username, displayName, avatarUrl, email, phone}` |
| `POST /auth/identities/email`, `/auth/identities/phone` | bearer | `{email}` / `{phone}` → 202 challenge |
| `POST /auth/identities/verify` | bearer | `{challengeId, code}` → 204 (adds or replaces that identity) |
| `PUT /auth/username` | bearer | `{username}` → user (only if none yet) |
| `GET /auth/sessions`, `DELETE /auth/sessions/{id}` | bearer | device list (with `current`) / revoke one |
| `POST /auth/ws-ticket` | bearer | → `{ticket, expiresAt}` |
| `GET /users/{id}`, `POST /users/batch`, `GET /users/by-username/{username}` | bearer | public profiles `{id, username, displayName, avatarUrl}` |
| `GET /users/search?q=&limit=` | bearer | people search (D56): active users other than the caller whose username or display name contains `q` (≥ 2 characters, ≤ 64), best matches first, `limit` 1–50 (default 20); same profile shape |
| `GET /.well-known/jwks.json` | public | JWK Set (ES256 public key) |

Auth response: `{accessToken, tokenType: "Bearer", expiresAt, sessionId, user}`. The refresh token is never in a body.

Notes:
- **Tokens:** ES256 (P-256). `kid` = JWK thumbprint. Issuer from `AUTH_ISSUER`. Other services set `messaging.security.jwks-uri` and `messaging.security.issuer`; `common-security` then configures validation.
- **Denylist check** is a JWT validator in `common-security` (Valkey `auth:deny:{sid}`, TTL = access-token lifetime, written after the revocation commits). If Valkey is unreachable the check fails open; refresh is still blocked by the database.
- **Grace refresh:** presenting the previous refresh token within 10 s returns a new access token without a new cookie, so the browser keeps the cookie from the request that rotated it. Only the immediately previous token is remembered; older tokens are simply rejected.
- **Device limit:** logging in on a device that already has a session replaces it; past the limit the least recently used session is revoked.
- **No rate limits** (D46): login, code requests, code checks and refresh are not throttled in the POC. Brute force on a single code is still bounded by its 5-attempt limit.
- **Revocation events** go through `identity.outbox_events` and the `common-outbox` relay to `auth.session.revoked` (schema `contracts/.../events/auth.session.revoked.v1.schema.json`, key = userId, header `event-id`).

Configuration (environment variables):

| Variable | Default | Notes |
|---|---|---|
| `AUTH_ISSUER` | `messaging-auth` | `iss` claim; must match in every service |
| `JWT_PRIVATE_KEY_PATH`, `JWT_PUBLIC_KEY_PATH` | empty | PKCS#8 / X.509 PEM, P-256. Empty = ephemeral key (dev only) |
| `OTP_HMAC_SECRET` | empty | Empty = random per start (dev only). Secret: never commit |
| `AUTH_COOKIE_SECURE` | `true` | Set `false` only for plain-http testing tools that drop `Secure` cookies |
| `AUTH_EMAIL_DELIVERY` | `log` | `log` writes emails to the log (dev only); `smtp` sends through `spring.mail` (`MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD`, `MAIL_SMTP_AUTH`, `MAIL_STARTTLS`, `MAIL_FROM`) (D55) |
| `AUTH_SMS_DELIVERY` | `disabled` | No SMS vendor yet: phone sign-up and adding a phone return 503 `PHONE_AUTH_UNAVAILABLE`, password reset that would go by SMS answers with the usual decoy; `log` for local testing |
| `DEFAULT_PHONE_REGION` | `IN` | Region for phone numbers typed without `+` |
| `PASSWORD_HASHING_THREADS` | `0` (= CPU count, min 2) | Argon2 pool size |
