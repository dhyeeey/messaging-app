<h1 align="center">Messaging</h1>

<p align="center">
  <strong>Real-time direct and group chat across devices</strong><br>
  Four independent services for identity, conversation history, message processing and live connections.
</p>

<p align="center">
  <a href="#inside-a-conversation">Product</a> ·
  <a href="#decoupled-architecture">Architecture</a> ·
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

## Decoupled architecture

Signing in, opening a long history, sending a burst of messages and keeping a tab connected put different demands on the backend. Each workload has its own **Spring Boot application**, executable JAR and deployment. Each application starts directly in its role without a Spring profile switch.

```mermaid
flowchart TB
    Web["Web client"] -->|Sign-in and tickets| Auth["Auth service"]
    Web -->|Groups, history and sync| API["Chat API"]
    API -->|User lookup| Auth
    Web <-->|WebSocket| GW["WebSocket gateway"]
    GW -->|Commands| K["Kafka"]
    K --> Worker["Chat worker"]
    Auth --> DB[("PostgreSQL")]
    API <--> DB
    Worker -->|Commit| DB
    Worker -->|After commit| V["Valkey"]
    V -->|Live events| GW
```

| Application | Responsibility |
| --- | --- |
| [Auth service](services/auth-service) | Verifies accounts, signs access tokens, publishes verification keys and issues socket tickets. |
| [Chat API](services/chat-api) | Creates conversations, manages membership and serves paginated history and incremental updates. |
| [Chat worker](services/chat-worker) | Consumes Kafka commands, validates writes, advances receipts and routes live events. Its HTTP endpoints are for management only. |
| [WebSocket gateway](services/ws-gateway) | Authenticates connections, tracks presence and moves frames between browsers and the messaging backend. |

The API and worker share [chat-store](libs/chat-store), a Java library containing the persistence model and jOOQ queries. Both operate on the same PostgreSQL chat tables. Identity lives in a separate schema. When the API needs user details, its [directory client](services/chat-api/src/main/java/com/messaging/chat/directory/RestUserDirectory.java) calls `POST /users/batch` on the auth service with the caller's bearer token.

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
2. **Commit the message.** The [chat worker](services/chat-worker/src/main/java/com/messaging/chat/pipeline/MessageSendService.java) checks for a previous send, locks the conversation row, verifies membership and assigns the next position. The message and sequence counters commit together.
3. **Find the open tabs.** [Fanout](services/chat-worker/src/main/java/com/messaging/chat/pipeline/Fanout.java) looks up active connections in Valkey and groups them by gateway. The sending tab gets `msg.ack`. Other connected tabs, including Priya's second device, get `msg.new`. One gateway can deliver the same event to several local sockets.

| What Priya sees | What the client knows |
| --- | --- |
| Clock · **Pending** | The tab is waiting for an acknowledgement. |
| ✓ · **Sent** | The server has stored the message and returned its ID and position. |
| ✓✓ · **Delivered** | Every other member has reported delivery or reading through that position. |
| Colored ✓✓ · **Read** | Every other member has reported reading through that position. An incoming message in a visible, active chat triggers a read receipt. |

The [conversation view](frontend/src/components/conversation-view.tsx) calculates group ticks from the lowest position reported by the other members in this session. [Receipts](services/chat-worker/src/main/java/com/messaging/chat/pipeline/ReceiptService.java) travel through `chat.receipts.inbound`. Each member has a delivered position and a read position per conversation. Both only move forward. If Arjun reads through message 48 on his laptop, a delayed receipt for 42 from his phone can't move him back.

## Catching up after a disconnect

**What if Priya loses her connection just after the database commits?** Arjun can already see her question while she still sees a clock. When the [tab reconnects](frontend/src/lib/chat/realtime.tsx), it resends the pending message with the same `clientMsgId`. The worker finds the original row by conversation, sender and client ID, then returns the original message ID and position. The acknowledgement can repeat without creating a second message.

