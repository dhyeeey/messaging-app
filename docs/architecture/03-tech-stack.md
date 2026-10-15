# 03 — Tech stack (verify latest stable at build time)

| Area | Choice |
|---|---|
| JVM | **JDK 25 LTS (HotSpot, 25.0.4)** for dev and images; compiled with `--release 25`. GraalVM native-image optional much later for `ws-gateway` only |
| Backend | Spring Boot **4.1.x** (Framework 7, Security 7, Jackson 3), Maven multi-module with a parent BOM, **Spring MVC (servlet) with virtual threads in every service** |
| DB access | **Spring Data JPA + Hibernate 7**, PostgreSQL JDBC driver, HikariCP; native SQL / `JdbcClient` for hot paths; `ddl-auto=validate` |
| Database | PostgreSQL 18; **Liquibase** formatted-SQL changelogs inside each service, applied by running the service with profile `migrate` (D34) |
| Local infra | Docker Compose: Postgres, Kafka (KRaft, single node), Kafka UI (Kafbat), Valkey, Mailpit (SMTP catcher for auth emails, D55). Topics are created by the services at startup (D40) |
| Messaging | Kafka via **Spring for Apache Kafka** (`@KafkaListener`, `KafkaTemplate`, `DefaultErrorHandler`, `DeadLetterPublishingRecoverer`) — see D16 |
| Presence / pub-sub | **Valkey** via Spring Data Redis (Lettuce) |
| Object storage | S3-compatible, used by `chat-service` for media (D39); any S3 in prod. Local store not chosen yet (MinIO stopped publishing community images, see `12-open-items.md`) |
| Frontend | Next.js 16.x (App Router) + React + **TypeScript 7**, **Node.js 24 LTS** for dev and production, **pnpm 12** package manager (D53), Tailwind + shadcn/ui, TanStack Query, Zustand, Dexie, TanStack Virtual |
| Observability | OpenTelemetry + Micrometer → Prometheus / Grafana / Tempo / Loki |
| Testing | **Deferred for the POC.** Later: JUnit 5 + Testcontainers, BlockHound, Vitest/Playwright, k6/Gatling |
| Deploy | **Helm**, CloudNativePG, Strimzi, KEDA, ingress-nginx or Gateway API |

## Notes
- UUIDv7 ids come from the `IdGenerator` bean in `common-core` (`UuidV7Generator`, RFC 9562, no extra library; D43). Postgres 18's native `uuidv7()` is available for SQL-only inserts.
- Not managed by Spring Boot, pinned in `platform-bom`: `libphonenumber` 9.0.41 (phone normalization), `bcprov-jdk18on` 1.86 (required by Spring Security's Argon2 encoder).
- JSON columns use Hibernate 7's `Jackson3JsonFormatMapper`, set explicitly because Hibernate prefers Jackson 2 when both are on the classpath.
- Shared infrastructure code lives in `/libs` modules (D17); Valkey Pub/Sub delivery uses sharded channels (D28).
- Hibernate never creates or alters tables; it only validates the Liquibase-built schema.
- If PgBouncer is added in front of Postgres, check pgjdbc prepared-statement settings for transaction pooling first.
