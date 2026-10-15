# 07 — Inspecting local infrastructure

Shortcut used below (PowerShell):

```powershell
function dc { docker compose -f deploy/docker-compose/compose.yml --env-file deploy/docker-compose/.env.dev @args }
```

## Postgres

```powershell
dc exec postgres psql -U root -d messaging
```

Useful queries:

```sql
\dn                                  -- schemas: identity, chat
\dt identity.*                       -- auth tables
SELECT id, username, display_name, created_at FROM identity.users ORDER BY created_at DESC LIMIT 10;
SELECT user_id, type, value_normalized FROM identity.user_identities;
SELECT id, user_id, device_id, device_name, platform, last_used_at, revoked_at
  FROM identity.device_sessions ORDER BY created_at DESC LIMIT 10;
SELECT id, channel, target, purpose, attempts, consumed_at, expires_at
  FROM identity.otp_challenges ORDER BY created_at DESC LIMIT 10;
SELECT id, type, topic, aggregate_id, created_at, published_at
  FROM identity.outbox_events ORDER BY created_at DESC LIMIT 10;
```

Chat tables:

```sql
\dt chat.*
SELECT id, type, title, last_seq, last_event_seq, last_message_at, updated_at
  FROM chat.conversations ORDER BY updated_at DESC LIMIT 10;
SELECT conversation_id, user_id, role, joined_seq, left_seq, last_read_seq, muted_until
  FROM chat.conversation_members ORDER BY updated_at DESC LIMIT 20;
SELECT conversation_id, seq, mod_seq, sender_id, type, payload, sent_at
  FROM chat.messages ORDER BY sent_at DESC LIMIT 20;
```

Verification codes and refresh tokens are stored only as hashes; you cannot read them back from the database.

Any GUI client (DBeaver, IntelliJ Database) works with `localhost:54321`, db `messaging`, user `root`, password from `.env.dev`.

## Valkey

```powershell
dc exec valkey valkey-cli
```

| Key pattern | Meaning | TTL |
|---|---|---|
| `auth:deny:{sessionId}` | Revoked session; access tokens with this `sid` are rejected | access-token lifetime (10 min) |
| `ws:ticket:{ticket}` | One-time WebSocket ticket, value `userId\|sessionId\|deviceId` | 30 s |
| `conv:members:{conversationId}` | Active member ids of a conversation (set). The braces are part of the key | 24 h, rewritten on every membership change |
| `presence:<userId>` | Online connections (sorted set): member `deviceId\|gatewayId\|connId`, score = expiry epoch-ms. Written by ws-gateway on connect, heartbeat and close | 180 s key safety net; entries live 90 s unless renewed |

Local Valkey runs without persistence, so restarting the container clears all of these.

```text
SCAN 0 MATCH auth:deny:* COUNT 100
SCAN 0 MATCH ws:ticket:* COUNT 100
SMEMBERS "conv:members:{<conversationId>}"
TTL <key>
GET <key>
DEL <key>
FLUSHALL           # wipe everything (local only)
```

## Kafka

Open **Kafka UI** at http://localhost:8090 → cluster `local` → *Topics*.

| Topic | Producer | Content |
|---|---|---|
| `auth.session.revoked` | auth-service (via outbox) | `SESSION_REVOKED` events on logout, logout-all, session revoke, password reset, refresh-token reuse, device replacement or limit |
| `chat.messages.inbound`, `chat.receipts.inbound` | ws-gateway (or by hand from Kafka UI) | `msg.send` and `receipt.*` commands, key = conversation id, consumed by chat-worker |
| `chat.messages.inbound.dlq`, `chat.receipts.inbound.dlq` | chat-worker | Records that could not be processed, with `kafka_dlt-exception-*` headers explaining why |

`auth.session.revoked` records have headers `event-id` and `event-type`; the key is the user id. They appear about half a second after the request (outbox poll interval).

CLI alternative:

```powershell
dc exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
dc exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 `
  --topic auth.session.revoked --from-beginning --property print.key=true --property print.headers=true
```

## End-to-end chat over WebSocket (Postman)

Run auth-service, chat-service (`api` and `worker`) and ws-gateway. You need two users (A and B) who share a conversation (create it with `POST /conversations/direct` as A).

1. As A: `POST http://localhost:8081/auth/ws-ticket` with A's bearer token → copy `ticket`. Tickets work once and expire after 30 s, so get a fresh one for every connect.
2. Postman → *New* → *WebSocket*, URL `ws://localhost:8083/ws?ticket=<ticket>` → *Connect*. The first message is `auth.ok` with your `connId`. A 401 on connect means the ticket was used, expired or the session is logged out.
3. Do the same for B in a second WebSocket tab.
4. In A's tab send:

