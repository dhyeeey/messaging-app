<h1 align="center">Messaging</h1>

<p align="center">
  <strong>Real-time direct and group chat across devices</strong><br>
  A dedicated WebSocket gateway and a unified processor for accounts, conversations and message delivery.
</p>

<p align="center">
  <a href="#inside-a-conversation">Product</a> ·
  <a href="#unified-architecture">Architecture</a> ·
  <a href="#the-life-of-a-message">Message flow</a> ·
  <a href="#catching-up-after-a-disconnect">Recovery</a> ·
  <a href="#identity-and-access">Access</a> ·
  <a href="#scaling-the-backend">Scaling</a> ·
  <a href="#integration-tests">Tests</a>
</p>

## Inside a conversation

> **Weekend hike** · Group chat
>
> **Priya** &nbsp; Meet at the north gate at six?
>
> **Arjun** &nbsp; ↳ *Meet at the north gate at six?*<br>
> The north gate opens at seven. Let's use the east entrance.

Open the group on your laptop after a day away. The unread divider takes you to the start of what you missed. Select Arjun's quote and the client loads the messages around Priya's question, even if it's hundreds of messages back. Jump to the latest replies to rejoin the conversation.

| In the app | What happens behind the screen |
| --- | --- |
| **Start a direct chat** | Search by name or username. The first send opens or creates the chat. If both people start typing independently, they end up in the same conversation. |
| **Bring people into a group** | Owners and admins manage membership. Join and departure notices sit in the timeline alongside the messages they affect. |
| **Follow a reply** | A quote points to the original message by ID. The server checks that the sender can see it before accepting the reply. |
| **Delete for everyone** | Connected devices remove the message immediately on receiving the deletion. Devices that were offline learn about it during sync. |
| **Manage linked devices** | Review active sessions, sign out a single device or close every session on the account. |

The [web client](frontend/src) uses **Next.js, React and TypeScript**. TanStack Query caches conversation lists. Zustand keeps pending sends and the [window of messages](frontend/src/lib/chat/message-window.ts) currently on screen. New arrivals can update the chat preview while you're reading older history without pulling you back to the bottom.

## Unified architecture

A browser can hold a socket open for hours and send only a handful of messages. The backend separates the cost of keeping that connection alive from the work each message creates. **Two Spring Boot applications** handle the two workloads.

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

## The life of a message

Priya presses **Send**. Her tab gives the message a `clientMsgId` and renders a pending bubble before the server replies. The [send payload](contracts/src/main/resources/schemas/ws/msg.send.v1.schema.json) contains everything needed to retry the same request.

```json
{
  "clientMsgId": "0195b623-3768-77f8-95c8-16951115b16a",
  "conversationId": "0195b613-7e21-734e-b78b-ab0da235e941",
  "type": "TEXT",
  "body": "Meet at the north gate at six?"
}
```

1. **Route the command.** The [gateway](services/ws-gateway/src/main/java/com/messaging/gateway/inbound/InboundForwarder.java) takes the sender's identity from the authenticated connection. It publishes `msg.send` to `chat.messages.inbound` with the conversation ID as the Kafka key.
2. **Commit the message.** The [processor](services/processing-service/src/main/java/com/messaging/chat/pipeline/MessageSendService.java) checks for a previous send, locks the conversation row, verifies membership and assigns the next position. The message and sequence counters commit together.
3. **Find the open tabs.** [Fanout](services/processing-service/src/main/java/com/messaging/chat/pipeline/Fanout.java) looks up active connections in Valkey and groups them by gateway. The sending tab gets `msg.ack`. Other connected tabs, including Priya's second device, get `msg.new`. One gateway can deliver the same event to several local sockets.

| What Priya sees | What the client knows |
| --- | --- |
| Clock · **Pending** | The tab is waiting for an acknowledgement. |
| ✓ · **Sent** | The server has stored the message and returned its ID and position. |
| ✓✓ · **Delivered** | Every other member has reported delivery or reading through that position. |
| Colored ✓✓ · **Read** | Every other member has reported reading through that position. An incoming message in a visible, active chat triggers a read receipt. |

