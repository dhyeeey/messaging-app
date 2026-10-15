# 01 — Overview and goals

Build a production-grade, horizontally scalable real-time messaging platform (WhatsApp/Telegram-class: 1:1 chats, groups, channels, media, receipts, multi-device) as a **monorepo of independently deployable Spring Boot services** plus a web client, deployed on **Kubernetes with Helm**.

Priorities, in order:
1. Correctness of message delivery and ordering
2. Horizontal scalability of every layer
3. Operability
4. Developer experience

## Working style for the agent
- **Never run builds, tests, containers, or long-running commands.** The owner does all of that; finish each task by printing the exact commands to run.
- Check current stable versions and official docs before choosing dependencies. Do not rely on memorized APIs.
- Plan first (short bullets), implement in small steps, touch only the current task's modules.
- Write code that should compile on first run: verify imports, generics and Spring Boot 4 package names.
- If a requirement conflicts with correctness or scalability, stop and ask.
- These docs are guidance, not law. Propose simpler or better alternatives when you see them; record agreed changes in `02-decision-log.md`.

## Scope for the first milestone (POC)
A web client where users can sign up, log in and chat in real time (1:1 and small groups) with correct ordering, receipts and sync after reconnect, checked by hand. Automated testing, E2EE, push notifications, native apps and scale targets come later (see `12-open-items.md`).
