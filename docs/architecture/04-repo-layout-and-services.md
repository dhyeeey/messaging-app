# 04 — Repository layout and services

## Layout
```
/pom.xml            # aggregator (modules only)
/platform-bom       # parent POM / dependency management
/contracts          # NOT a Spring app: WS frame + Kafka event schemas, generated Java/TS types
/libs               # shared infrastructure only (D17), never domain code or tables
  /common-core      # UUIDv7, error model, clock
  /common-web       # MVC exception handling, request logging, CORS defaults
  /common-security  # JWT resource-server config (JWKS), authenticated principal (sub/sid/did)
  /common-kafka     # topic names, producer/consumer setup, DLQ recoverer, trace/user headers
  /presence         # PresenceRegistry, DeliveryTransport + Valkey implementations
  /common-outbox    # outbox relay (FOR UPDATE SKIP LOCKED); used by auth-service for auth.session.revoked
/services
  /auth-service
  /chat-service     # profiles: api | worker | migrate
  /ws-gateway
/frontend           # Next.js web client (D50)
/deploy
  /docker-compose   # local infra (owner runs it)
  /helm             # D51, built in the Kubernetes phase
    /charts/spring-service   # one reusable chart for every Spring workload
    /charts/frontend
    /services       # values per workload: auth-service, chat-api, chat-worker, ws-gateway, frontend
    /platform       # umbrella chart + per-environment values
  /k8s              # operator CRs: CloudNativePG, Strimzi, Valkey
/docs               # architecture, ADRs, guides
```

The web client reaches the services same-origin (D50): `/auth/*` and `/users/*` go to auth-service, `/conversations/*` and `/sync` to `chat-api` (Next rewrites in dev, ingress in Kubernetes); the WebSocket goes straight to `ws-gateway`.

Liquibase changelogs live inside each service at `src/main/resources/db/changelog` (D34). Every service with a schema has a `migrate` profile: it runs Liquibase and exits. The Helm pre-upgrade Job runs the service image with that profile.

Kafka topics are declared in code by the service that owns them (`KafkaTopicsConfig`, D40) and created at startup by Spring Boot's `KafkaAdmin`.

## Services

The POC has three services, run as four processes: `auth-service`, `chat-api`, `chat-worker`, `ws-gateway`. Push notifications are out of scope (D38); media is part of `chat-service` (D39).

**auth-service** (Spring MVC + JPA, schema `identity`)
Registration and login by email, username or phone (see `08-auth-and-sessions.md`), rotating refresh tokens, logout, logout-all, device list/revoke, JWKS, WS ticket. User directory (D33): `GET /users/{id}`, `POST /users/batch` (up to 200 ids), exact lookup `GET /users/by-username/{username}`, people search `GET /users/search?q=` (D56); phone contact discovery and profile update come later. Publishes `auth.session.revoked` through its outbox. Future: OAuth2/OIDC; the directory may split into a `user-service`.

**chat-service** (Spring MVC + JPA, schema `chat`) — one codebase, **two run modes chosen by Spring profile `api` or `worker`**:
- `api`: serves HTTP to users — conversation list, create conversation, members, keyset history, reactions, `/sync` (D19), media upload and download URLs (D39). Controllers are `@Profile("api")`. Load follows user behaviour (bursty when people open the app). Edits, deletes and receipts arrive over WebSocket, not REST (D26).
- `worker`: no HTTP API (actuator only). Consumes `chat.messages.inbound` (send/edit/delete) and `chat.receipts.inbound`: authorizes, de-duplicates, checks referenced uploads, assigns `seq`/`mod_seq`, saves, fans out to online recipients. Kafka listeners are enabled only in this profile. Load follows message rate. **Implemented (Phase 4):** `msg.send` (TEXT only) and receipts, in package `com.messaging.chat.pipeline`; edit/delete and media come later. Consumer threads per pod: `WORKER_CONCURRENCY` (default 4).
- `chat-service` maintains the Valkey membership cache `conv:members:{conversationId}` (D20).
- **chat-api endpoints (implemented):** `POST /conversations/direct {userId}` (idempotent: 201 new, 200 existing), `POST /conversations/groups {title, memberIds}`, `GET /conversations?cursor=&limit=` (active conversations, newest activity first, with `unreadCount`), `GET /conversations/{id}`, `PATCH /conversations/{id} {title}`, `POST /conversations/{id}/members {userIds}`, `DELETE /conversations/{id}/members/{userId}`, `PUT /conversations/{id}/members/{userId}/role {role}`, `POST /conversations/{id}/leave`, `PUT /conversations/{id}/mute {until}`, `GET /conversations/{id}/messages?before=|after=&limit=`, `GET /conversations/{id}/messages/{messageId}` (D54), `GET /conversations/{id}/changes?sinceEventSeq=` (D45), `GET /sync?since=&afterId=&limit=` (D19). Non-members get 404. Groups only; creating `CHANNEL` conversations is not exposed yet (needs fan-out-on-read). Group rules: OWNER/ADMIN add, remove and rename; only the OWNER changes roles; when the OWNER leaves, the longest-standing ADMIN (else MEMBER) becomes OWNER. Membership changes write SYSTEM messages (`contracts/schemas/messages/system-payload.v1.schema.json`).
- **Dependency on auth-service:** before creating a direct chat or adding members, `chat-api` checks that the users exist with `POST {AUTH_BASE_URL}/users/batch`, forwarding the caller's access token (2 s connect / 3 s read timeout; 503 `USER_DIRECTORY_UNAVAILABLE` on failure). Never inside a DB transaction.
- Same domain code, same tables, same Docker image. Helm deploys it twice: Deployment `chat-api` (`SPRING_PROFILES_ACTIVE=api`) and `chat-worker` (`SPRING_PROFILES_ACTIVE=worker`). `chat-api` scales on CPU/RPS; `chat-worker` scales on Kafka consumer lag via KEDA.
- **Why not one Deployment doing both:** a message backlog would starve user-facing requests, and scaling one would scale the other.
- **Why not two separate apps:** both need the same tables and rules (membership checks, `seq` assignment, message model). Separate apps would have to share a database (schema changes then need lock-step deploys) or call each other for everything (extra hop, extra failure mode).
- **Table ownership rule:** exactly one service owns each table. `chat-service` owns the whole `chat` schema; `auth-service` owns `identity`. If it grows too big, split by domain (e.g. a `channels-service` or `media-service`), not by api-vs-worker.

**ws-gateway** — holds sockets only (Spring WebSocket on a servlet container with virtual threads; each socket has a bounded outbound queue drained by one virtual thread, D48). No DB. Authenticates (WS ticket from Valkey in the connect URL, D35/D48), enforces frame-size limits (no rate limiting in the POC, D46), forwards frames to Kafka, consumes its own sharded delivery channel `gw:{gatewayId}` (D28), maintains presence leases and last-seen (D29), routes typing using the membership cache (D20), consumes `auth.session.revoked` with a per-pod group (D27).
- **Implemented (Phase 5, package `com.messaging.gateway`):** `GET /ws?ticket=` handshake, `auth.ok`, `ping`/`pong`, forwarding of `msg.send` and `receipt.delivered`/`receipt.read` to Kafka, delivery from `gw:{gatewayId}`, presence register/heartbeat/deregister, closing sockets of revoked sessions, closing all sockets with 1012 on shutdown. Not yet: typing, last-seen, `reconnect` frame, edits/deletes.

## Common to all services
Stateless, 12-factor config, Actuator health groups, graceful shutdown, JSON logs in deployments (`LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`; plain text locally), trace IDs propagated through Kafka headers.
