# Postman collection

| File | Import as |
|---|---|
| `messaging-app.postman_collection.json` | Collection (v2.1): every endpoint built so far |
| `local.postman_environment.json` | Environment **Messaging — local** (base URLs) |

Full walkthrough: [`../guide/06-testing-with-postman.md`](../guide/06-testing-with-postman.md).

## Quick start

1. Start infrastructure, migrate, and run auth-service with `AUTH_COOKIE_SECURE=false` ([guide 02](../guide/02-local-setup.md)).
2. Import both files, select the **Messaging — local** environment.
3. *Sign-up (flow A) → Start*, copy the code from the Mailpit inbox (http://localhost:8025) or, with `AUTH_EMAIL_DELIVERY=log`, from the `[DEV EMAIL]` log line into the collection variable `code`, then *Verify*. Flow B (phone) returns 503 `PHONE_AUTH_UNAVAILABLE` unless auth-service runs with `AUTH_SMS_DELIVERY=log` (D55).
4. Every other request now uses the stored `accessToken`.

## Folders

| Folder | Endpoints |
|---|---|
| Health | `/actuator/health` on auth (8081), chat api (8082), chat worker (8092), ws-gateway (8083) |
| Sign-up (flow A / flow B) | `POST /auth/register/start`, `POST /auth/register/verify` |
| Login & tokens | `POST /auth/login`, `/auth/refresh`, `/auth/logout`, `/auth/logout-all` |
| Account | `GET /auth/me`, `POST /auth/identities/email`, `/phone`, `/verify`, `PUT /auth/username` |
| Sessions | `GET /auth/sessions`, `DELETE /auth/sessions/{id}` |
| Password reset | `POST /auth/password/forgot`, `/auth/password/reset` |
| WebSocket ticket | `POST /auth/ws-ticket` |
| User directory | `GET /users/{id}`, `GET /users/by-username/{username}`, `GET /users/search?q=`, `POST /users/batch` |
| JWKS | `GET /.well-known/jwks.json` |
| Chat · second user (B) | Sign-up / login of user B (stores `accessTokenB`, `userIdB`) |
| Chat · conversations (as A) | `POST /conversations/direct`, `/groups`, `GET /conversations`, `GET/PATCH /conversations/{id}`, members add / remove / role, leave, mute |
| Chat · history and sync (as A) | `GET /conversations/{id}/messages`, `/changes`, `GET /sync` |
| Chat · as user B | The same reads with B's token, B leaving |

Requests whose name starts with `B · ` store tokens into the `*B` variables, so A and B stay logged in side by side.

## Keeping it current

When an endpoint is added or changed, update this collection in the same change. Keep test data in collection variables and URLs in the environment; never store real tokens or passwords in the exported files.
