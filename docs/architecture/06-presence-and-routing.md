# 06 — Presence and routing

## `PresenceRegistry` (Valkey implementation, in `libs/presence`, implemented)
- `register(userId, PresenceEntry(deviceId, gatewayId, connId))` — TTL from `messaging.presence.ttl` (default 90 s)
- `heartbeat(gatewayId, LocalConnection[])` — about every 30 s, pipelined
- `deregister(userId, PresenceEntry)`
- `lookup(userId) → [PresenceEntry]` (non-expired only)
- `lookupAll(userIds[]) → map` — one pipelined round trip, used for group fan-out (D25)

No part of an entry may contain `|`; malformed members found in Valkey are skipped.

**Model:** per-user sorted set `presence:{userId}`; member = `deviceId|gatewayId|connId`; score = expiry epoch-ms; lookup = `ZRANGEBYSCORE now +inf`; key-level `EXPIRE` as a safety net. TTL ≈ 90 s, heartbeat ≈ 30 s. Graceful shutdown deregisters all local connections. A crashed pod's entries simply expire. `gatewayId` = pod name.

The interface keeps the store swappable (e.g. Apache Ignite) without touching callers.

## `DeliveryTransport`
`publish(gatewayId, GatewayDelivery{connIds, frame})` over Valkey **sharded** Pub/Sub channel `gw:{gatewayId}` (`SPUBLISH`/`SSUBSCRIBE`, D28). Fire-and-forget is acceptable because Postgres plus `sync` is the durable path. Payload schema: `contracts/schemas/delivery/gateway-delivery.v1.schema.json`; the gateway writes `frame` unchanged to each listed connection it still holds.

Spring Data Redis has no sharded Pub/Sub API yet, so `ValkeyDeliveryTransport` sends the raw `SPUBLISH` command; the gateway's `DeliverySubscriber` opens its own Lettuce pub/sub connection and calls `ssubscribe`. It starts before the web server accepts sockets and stops after it. Self-healing (D49): an unexpected server-side unsubscribe (cluster resharding, Lettuce issue #3213) triggers a new `SSUBSCRIBE`; after a reconnect the gateway subscribes again and sends every local socket a `resync` frame, because messages published while disconnected are lost (clients catch up with REST sync).

## Gateway side (Phase 5)
- On connect: `register` with the pod's `gatewayId` and a fresh `connId`; on close: `deregister`. Valkey errors are logged; the socket keeps working and the next heartbeat restores the entry.
- Heartbeat: one pipelined `heartbeat(gatewayId, openConnections)` every 30 s (`messaging.gateway.heartbeat-interval`), on a dedicated thread.
- Shutdown: the first lifecycle bean to stop closes every socket with 1012 and deregisters it, so clients reconnect to another pod at once instead of waiting for the TTL.
- Delivery: for each `{connIds, frame}` on `gw:{gatewayId}`, the frame is queued unchanged on each listed local socket; unknown `connId`s are ignored.

## Recipients
The worker reads recipients from Postgres under the conversation lock, not from the membership cache (D47).

## Membership cache (D20)
`chat-service` keeps `conv:members:{conversationId}` (a Valkey set of user IDs) write-through on every membership change, and rebuilds it on a miss when it needs it. `ws-gateway` only reads it.

The braces are literal: the key is e.g. `conv:members:{0199...}`, a cluster hash tag, so the temporary key used for an atomic replace sits in the same slot. Write-through runs after commit and replaces the set with `RENAME`; a rebuild after a miss uses `RENAMENX`, so it never overwrites a newer write-through. If Valkey fails during a write-through, the key is deleted so the next reader rebuilds it. Sets expire after 24 h as a safety net. Readers must treat a missing key as "unknown", not "no members".

## Ephemeral signals
- **Typing:** gateway checks the sender is in `conv:members:{conversationId}`, then looks up presence of the other members and publishes to their gateways. Throttled. Cache miss ⇒ drop. Never touches Kafka or Postgres.
- **Online / last-seen:** `lastseen:{userId}` in Valkey, updated by the gateway on connect, heartbeat and disconnect (D29). Presence is delivered on demand (when a client opens a chat), not broadcast to all contacts.

## WS ticket (D35)
`auth-service` writes `ws:ticket:{id}` (30 s TTL, value = `userId|sid|deviceId`); the gateway consumes it with `GETDEL`, so it is single-use.

## Session revocation
`ws-gateway` consumes `auth.session.revoked` with a **per-pod consumer group** (D27, group `ws-gateway-<gatewayId>`, starting at the latest offset) and closes sockets for that `sid` immediately with close code 4401; it also checks the Valkey denylist during the handshake (fail-open). Sockets are not re-authenticated when the access token expires; revocation is push-based.