```json
{ "v": 1, "t": "msg.send", "id": "f-1", "ts": 0,
  "d": { "clientMsgId": "0199a000-0000-7000-8000-000000000002", "conversationId": "<conversationId>",
         "type": "TEXT", "body": "hi B" } }
```

A receives `msg.ack` (with `seq`); B receives `msg.new`. Sending the same frame again gives another `msg.ack` with the same `seq` and nothing new is stored.

5. In B's tab mark it read: `{ "v": 1, "t": "receipt.read", "id": "r-1", "ts": 0, "d": { "conversationId": "<conversationId>", "seq": <seq> } }`. A receives `receipt.update`.
6. `{ "v": 1, "t": "ping", "id": "p-1", "ts": 0, "d": {} }` → `pong`. Without any frame for 70 s the gateway closes the socket.
7. Log A out (`POST /auth/logout`): A's socket closes with code 4401.

To see `resync`: while both tabs are connected run `dc restart valkey`. When the gateway reconnects, every open socket receives a `resync` frame (the sockets stay open); presence entries come back with the next heartbeat (at most 30 s).

Valkey while connected: `ZRANGE presence:<userId> 0 -1 WITHSCORES` shows one `deviceId|local-gateway|connId` member per open socket; the score (expiry) moves forward every 30 s.

## Testing the worker without the gateway

You can also play the gateway's role from Kafka UI, without ws-gateway running. Start chat-service twice (profiles `api` and `worker`), create a conversation through chat-api (Postman), then in Kafka UI open topic `chat.messages.inbound` → *Produce Message*:

- **Key:** the conversation id
- **Value:**

```json
{
  "op": "msg.send",
  "frameId": "f-1",
  "clientMsgId": "0199a000-0000-7000-8000-000000000001",
  "conversationId": "<conversationId>",
  "type": "TEXT",
  "body": "hello from Kafka UI"
}
```

- **Headers** (JSON in Kafka UI):

```json
{ "userId": "<sender userId>", "deviceId": "dev-1", "gatewayId": "gw-local", "connId": "c-1" }
```

Check the result:

- `GET /conversations/{id}/messages` (as any member) shows the message; or in SQL:
  `SELECT seq, mod_seq, sender_id, client_msg_id, body FROM chat.messages WHERE conversation_id = '<id>' ORDER BY seq DESC LIMIT 5;`
- The sender's `last_read_seq` / `last_delivered_seq` in `chat.conversation_members` moved to the new `seq`.
- Producing the same value again (same `clientMsgId`) stores nothing new.
- A non-member `userId`, an empty body or `"type": "IMAGE"` stores nothing; the record is still consumed (the error frame goes to a gateway that does not exist yet).
- Invalid JSON or a missing header ends up in `chat.messages.inbound.dlq`.

Watching live delivery without a gateway: fake an online user and listen on the channel the worker publishes to:

```text
ZADD presence:<recipient userId> 9999999999999 "dev-2|gw-local|c-2"
SSUBSCRIBE gw:gw-local
```

Run `SSUBSCRIBE` in a second `valkey-cli` session; each `msg.ack` / `msg.new` / `receipt.update` shows up as `{"connIds":[...],"frame":{...}}`. Delete the fake entry afterwards (`DEL presence:<userId>`).

Receipts: produce to `chat.receipts.inbound` with the same key and headers and value `{"op":"receipt.read","conversationId":"<id>","seq":1}`; `last_read_seq` of that header user moves forward (never backwards).

## Service logs

Each service logs to its terminal. Useful lines from auth-service:

- `JWT signing key loaded, kid=...` or a warning that an ephemeral key was generated.
- `[DEV EMAIL] ...` / `[DEV SMS] ...` — verification codes when `AUTH_EMAIL_DELIVERY=log` / `AUTH_SMS_DELIVERY=log`. With the scripts, emails go to the Mailpit inbox at http://localhost:8025 instead.
- `Failed to deliver email message: ...` — the SMTP send failed (exception types only; see [08](08-troubleshooting.md)).

Actuator: `/actuator/health` and `/actuator/info` are public on every service.
