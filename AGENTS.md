# AGENTS.md — Messaging Platform

Real-time messaging platform (WhatsApp/Telegram-class) built as a monorepo of independent Spring Boot (Spring MVC + virtual threads) services plus a Next.js client, deployed on Kubernetes with Helm.

## Critical rules (always)

- **NEVER run builds, tests, containers or any long-running command.** No Maven, pnpm/npm/Bun, Docker, kubectl or Helm. The owner runs everything. At the end of each task, print the exact commands the owner should run to build and start what you changed.
- Do only the task you were given. Do not modify modules outside its scope.
- If a requirement conflicts with correctness or scalability, stop and tell the owner instead of silently deviating.
- No TODO-only stubs: implement it, or list the gap in your task summary.
- No secrets in code or logs.

## Design docs: guidance, not law
The docs below describe the intended design. They are not final and may be over-built for the current POC. Think independently: when you see a simpler, more correct or better-scaling alternative, propose it with the trade-offs before implementing. Never deviate silently; once the owner agrees, record the change as a new row in `docs/architecture/02-decision-log.md` and update the affected docs.

| Need                                             | File                                                |
| ------------------------------------------------ | --------------------------------------------------- |
| Goals, working style                             | `docs/architecture/01-overview-and-goals.md`        |
| Why we chose X over Y                            | `docs/architecture/02-decision-log.md`              |
| Versions and libraries                           | `docs/architecture/03-tech-stack.md`                |
| Repo layout, services, `chat-service` api/worker | `docs/architecture/04-repo-layout-and-services.md`  |
| Send/receive flow, ordering, receipts            | `docs/architecture/05-message-flow.md`              |
| Presence registry, delivery routing              | `docs/architecture/06-presence-and-routing.md`      |
| Tables, JPA/Hibernate conventions                | `docs/architecture/07-data-model.md`                |
| Login methods, JWT, sessions                     | `docs/architecture/08-auth-and-sessions.md`         |
| WebSocket frames                                 | `docs/architecture/09-websocket-protocol.md`        |
| Web client                                       | `docs/architecture/10-frontend.md`                  |
| Kubernetes, Helm, observability                  | `docs/architecture/11-kubernetes-and-operations.md` |
| Unresolved questions                             | `docs/architecture/12-open-items.md`                |




## Engineering conventions

- Java 25 LTS (JDK 25.0.4), Spring Boot 4.1.x, Maven. Check current versions and official docs before editing POMs; never guess APIs (Boot 4 / Spring Framework 7 / Security 7 / Hibernate 7 / Jackson 3 differ from older tutorials).
- Every service is Spring MVC (servlet) with virtual threads. Plain blocking code; no WebFlux, Reactor or R2DBC. Persistence = Spring Data JPA + Hibernate with `ddl-auto=validate` and `open-in-view=false`. Atomic counters (`seq`, read cursors) use native SQL. CPU-heavy work (Argon2) runs on a small bounded executor.
- Keep `spring.threads.virtual.enabled=true` in application config.
- Schema changes only through Liquibase formatted-SQL changelogs; Hibernate never creates or alters tables.
- IDs are UUIDv7 (strings in JSON). Timestamps are `timestamptz` / ISO-8601 UTC.
- Constructor injection; records for DTOs; never expose persistence models in API responses.
- Every Kafka consumer is idempotent; commit offsets only after the DB commit; use the outbox for events that must not be lost.
- One owning service per table. Never read or write another service's tables.
- Every public endpoint/frame has validation and an authorization check.
- **Automated testing is deferred for now.** Do not write test code unless the task explicitly asks for it. Keep code easy to test later (interfaces for presence, delivery, SMS/email providers; no static singletons).
- After each task: summarize changes, risks, follow-ups, and the commands for the owner.

