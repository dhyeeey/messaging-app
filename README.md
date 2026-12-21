<h1 align="center">Messaging</h1>

<p align="center">
  Real-time direct and group chat for the web. Pick up the conversation on any signed-in device.
</p>

<p align="center">
  <a href="#try-it-locally">Quick start</a> ·
  <a href="#architecture">Decoupled architecture</a> ·
  <a href="#when-a-connection-drops">Message recovery</a> ·
  <a href="#testing">Testing</a>
</p>

## What you can do

- **Start a conversation.** Find people by name or username and start a direct chat or a group.
- **Follow a busy chat.** Resume at the first unread message. Select a quoted reply to jump back to the original.
- **Track a message.** See when a message is sent, delivered and read. Deleting it for everyone updates the conversation across devices.
- **Manage your sessions.** Open **Linked devices** to review active sessions and sign out remotely.

## Try it locally

Install **JDK 25**, **Maven 3.9+**, **Node.js 24+** and **pnpm**. With Docker Desktop running, open PowerShell at the repository root.

```powershell
.\scripts\start-all.ps1 -Hidden
```

The [launcher](scripts/start-all.ps1) brings up Docker Compose, builds the services, applies migrations and starts the web client.

1. Open [Messaging](http://localhost:3000) and register. Find the verification code in [Mailpit](http://localhost:8025).
2. Register a second account in a private browser window. Leave it on the chat list.
3. Choose **New chat** in the first window and message the second account. Watch the delivery ticks change when you open the chat in the second window.

Run `.\scripts\status.ps1` to check service health and `.\scripts\stop-all.ps1` to shut down.

## Architecture

This branch splits the backend into **four independently deployable Spring Boot applications**. When messages queue up in Kafka, you can add workers while the gateways keep their WebSocket connections open.

```mermaid
flowchart TB
    Web[Next.js client] -->|Sign-in and tickets| Auth[Auth service]
    Web -->|History and sync| API[Chat API]
    API -->|User lookup| Auth
    Web <-->|WebSocket| GW[WebSocket gateway]
    GW -->|Sends and receipts| K[Kafka]
    K --> Worker[Chat worker]
    API <--> DB[(PostgreSQL)]
    Auth --> DB
    Worker -->|Save message| DB
    Worker -->|After commit| V[Valkey]
    V -->|Live delivery| GW
```

| Component | Port | Role |
| --- | ---: | --- |
| [Web client](frontend/src) | 3000 | Next.js and React render chats. Zustand tracks pending sends and live updates. |
| [Auth service](services/auth-service) | 8081 | Verifies identities, manages sessions and issues one-time WebSocket tickets. |
| [Chat API](services/chat-api) | 8082 | Manages groups, checks membership and serves history and sync requests. |
| [Chat worker](services/chat-worker) | 8092 | Consumes Kafka commands, stores messages and routes updates. Its HTTP port exposes management endpoints only. |
| [WebSocket gateway](services/ws-gateway) | 8083 | Tracks connected devices, forwards commands to Kafka and delivers updates over open sockets. |

The API and worker share [chat-store](libs/chat-store) for database access. Each has its own executable JAR, Docker image and [deployment](deploy/helm/services). Only the auth service holds the JWT signing key.

For the same client with two backend applications, see [the unified architecture](https://github.com/dhyeeey/messaging-app/tree/main).

## When a connection drops

Imagine sending **“Meet at six?”** just as your connection drops. The server saved the message, but your browser missed the acknowledgement. Why does the other person see only one copy?

1. **Retry with the same ID.** When the tab reconnects, the [client](frontend/src/lib/chat/realtime.tsx) resends pending messages with their original `clientMsgId`.
2. **Keep the original position.** Kafka partitions commands by conversation ID. The [send handler](services/chat-worker/src/main/java/com/messaging/chat/pipeline/MessageSendService.java) checks the conversation, sender and client ID before allocating a sequence number. A retry gets the original message ID and position.
3. **Catch up on missed changes.** Valkey routes live updates to connected devices. After a disconnect, the client uses [sync and change requests](frontend/src/lib/api/chat.ts) to recover missed messages and deletions from PostgreSQL.

## Testing

| Command | What it checks |
| --- | --- |
| `mvn test` | Registration proof expiry and reuse, plus history visibility when a member leaves and rejoins. |
| `mvn -Pintegration verify` | Registration, login, messaging across gateways, membership checks, ordering, retries, deletion and logout. Requires Docker. |

The [integration suite](integration-tests/src/test/java/com/messaging/it/BackendIT.java) runs two auth replicas, two chat API replicas, one worker and two gateways against disposable PostgreSQL, Kafka, Valkey and Mailpit containers. Your local chats stay untouched.
