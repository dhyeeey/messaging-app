# 05 — Core message flow (at-least-once + idempotent)

1. Client sends `msg.send {clientMsgId(uuid), conversationId, type, body, uploadIds?}` over WebSocket.
2. `ws-gateway` (socket already authenticated at the handshake, D48) checks the frame shape and publishes to Kafka topic `chat.messages.inbound` with **key = conversationId** (per-conversation ordering). Headers: `userId`, `deviceId`, `gatewayId`, `connId` (D47), `traceId` (optional). Value: `contracts/schemas/kafka/chat.messages.inbound.v1.schema.json`. If the Kafka publish fails, the gateway returns `error {code}` so the client retries with the same `clientMsgId`.
3. `chat-service` (`worker` profile) processes it, committing the Kafka offset **only after the DB transaction commits** (D24):
   - checks membership/permissions (member with `left_seq IS NULL`) and, for each `uploadId`, that the `chat.uploads` row belongs to the sender and is `READY` (D39);
   - idempotency: looks up `(conversation_id, sender_id, client_msg_id)` **before** touching counters; a duplicate skips to step 4 and re-sends both the ack and `msg.new`;
   - assigns `seq` and the event seq with `UPDATE conversations SET last_seq = last_seq + 1, last_event_seq = last_event_seq + 1 … RETURNING last_seq, last_event_seq` in the same transaction;
   - inserts the message with `mod_seq = last_event_seq`, creates `attachments` rows, updates `last_message_id`, `last_message_at`, `last_sender_id` (no preview, D23), advances the sender's own read/delivered cursors (D36). A plain insert is enough: records with the same `clientMsgId` share a partition and are processed one at a time, and a unique violation would only roll back and retry into the duplicate path;
   - reads the recipients (active members) from Postgres while still holding the conversation row lock (D47);
   - **implemented (Phase 4):** `TEXT` only; `uploadIds` and other types are rejected with `UNSUPPORTED_TYPE` until uploads exist. Body must be non-blank and at most 64 KiB (UTF-8); `replyToMessageId` must be a non-deleted message the sender can see.
4. After commit: `msg.ack {frameId, clientMsgId, conversationId, messageId, seq, sentAt}` goes **directly to the `gatewayId` + `connId` from the Kafka headers**; `msg.new` (same shape as a history item) goes to every other connection of every member, including the sender's other devices, found via one pipelined presence lookup and published once per gateway to `gw:{gatewayId}` (sharded Pub/Sub, D28). Group size is capped (default 256) until a separate fan-out stage exists (D25).
   - Rejections (`NOT_A_MEMBER`, `INVALID_MESSAGE`, `INVALID_REPLY`, `UNSUPPORTED_TYPE`) roll back, send `error {code, message, frameId, clientMsgId, conversationId}` to the sending connection and commit the offset.
5. Live delivery is best-effort; **Postgres is the source of truth**. Offline users get no push in the POC (D38); they catch up with `sync` when they open the app.
6. Receipts: `receipt.delivered` / `receipt.read` go WS → `chat.receipts.inbound` (key = conversationId) → worker, which updates cursors on `conversation_members` (`last_delivered_seq`, `last_read_seq`) with atomic `GREATEST` and fans out `receipt.update {conversationId, userId, deliveredSeq, readSeq}` to the members' other connections. Never per-message-per-recipient rows. The seq is clamped to what the member can see (`left_seq`, else `last_seq`); `read` implies `delivered`; a receipt that moves nothing is dropped silently, with no fan-out.

## Media (D39)
1. Client asks `chat-api` for an upload slot (`POST /uploads {mime, size}`); `chat-api` validates type/size, inserts `chat.uploads` (`PENDING`) and returns `uploadId` plus a presigned PUT URL.
2. Browser uploads the bytes straight to object storage.
3. Client calls `POST /uploads/{id}/complete`; `chat-api` checks the object exists with the declared size and marks it `READY`.
4. Client sends `msg.send` with `uploadIds`. Downloads: `chat-api` returns a short-lived presigned GET URL after checking that the caller is a member of the conversation holding the attachment.

## Edits, deletes, reactions (D18, D26)
- `msg.edit` / `msg.delete` travel the same path as `msg.send` (same topic and key, so they stay ordered after the send).
- The worker bumps only `last_event_seq` (never `last_seq`), sets `messages.mod_seq` to it, and fans out `msg.updated` / `msg.deleted`. Edits use `UPDATE … WHERE version = :v`; deletes keep the row as a tombstone (`deleted_at`) so `seq` stays gapless.
- Reaction changes (via `chat-api`) also bump `last_event_seq` and the message's `mod_seq`.

## Sync (D18, D19, D30)
- **Conversation level:** `GET /sync?since=<ts>` returns memberships and conversations changed since `since` (`conversation_members.updated_at`, `conversations.updated_at`). Membership changes create system messages that take a `seq`.
- **Message level (D45):** `GET /conversations/{id}/changes?sinceEventSeq=` on `chat-api` returns messages `WHERE mod_seq > :sinceEventSeq`, clamped to the member's visible range `joined_seq < seq <= left_seq` (D32), in `mod_seq` order, plus `nextSinceEventSeq` to store. Gap detection uses `seq`.
- `/sync` and the newest history page read from the primary; older history pages may use a replica.

## Kafka topics (declared in code, D40)
- `chat.messages.inbound` (key = conversationId, 48 partitions to start): send, edit, delete — owned by `chat-service`
- `chat.receipts.inbound` (key = conversationId, 48 partitions) — owned by `chat-service`
- `auth.session.revoked` (from the auth outbox; each gateway pod uses its own consumer group, D27) — owned by `auth-service`
- `chat.messages.inbound.dlq`, `chat.receipts.inbound.dlq`, with reason headers

## Failure rules
Poison records go to a DLQ; retries use backoff; never block a partition on one bad record; Valkey outage means "treat as offline" (clients recover via sync), never message loss.

Implemented by `KafkaErrorHandlingAutoConfiguration` (`libs/common-kafka`): malformed records (bad JSON, missing or invalid headers) go straight to `<topic>.dlq`; other failures (e.g. database down) are retried 3 times, 1 s apart, then sent to the DLQ. The Spring `DeadLetterPublishingRecoverer` adds the reason headers (`kafka_dlt-exception-*`, original topic/partition/offset). Fan-out errors are logged and never fail the record.
