<h1 align="center">Messaging</h1>

<p align="center">
  <strong>Real-time direct and group chat across devices</strong><br>
  A dedicated WebSocket gateway and a unified processor for accounts, conversations and message delivery.
</p>

<p align="center">
  <a href="#features">Features</a> ·
  <a href="#unified-architecture">Architecture</a> ·
  <a href="#message-delivery">Message flow</a> ·
  <a href="#recovery-and-synchronization">Recovery</a> ·
  <a href="#identity-and-access">Access</a> ·
  <a href="#scaling-the-backend">Scaling</a> ·
  <a href="#integration-tests">Tests</a>
</p>

## Features

Messaging is a web application for direct and group conversations. WebSockets deliver messages and receipts to connected devices. After a disconnect, the client retrieves missed changes from PostgreSQL through the HTTP API.

| Feature | Behavior |
| --- | --- |
| Direct messaging | Users can search by name or username. The first message starts a conversation or resumes the existing one for that pair of accounts. |
| Group management | Owners and administrators manage membership. The conversation timeline records when members join or leave. |
| History and replies | An unread divider marks the first unread message. Selecting a quoted reply loads the original message and surrounding history, even outside the current page. |
| Message deletion | Deleting a message for everyone removes it from connected clients. Offline devices apply the deletion during synchronization. |
| Linked devices | Users can review active sessions and sign out of an individual device or all devices. |

The [web client](frontend/src) uses **Next.js, React and TypeScript**. TanStack Query caches conversation lists. Zustand tracks pending messages and the [visible message window](frontend/src/lib/chat/message-window.ts). Incoming messages update conversation previews without disrupting the current scroll position.

## Unified architecture

Two **Spring Boot applications** separate long-lived WebSocket connections from HTTP requests and message processing. Gateway capacity can scale independently of message volume.

```mermaid
flowchart TB
    Web["Web client"] -->|Sign-in, groups, history and sync| P["Processing service"]
    Web <-->|WebSocket| GW["WebSocket gateway"]
    GW -->|Commands| K["Kafka"]
    K -->|Messages and receipts| P
    P <-->|Accounts and conversations| DB[("PostgreSQL")]
    P -->|Tickets and live events| V["Valkey"]
    V -->|Live delivery| GW
```

| Application | Responsibility |
| --- | --- |
| [WebSocket gateway](services/ws-gateway) | Redeems connection tickets, tracks presence, forwards commands to Kafka and delivers events to open sockets. It has no database connection. |
| [Processing service](services/processing-service) | Serves the HTTP API, manages accounts and groups, consumes Kafka commands, stores messages and routes live events. |

Inside the processor, [identity](services/processing-service/src/main/java/com/messaging/auth) and [chat](services/processing-service/src/main/java/com/messaging/chat) have separate Java packages and PostgreSQL schemas. Both use the same connection pool. When chat needs user details, the [local directory](services/processing-service/src/main/java/com/messaging/auth/directory/LocalUserDirectory.java) resolves them inside the JVM. Password hashing runs on a bounded executor, and Kafka listeners have their own concurrency settings.

The backend runs on **Java 25 and Spring Boot 4**. Spring Data JPA maps the domain model, jOOQ handles queries and sequence allocation, and Liquibase manages PostgreSQL schema changes.

## Message delivery

The client assigns each outgoing message a `clientMsgId` and displays it as pending. It reuses this identifier on retries. The [WebSocket contract](contracts/src/main/resources/schemas/ws/msg.send.v1.schema.json) defines the `msg.send` payload.

```json
{
  "clientMsgId": "0195b623-3768-77f8-95c8-16951115b16a",
  "conversationId": "0195b613-7e21-734e-b78b-ab0da235e941",
  "type": "TEXT",
  "body": "Deployment complete."
}
```

1. **Route the command.** The [gateway](services/ws-gateway/src/main/java/com/messaging/gateway/inbound/InboundForwarder.java) takes the sender's identity from the authenticated connection. It publishes `msg.send` to `chat.messages.inbound` with the conversation ID as the Kafka key.
2. **Commit the message.** The [processor](services/processing-service/src/main/java/com/messaging/chat/pipeline/MessageSendService.java) checks for a previous send, locks the conversation row, verifies membership and assigns the next position. The message and sequence counters commit together.
3. **Distribute the event.** After the transaction commits, [Fanout](services/processing-service/src/main/java/com/messaging/chat/pipeline/Fanout.java) looks up active connections in Valkey and groups them by gateway. The originating connection receives `msg.ack`. All other active connections for conversation members receive `msg.new`, including the sender's other devices.