The [conversation view](frontend/src/components/conversation-view.tsx) calculates group ticks from the lowest position reported by the other members in this session. [Receipts](services/processing-service/src/main/java/com/messaging/chat/pipeline/ReceiptService.java) travel through `chat.receipts.inbound`. Each member has a delivered position and a read position per conversation. Both only move forward. If Arjun reads through message 48 on his laptop, a delayed receipt for 42 from his phone can't move him back.

## Catching up after a disconnect

**What if Priya loses her connection just after the database commits?** Arjun can already see her question while she still sees a clock. When the [tab reconnects](frontend/src/lib/chat/realtime.tsx), it resends the pending message with the same `clientMsgId`. The processor finds the original row by conversation, sender and client ID, then returns the original message ID and position. The acknowledgement can repeat without creating a second message.

**What if Arjun deletes his reply while Priya's laptop is asleep?** Asking for messages newer than the last one on screen would miss the deletion. Each conversation therefore tracks two positions. Here's an example starting at message 40 and event 56.

| Change | Latest message position (`last_seq`) | Latest event (`last_event_seq`) |
| --- | ---: | ---: |
| Priya asks about the north gate | 41 | 57 |
| Arjun replies | 42 | 58 |
| Arjun deletes his reply | 42 | 59 |
| Priya suggests a new meeting point | 43 | 60 |

On reconnect, [the client](frontend/src/lib/api/chat.ts) uses `GET /sync` to identify changed conversations. For a chat cached through event 58, `GET /conversations/{id}/changes?sinceEventSeq=58` returns a deletion marker for 42 and the new message at 43. The marker lets the client remove a stale copy even though [ordinary history](services/processing-service/src/main/java/com/messaging/chat/query/MessageQueries.java) omits deleted messages.

## Identity and access

**From sign-in to an open socket.** Email verification uses a one-time code. Passwords are hashed with Argon2id. The browser keeps a short-lived access token in memory and a rotating refresh token in an HttpOnly cookie. To connect, it requests a single-use ticket from `POST /auth/ws-ticket`. The [gateway](services/ws-gateway/src/main/java/com/messaging/gateway/handshake/TicketHandshakeInterceptor.java) reads and deletes the ticket in one Valkey operation.

**Who can see the conversation?** [Membership changes](services/processing-service/src/main/java/com/messaging/chat/conversation/MembershipService.java) and sends lock the same conversation row. If a removal commits first, the next send from that member is rejected. If the send commits first, it appears before the removal notice. Rejoining starts a new history window at the new join notice.

**Signing out remotely.** A session revocation goes through a [transactional outbox](libs/common-outbox) to Kafka. Each gateway has its own consumer group so [every gateway](services/ws-gateway/src/main/java/com/messaging/gateway/revocation/SessionRevokedListener.java) receives the event and closes any matching sockets, including tabs connected to different replicas.

## Scaling the backend

The [Helm configuration](deploy/helm/services) scales gateways separately from processors. A burst of messages can increase Kafka lag even when the number of open sockets stays flat. KEDA watches both inbound topics and processor CPU, so it can add processors while existing sockets stay on their gateways.

Each new processor brings HTTP capacity, authentication and Kafka consumers together. That saves a network round trip for directory lookups, but a spike in sign-ins also scales the message consumers. The [decoupled branch](https://github.com/dhyeeey/messaging-app/tree/architecture/decoupled) gives those workloads separate deployments.

**One busy group has a limit.** Kafka partitions commands by conversation within each topic. Additional processors can handle different partitions in parallel. Writes to a single conversation still take turns on the same PostgreSQL row to preserve message order.

## Integration tests

The [JUnit suite](integration-tests/src/test/java/com/messaging/it/BackendIT.java) exercises real HTTP and WebSocket connections. Its [Testcontainers environment](integration-tests/src/test/java/com/messaging/it/BackendStack.java) runs two processors and two gateways against disposable PostgreSQL, Kafka, Valkey and Mailpit instances.

| Scenario | Assertion |
| --- | --- |
| Create chats on one replica and sync on another | Both the direct chat and the group appear. Reversing the participants returns the same direct chat. |
| Send from outside the conversation | The sender receives `NOT_A_MEMBER` and history stays empty. |
| Retry a send across gateways | Both acknowledgements reference one stored message. Receipts reach the sender and deletion appears in sync. |
| Send eight messages back to back | Acknowledgements and stored history match the original send order. |
| Sign out with two sockets on different gateways | Both connections close with code `4401`. |
