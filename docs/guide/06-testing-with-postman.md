# 06 — Testing with Postman

Files live in [`../postman-collection`](../postman-collection):

| File | What |
|---|---|
| `messaging-app.postman_collection.json` | Every endpoint built so far, grouped in folders, with scripts that store tokens and ids |
| `local.postman_environment.json` | Base URLs for the local services |

## Import

1. Postman → *Import* → select both files.
2. Top-right environment selector → **Messaging — local**.
3. Start auth-service with `AUTH_COOKIE_SECURE=false` ([02](02-local-setup.md#3-set-the-environment-for-the-services)). Postman does not send `Secure` cookies over plain http, and refresh/logout depend on the cookie.

## How the collection works

- **Collection variables** hold the test data (`username`, `email`, `phone`, `password`, ...) and the values captured from responses (`accessToken`, `challengeId`, `userId`, `sessionId`, `wsTicket`). Edit them under the collection's *Variables* tab.
- The collection uses **Bearer `{{accessToken}}`** by default; public endpoints override it with *No Auth*.
- `deviceId` is generated on first use and reused, as a browser would.
- Responses with `accessToken` store it automatically; responses with `challengeId` store that too.
- Verification codes are **not** returned by the API. With the scripts (`AUTH_EMAIL_DELIVERY=smtp`) every email lands in the Mailpit inbox at http://localhost:8025; with `AUTH_EMAIL_DELIVERY=log` it appears in the auth-service log, e.g.
  `[DEV EMAIL] to=alice@example.com ... your sign-up code is 482913`. Copy the 6 digits into the collection variable **`code`** before running a *verify* request.
- Phone requests (flow B, *Add phone*) return 503 `PHONE_AUTH_UNAVAILABLE` while `AUTH_SMS_DELIVERY=disabled` (the default, D55). To test them locally, start auth-service with `AUTH_SMS_DELIVERY=log`; codes then appear as `[DEV SMS]` in the log.

## Walkthrough

Run requests in this order the first time:

1. **Health → auth-service** — expect `{"status":"UP"}`.
2. **Sign-up (flow A: username + email) → Start** — 202 with `challengeId`.
3. Copy the code from Mailpit (or the log) into `code`.
4. **Sign-up (flow A) → Verify** — 200, returns `accessToken` and sets the `refresh_token` cookie.
5. **Account → Me** — your profile with the verified email.
6. **Login & tokens → Refresh** — new access token and a rotated cookie. Sending it twice within 10 s returns 200 both times (grace window).
7. **Login & tokens → Login** — logs in again on the same device; the earlier session is replaced (`DEVICE_REPLACED`).
8. **Sessions → List** — one active session with `current: true`.
9. **WebSocket ticket → Issue** — `{ticket, expiresAt}`; the ticket lives 30 s in Valkey.
10. **User directory** — look yourself up by id, username and batch.
11. **Login & tokens → Logout** — 204. Then **Account → Me** with the old token returns **401** (session denylisted), and Kafka UI shows an `auth.session.revoked` record ([07](07-inspecting-local-infrastructure.md#kafka)).

Other flows:

- **Sign-up (flow B: phone)** — needs `AUTH_SMS_DELIVERY=log`; the code appears as `[DEV SMS]`. If you also send `email`, a second code is emailed after the account is created, but its `challengeId` is not returned by the API (the client is expected to offer "verify your email" later). To test email verification end to end, use **Account → Add email**, then **Account → Verify identity**.
- **Password reset** — *Forgot* (code in Mailpit or the log) → *Reset*. All sessions are revoked; log in again.
- **Account → Add email / Add phone → Verify identity** — adds or replaces that identifier.
- **Account → Claim username** — only for accounts without one (phone sign-ups).

## Chat walkthrough (two users)

Needs auth-service and chat-service with the `api` profile. User A is the account from the walkthrough above; user B is created by the collection.

1. **Chat · second user (B) → B · Sign-up start**, put the `[DEV EMAIL]` code for `bob@example.com` into `code`, then **B · Sign-up verify**. This stores `accessTokenB` and `userIdB` without touching A's token. Later, use **B · Login** when B's token has expired.
2. If A's token has expired (10 min), run **Login & tokens → Login (username)** again.
3. **Chat · conversations (as A) → Create direct chat with B**: 201. Run it again: 200 with the same id.
4. **Create group with B**: 201, A is `OWNER`. Stores `groupId`.
5. **Chat · history and sync → History (newest page)**: one `SYSTEM` message with `payload.event = GROUP_CREATED`.
6. **Rename group**, **Make B admin**, **Remove B**, **Add B back**: each change except the role change adds a system message. Run **History** and **History (older page)** to page through them (`limit=2`).
7. **Chat · as user B → B · Group history** after *Remove B*: ends at `MEMBER_REMOVED`. After *Add B back*, B only sees messages from `MEMBERS_ADDED` on.
8. **Changes since event seq**: run it twice; the second call returns nothing until something changes.
9. **Sync**: lists both conversations; run again to get only what changed since. **B · Sync** after removal shows the group with `active: false`.
10. **Leave group** as A: ownership moves to B if B is still a member (`newOwnerId` in the `MEMBER_LEFT` payload).

Check the membership cache in Valkey: `SMEMBERS "conv:members:{<groupId>}"` (with the braces) lists the active members ([07](07-inspecting-local-infrastructure.md#valkey)).

## Expected errors worth trying

| Try | Response |
|---|---|
| Open a conversation you are not in | 404 `CONVERSATION_NOT_FOUND` |
| Create a direct chat with a random UUID | 404 `USER_NOT_FOUND` |
| Create a direct chat with yourself | 400 `INVALID_PEER` |
| B (as MEMBER) renames or removes someone | 403 `NOT_ALLOWED` |
| Remove the group owner | 403 `NOT_ALLOWED` |
| Group actions on a direct chat | 400 `NOT_A_GROUP` |
| Create a chat or add members while auth-service is stopped | 503 `USER_DIRECTORY_UNAVAILABLE` (reads keep working while the signing keys are cached; after a chat-api restart they return 401 until auth-service is back) |
| Sign up twice with the same username | 409 `USERNAME_TAKEN` |
| Verify with a wrong code 5 times | 400 `INVALID_CODE` (the challenge is then dead) |
| Login with a wrong password | 401 `INVALID_CREDENTIALS` (same as an unknown user) |
| Call a protected endpoint without token | 401 with `WWW-Authenticate: Bearer` |
| Refresh after logout | 401 `INVALID_REFRESH_TOKEN` |

Errors are problem details: `{"type":..., "title":..., "status":..., "detail":..., "code":"..."}`.

## Resetting test data

To start fresh, reset everything ([05](05-database-migrations.md#reset-everything)). Change `username`/`email`/`phone` variables to sign up additional users.