| Status | Meaning |
| --- | --- |
| **Pending** | The client is waiting for an acknowledgement. |
| **Sent** | The server has stored the message and returned its ID and sequence number. |
| **Delivered** | All other members have reported delivery or a read receipt through this message. |
| **Read** | All other members have reported reading through this message. A visible, active conversation triggers a read receipt for incoming messages. |

The [conversation view](frontend/src/components/conversation-view.tsx) determines group delivery and read status from the lowest position reported by the other members in this session. [Receipts](services/processing-service/src/main/java/com/messaging/chat/pipeline/ReceiptService.java) travel through `chat.receipts.inbound`. Each member has a delivered position and a read position per conversation. Both positions advance monotonically, so delayed receipts from another device cannot reverse progress.

## Recovery and synchronization

**Idempotent retries.** A connection can drop after a message commits but before the acknowledgement reaches the sender. On [reconnection](frontend/src/lib/chat/realtime.tsx), the client retries pending messages with their original `clientMsgId`. The processor looks up the conversation ID, sender ID and client message ID together. If the message already exists, it returns the stored ID and sequence number without inserting another row.

**Incremental synchronization.** Each conversation tracks message order and change order separately. A deletion advances the event sequence while preserving the original message positions. This allows clients to discover changes to messages they already have.

| Change | Latest message position (`last_seq`) | Latest event (`last_event_seq`) |
| --- | ---: | ---: |
| Message stored | 41 | 57 |
| Reply stored | 42 | 58 |
| Reply deleted | 42 | 59 |
| Next message stored | 43 | 60 |

On reconnect, [the client](frontend/src/lib/api/chat.ts) uses `GET /sync` to identify changed conversations. For a chat cached through event 58, `GET /conversations/{id}/changes?sinceEventSeq=58` returns a deletion marker for 42 and the new message at 43. The marker lets the client remove a stale copy even though [ordinary history](services/processing-service/src/main/java/com/messaging/chat/query/MessageQueries.java) omits deleted messages.

## Identity and access

**Authentication.** Email verification uses a one-time code. Passwords are hashed with Argon2id. The browser keeps a short-lived access token in memory and a rotating refresh token in an HttpOnly cookie. To connect, it requests a single-use ticket from `POST /auth/ws-ticket`. The [gateway](services/ws-gateway/src/main/java/com/messaging/gateway/handshake/TicketHandshakeInterceptor.java) reads and deletes the ticket in one Valkey operation.

**Membership and history.** [Membership changes](services/processing-service/src/main/java/com/messaging/chat/conversation/MembershipService.java) and sends lock the same conversation row. If a removal commits first, the next send from that member is rejected. If the send commits first, it appears before the removal notice. Rejoining starts a new history window at the new join notice.

**Session revocation.** The processor publishes revocation events through a [transactional outbox](libs/common-outbox) to Kafka. Each gateway has its own consumer group so [every gateway](services/ws-gateway/src/main/java/com/messaging/gateway/revocation/SessionRevokedListener.java) receives the event and closes any matching sockets, including tabs connected to different replicas.

## Scaling the backend

The [Helm configuration](deploy/helm/services) scales gateways separately from processors. A burst of messages can increase Kafka lag even when the number of open sockets stays flat. KEDA watches both inbound topics and processor CPU, so it can add processors while existing sockets stay on their gateways.

Each new processor brings HTTP capacity, authentication and Kafka consumers together. That saves a network round trip for directory lookups, but a spike in sign-ins also scales the message consumers. The [decoupled branch](https://github.com/dhyeeey/messaging-app/tree/architecture/decoupled) gives those workloads separate deployments.

**Per-conversation ordering.** Kafka partitions commands by conversation within each topic. Additional processors can handle different partitions in parallel. A PostgreSQL row lock serializes message writes within each conversation to preserve order.

## Integration tests

The [JUnit suite](integration-tests/src/test/java/com/messaging/it/BackendIT.java) exercises real HTTP and WebSocket connections. Its [Testcontainers environment](integration-tests/src/test/java/com/messaging/it/BackendStack.java) runs two processors and two gateways against disposable PostgreSQL, Kafka, Valkey and Mailpit instances.

| Scenario | Assertion |
| --- | --- |
| Create chats on one replica and sync on another | Both the direct chat and the group appear. Reversing the participants returns the same direct chat. |
| Send from outside the conversation | The sender receives `NOT_A_MEMBER` and history stays empty. |
| Retry a send across gateways | Both acknowledgements reference one stored message. Receipts reach the sender and deletion appears in sync. |
| Send eight messages back to back | Acknowledgements and stored history match the original send order. |
| Sign out with two sockets on different gateways | Both connections close with code `4401`. |