**What if Arjun deletes his reply while Priya's laptop is asleep?** Asking for messages newer than the last one on screen would miss the deletion. Each conversation therefore tracks two positions. Here's an example starting at message 40 and event 56.

| Change | Latest message position (`last_seq`) | Latest event (`last_event_seq`) |
| --- | ---: | ---: |
| Priya asks about the north gate | 41 | 57 |
| Arjun replies | 42 | 58 |
| Arjun deletes his reply | 42 | 59 |
| Priya suggests a new meeting point | 43 | 60 |

On reconnect, [the client](frontend/src/lib/api/chat.ts) uses `GET /sync` to identify changed conversations. For a chat cached through event 58, `GET /conversations/{id}/changes?sinceEventSeq=58` returns a deletion marker for 42 and the new message at 43. The marker lets the client remove a stale copy even though [ordinary history](services/chat-api/src/main/java/com/messaging/chat/query/MessageQueries.java) omits deleted messages.

## Identity and access

**From sign-in to an open socket.** Email verification uses a one-time code. Passwords are hashed with Argon2id. The browser keeps a short-lived access token in memory and a rotating refresh token in an HttpOnly cookie. To connect, it requests a single-use ticket from `POST /auth/ws-ticket`. The [gateway](services/ws-gateway/src/main/java/com/messaging/gateway/handshake/TicketHandshakeInterceptor.java) reads and deletes the ticket in one Valkey operation.

**Who can see the conversation?** [Membership changes](services/chat-api/src/main/java/com/messaging/chat/conversation/MembershipService.java) and sends lock the same conversation row. If a removal commits first, the next send from that member is rejected. If the send commits first, it appears before the removal notice. Rejoining starts a new history window at the new join notice.

**Signing out remotely.** A session revocation goes through a [transactional outbox](libs/common-outbox) to Kafka. Each gateway has its own consumer group so [every gateway](services/ws-gateway/src/main/java/com/messaging/gateway/revocation/SessionRevokedListener.java) receives the event and closes any matching sockets, including tabs connected to different replicas.

## Scaling the backend

The [Helm configuration](deploy/helm/services) lets each service respond to a different source of load.

| When load grows | What can scale independently |
| --- | --- |
| A wave of sign-ins increases password hashing work | Auth service replicas |
| Returning devices page through history | Chat API replicas |
| Messages or receipts accumulate in Kafka | Chat worker replicas, driven by KEDA using consumer lag and CPU |
| More browsers connect and exchange frames | Gateway replicas |

The split adds a network dependency for user lookups. The API and worker also share a database, so a slow chat query can still compete with writes for database resources. The [unified branch](https://github.com/dhyeeey/messaging-app/tree/main) combines identity, HTTP requests and Kafka consumers in one processor.

**One busy group has a limit.** Kafka partitions commands by conversation within each topic. More workers can process different partitions in parallel. Writes to a single conversation still take turns on the same PostgreSQL row to preserve message order.

## Integration tests

The [JUnit suite](integration-tests/src/test/java/com/messaging/it/BackendIT.java) exercises real HTTP and WebSocket connections. Its [Testcontainers environment](integration-tests/src/test/java/com/messaging/it/BackendStack.java) runs two auth instances, two chat API instances, one worker and two gateways against disposable PostgreSQL, Kafka, Valkey and Mailpit instances.

| Scenario | Assertion |
| --- | --- |
| Create chats on one replica and sync on another | Both the direct chat and the group appear. Reversing the participants returns the same direct chat. |
| Send from outside the conversation | The sender receives `NOT_A_MEMBER` and history stays empty. |
| Retry a send across gateways | Both acknowledgements reference one stored message. Receipts reach the sender and deletion appears in sync. |
| Send eight messages back to back | Acknowledgements and stored history match the original send order. |
| Sign out with two sockets on different gateways | Both connections close with code `4401`. |
