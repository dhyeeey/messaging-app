# 10 — Frontend (web client)

- Lives in `frontend/` (D50). Next.js 16 App Router; the chat UI itself is client-side. TypeScript 7.
- **Node.js 24 LTS** everywhere (dev server, build, production `next start`); **pnpm 12** installs packages (D53). Dependency install scripts run only when allowed in `frontend/pnpm-workspace.yaml`.
- **Same-origin API access (D50):** the browser only calls its own origin. Next rewrites (dev) or the ingress (Kubernetes) send `/auth/*`, `/users/*` to auth-service and `/conversations/*`, `/sync` to chat-api. The WebSocket connects directly to ws-gateway (`NEXT_PUBLIC_WS_URL`) with a one-time ticket in the URL.
- Reconnect with exponential backoff + full jitter; resume via REST `GET /sync` and `GET /conversations/{id}/changes` (D45), also when the gateway sends `resync`.
- Optimistic send keyed by `clientMsgId`; pending sends are re-sent with the same `clientMsgId` after a reconnect (the worker dedups).
- **Message list = bidirectional sliding window (D54), not virtualization.** Each conversation holds one contiguous run of at most 150 messages (`MessageWindow` in `src/lib/store/chat.ts`, logic in `src/lib/chat/message-window.ts`). When the viewport comes within one screen of an edge, the next 50-message page loads in that direction (`before=` / `after=`) and messages on the opposite side are dropped. Before paint, the first visible message is put back at the same offset, so the view never jumps. The scrollbar therefore reflects the window, not the whole history.
  - **Detached window:** after dropping from the bottom, `hasMoreAfter` is set. Live messages then only update the chat list and the cursor; the window reads them when it moves back down. Pending sends render only while the window ends at the newest message.
  - **Jumps replace the window instead of loading everything in between:** the down-arrow button and sending a message load the newest page; clicking a quote loads ~25 messages before and 50 from the target and highlights it; opening a chat with unread messages starts at the first unread one under an "N unread messages" divider.
  - **Quotes outside the window:** messages dropped from a window are remembered (up to 500) for reply quotes; unknown ones are fetched once via `GET /conversations/{id}/messages/{messageId}`.
  - **No lost updates while a page loads:** if the event cursor moved during a history request, it is rewound to its value at request time and `/changes` replays from there.
- Gap detection by `seq` while the window is attached to the newest message.
- Single-flight token refresh; access token in memory only. The refresh cookie is `HttpOnly`, so a page reload restores the session through `POST /auth/refresh`.
- Auth screens (D41): sign-up with username + email + password, or phone + password (email optional); a code-entry step for verification; one login form (username / email / phone + password); forgot password; add email/phone from settings. Until an SMS vendor exists (D55) the Phone tab is disabled with a "Coming soon" badge, identifier fields say "Username or email", and in development the code step links to the Mailpit inbox.
- People search (D56): a search button in the left rail (Ctrl+K) opens a people dialog (arrow keys + Enter); the chat-list search box also lists matching people under the matching chats; New chat and New group pick people from search results. Picking a person opens the existing direct chat or creates it (`POST /conversations/direct` is get-or-create). Searches are debounced 250 ms and cached for 30 s; results also fill the user-name cache.
- Libraries: Tailwind 4, TanStack Query (REST data), Zustand (messages, pending sends, receipt cursors), zod (response validation), lucide-react (icons).
- **Look and feel:** modeled on WhatsApp Web: icon rail, chat list with search and All / Unread / Groups filters, wallpapered chat with tailed bubbles, date separators, colored sender names in groups, quoted replies (`replyToMessageId`), a built-in emoji picker, and a group/contact info panel. Colors are CSS variables in `src/app/globals.css` (`--wa-*`, exposed to Tailwind as `bg-panel`, `text-muted`, `bg-bubble-out`, ...), so light and dark themes share every class.
- **Theme:** Light / Dark / System (default, follows the OS). Stored in `localStorage` (`messaging.theme`); an inline script in `<head>` applies it before the first paint.
- **Reactive localStorage (`src/lib/storage.ts`):** every read and write goes through `readLocal` / `writeLocal` / `useLocalStorage` (`useSyncExternalStore`), so a write notifies this tab's subscribers directly and other tabs through the browser's `storage` event; all tabs stay in step. Values pass through a codec that rejects malformed data, and if storage is unavailable (disabled, quota) values fall back to memory. `Storage.prototype` is deliberately **not** patched: all writes are our own, so a global patch would add risk (third-party code, hot reload) without adding coverage.
- **Chat-list previews:** each conversation carries `lastMessagePreview` (D52); a newer message seen live (`msg.new`, `msg.ack`) replaces it until the list is refetched.
- Automated tests are deferred; the owner checks flows by hand with two browser sessions.
- Keep message bodies opaque in the client store; E2EE is deferred but must remain possible.

## Deferred from the MVP (D50)
| Intended | MVP |
|---|---|
| One WebSocket per browser via `SharedWorker` (fallback `BroadcastChannel` leader election) | One socket per tab |
| Retry queue persisted in IndexedDB (Dexie) | Pending sends kept in memory; lost on reload |
| Virtualized message list (TanStack Virtual) | Replaced by the bidirectional sliding window (D54) |
| shadcn/ui | Small handwritten Tailwind components (`src/components/ui.tsx`) |
| Add email/phone from settings | Settings shows profile, sessions, logout |

Also not built yet: typing indicators, presence/last-seen, edit/delete, media, more than the first 100 conversations in the sidebar.

**Known gap:** `GET /conversations/{id}` returns members without their read/delivered cursors, so "delivered"/"read" ticks only reflect `receipt.update` frames seen since the page loaded. Fix: add `lastReadSeq` / `lastDeliveredSeq` to the member view in chat-api.

## TypeScript 7 note
TS 7 is the native compiler and has no JS compiler API, which `next build` uses for type checking. The client sets `experimental.useTypeScriptCli: true` so Next runs the `tsc` CLI instead. See `docs/adr/0001-frontend-toolchain.md`.
