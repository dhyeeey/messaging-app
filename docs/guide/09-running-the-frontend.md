# 09 — Running the web client

The Next.js client in `frontend/` talks to the backend through its own origin (D50): Next proxies `/auth/*` and `/users/*` to auth-service and `/conversations/*` and `/sync` to chat-api. Only the WebSocket goes directly to ws-gateway.

## Prerequisites
- Node.js 24 LTS and pnpm 12 (see [01 — Prerequisites](01-prerequisites.md)). `corepack enable` once makes `pnpm` use the version pinned in `package.json`.
- The whole backend running as in [02 — Local setup](02-local-setup.md): infrastructure, auth-service, chat-service `api` **and** `worker`, and ws-gateway.
- auth-service started with `AUTH_COOKIE_SECURE=false`. The refresh cookie is `Secure` by default, and browsers drop `Secure` cookies on `http://localhost:3000`, so without this the session is lost on every reload.

## Configuration
Copy `frontend/.env.example` to `frontend/.env.local` only if your ports differ from the defaults:

| Variable | Default | Used by |
|---|---|---|
| `AUTH_URL` | `http://localhost:8081` | Next server (rewrites for `/auth`, `/users`) |
| `CHAT_API_URL` | `http://localhost:8082` | Next server (rewrites for `/conversations`, `/sync`) |
| `NEXT_PUBLIC_WS_URL` | `ws://localhost:8083/ws` | Browser (WebSocket) |

ws-gateway only accepts WebSocket connections from origins in `GATEWAY_ALLOWED_ORIGINS` (default `http://localhost:3000`). If you open the client on another host or port, add it there.

## Run
```powershell
cd frontend
pnpm install
pnpm dev
```
Open <http://localhost:3000>.

Other scripts: `pnpm typecheck` (TypeScript only), `pnpm build` then `pnpm start` (production build).

pnpm only runs dependency install scripts listed in `frontend/pnpm-workspace.yaml` (`allowBuilds`). If an install stops with `ERR_PNPM_IGNORED_BUILDS` after adding a package, run `pnpm approve-builds` and allow or deny it there.

## Two-browser test
Use a normal window for user A and a private window for user B (separate cookies and `localStorage`).

1. **Register** both users with username + email (the Phone tab shows "Coming soon", D55). Open the Mailpit inbox at http://localhost:8025 and copy the 6-digit code from the "Messaging verification code" email (any address works, e.g. `alice@example.com`; nothing leaves your machine). If auth-service runs with `AUTH_EMAIL_DELIVERY=log`, the code is in its log as `[DEV EMAIL]` instead. After verifying you land on `/chats`; the sidebar header shows **Online** once the socket is connected.
2. **Start a chat (D56):** in A, press **Ctrl+K** (or the search icon at the top of the left rail) and type part of B's name or username, for example a last name. Click B, or use the arrow keys and Enter: the direct chat opens, created on first use. Doing it again opens the same chat. The chat-list search box also shows a **People** section, and *New chat* / *New group* pick people the same way.
3. **Send:** A types a message and presses Enter. It shows ◷ (sending), then ✓ once the worker acknowledges it. B sees it appear live and the sidebar unread badge goes up when B has another conversation open.
4. **Read ticks:** open the conversation in B. A's message turns to blue ✓✓ (read). If B's tab is hidden, A sees grey ✓✓ (delivered) instead.
5. **Groups:** *New group* → title and usernames (comma separated). Both users see the "created the group" note.
6. **Reload:** reload A's page. The session is restored from the refresh cookie and history loads again.
7. **Offline catch-up:** in A's DevTools, Network → *Offline*. Send a few messages from B. Switch A back to *No throttling*: the header goes *Connecting…* → *Online* and B's messages appear after the client runs `/sync` and `/changes`.
8. **Resync:** with both users online, restart Valkey:
   ```powershell
   docker compose -f deploy/docker-compose/compose.yml --env-file deploy/docker-compose/.env.dev restart valkey
   ```
   The gateway re-subscribes and sends `resync`; the client re-runs sync (Network tab: `/sync`, then `/changes` for open conversations).
9. **Revocation:** in A open Settings → *Log out of all devices*, or revoke A's session from another login. The socket is closed with 4401 and A returns to the login screen.
10. **Replies and theme:** hover a message → the chevron → *Reply*; the sent message shows the quote, and clicking the quote scrolls to the original. Switch the theme from the moon/sun icon in the left rail (or Settings → Theme): every open tab of the same browser follows.
11. **Failed send:** stop the worker, send a message: it stays ◷. Start the worker again: the message is delivered (Kafka kept it). Stop Kafka instead: the gateway answers `UNAVAILABLE` and the message shows *Retry*.
12. **Sliding window (D54):** in a chat with a few hundred messages (paste-and-send quickly, or loop `msg.send` from Postman), scroll up steadily. The scrollbar thumb keeps roughly the same size, and DevTools Elements shows at most ~150 message `<li data-seq>` rows. Network shows `messages?before=` going up and `messages?after=` going back down, with no jump on screen. While scrolled far up, send from B: A's chat list updates but the open chat does not move; the ⌄ button reloads the newest page. Reply to an old message, scroll far away, and click the quote: the chat jumps there and highlights it. Open a chat that has unread messages: it starts at the "N unread messages" divider.

## Troubleshooting
- **Back on the login page after every reload:** auth-service is running without `AUTH_COOKIE_SECURE=false`.
- **Header stays "Connecting…":** ws-gateway is not running, `NEXT_PUBLIC_WS_URL` is wrong, or the origin is not in `GATEWAY_ALLOWED_ORIGINS` (the browser console shows the failed upgrade).
- **Messages stay ◷ forever:** the chat-service `worker` profile is not running, or the gateway cannot reach Kafka.
- **Names show "…":** auth-service `/users/batch` failed; check the auth-service log.
- **No code in Mailpit:** check that the `mailpit` container is up (`.\scripts\status.ps1`) and look for `Failed to deliver email message` in the auth-service log.
- **`next build` fails in type checking:** see `docs/adr/0001-frontend-toolchain.md`.
