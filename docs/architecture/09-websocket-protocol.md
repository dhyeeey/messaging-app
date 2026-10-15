# 09 — WebSocket protocol

Versioned and defined in `contracts/`. JSON first; schemas are kept so a binary encoding can replace it later.

Envelope: `{ "v":1, "t":"<type>", "id":"<frameId>", "ts":<epochMs>, "d":{…} }`

## Connecting (D35, D48)
1. `POST /auth/ws-ticket` on auth-service (bearer token) → `{ticket, expiresAt}` (single use, 30 s).
2. Open `ws(s)://<gateway>/ws?ticket=<ticket>`. The ticket is checked during the HTTP upgrade: 401 if missing, expired, already used or the session is revoked; 503 if Valkey is down. The `Origin` header must match `GATEWAY_ALLOWED_ORIGINS` when present.
3. The first server frame is `auth.ok {userId, deviceId, connId}`.

Sockets are not re-authenticated when the access token expires; a revoked session's sockets are closed (4401).

## Client → server
`msg.send`, `msg.edit`, `msg.delete`, `receipt.delivered`, `receipt.read`, `typing`, `ping`

## Server → client
`auth.ok`, `msg.ack`, `msg.new`, `msg.updated`, `msg.deleted`, `receipt.update`, `typing`, `presence`, `reconnect {afterMs}`, `resync {}`, `error {code}`, `pong`

`resync` (D49): the gateway may have missed live deliveries for this socket (its Valkey connection dropped and came back). The socket stays open; the client runs `GET /sync` and `/changes` for stale conversations, exactly as after a reconnect.

Schemas: `contracts/schemas/ws/`. Implemented (Phases 4 and 5): `auth.ok`, `ping`/`pong`, `resync`, `msg.send` (TEXT only), `msg.ack`, `msg.new`, `receipt.delivered` / `receipt.read`, `receipt.update`, and `error` with codes `NOT_A_MEMBER`, `INVALID_MESSAGE`, `INVALID_REPLY`, `UNSUPPORTED_TYPE`, `UNAVAILABLE`. `msg.ack` and `error` echo the `frameId` and `clientMsgId` of the `msg.send`; the server's own frames carry a fresh `id`.

Who answers what:
- The **gateway** answers malformed frames (`INVALID_MESSAGE`: bad JSON, `v` ≠ 1, missing `t`/`id`, `d` not an object, missing `clientMsgId`/`conversationId`, receipt `seq` < 1), frame types it does not handle yet (`UNSUPPORTED_TYPE`), and Kafka not accepting the command within about 5–15 s (`UNAVAILABLE`, retry with the same `clientMsgId`). It answers `ping` with `pong`.
- The **worker** answers everything else (`msg.ack`, membership and content rejections).

`msg.send` may carry `uploadIds` (D39); until uploads exist they are rejected with `UNSUPPORTED_TYPE` (D47). Catch-up after a reconnect is REST, not WebSocket (D45): `GET /sync` on `chat-api`, then `GET /conversations/{id}/changes?sinceEventSeq=` per changed conversation.

## Close codes
| Code | Meaning | Client action |
|---|---|---|
| 1008 | Slow consumer: the outbound queue (256 frames) filled up | Reconnect, then sync |
| 1009 | Frame larger than 128 KiB | Fix the client |
| 1012 | Gateway shutting down | Reconnect at once (another pod), then sync |
| 4401 | Session revoked (logout, device revoked, password reset) | Do not reconnect; go to login |
| 1000/1006 | Normal close / connection lost (includes 70 s without any frame) | Reconnect with backoff, then sync |

## Rules
- Maximum frame size 128 KiB. No per-connection rate limit in the POC (D46).
- Bounded outbound queue per connection; a slow consumer is closed (D48).
- App-level ping about every 25 s; the gateway closes sockets idle for 70 s.
- Unique `frameId` for idempotent client retries (at most 64 characters).
- All IDs are strings.
