# Guides

Practical, task-oriented instructions for working on the messaging platform locally. For *why* things are designed the way they are, see [`../architecture`](../architecture). For API testing, see [`../postman-collection`](../postman-collection).

| Guide | Use it when you want to |
|---|---|
| [01 — Prerequisites](01-prerequisites.md) | Install the JDK, Maven, Docker and tools |
| [02 — Local setup](02-local-setup.md) | Start infrastructure, build, migrate and run every service |
| [03 — Configuration](03-configuration.md) | Look up environment variables and ports |
| [04 — JWT signing keys](04-jwt-signing-keys.md) | Create a stable ES256 key so logins survive restarts |
| [05 — Database migrations](05-database-migrations.md) | Add a table/column, apply migrations, reset the database |
| [06 — Testing with Postman](06-testing-with-postman.md) | Walk through sign-up, login, refresh, logout and the rest of the API |
| [07 — Inspecting local infrastructure](07-inspecting-local-infrastructure.md) | Look inside Postgres, Valkey and Kafka |
| [08 — Troubleshooting](08-troubleshooting.md) | Fix common build and startup errors |
| [09 — Running the web client](09-running-the-frontend.md) | Start the Next.js client and test chats in two browsers |

Current state (Phase 6): `auth-service`, `chat-service` (`api` and `worker`) and `ws-gateway` are built, so messages can be sent and received live over WebSocket. The web client in `frontend/` covers sign-up, login, direct and group chats, read receipts and sessions. Kubernetes/Helm is next.
