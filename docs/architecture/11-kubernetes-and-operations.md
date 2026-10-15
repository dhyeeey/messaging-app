# 11 — Kubernetes (Helm), scalability and operations

- **Helm layout (D51):** `deploy/helm/charts/spring-service` is one reusable chart for every Spring workload; `deploy/helm/charts/frontend` serves the Next.js client. Each workload is a values file in `deploy/helm/services/` (`auth-service`, `chat-api`, `chat-worker`, `ws-gateway`, `frontend`); `chat-api` and `chat-worker` are two releases of the same `chat-service` image with different `SPRING_PROFILES_ACTIVE`. `deploy/helm/platform/` is the umbrella chart with per-environment values. Operator CRs (CloudNativePG, Strimzi, Valkey) live in `deploy/k8s/`.
- **Ingress (D50):** one host; `/auth`, `/users` → auth-service; `/conversations`, `/sync` → chat-api; `/ws` → ws-gateway; everything else → frontend. Same-origin routing means no CORS and a first-party refresh cookie.
- Every workload: HPA/KEDA, PodDisruptionBudget, topology spread, requests/limits, startup/readiness/liveness probes, `server.shutdown=graceful`, NetworkPolicies, non-root.
- **ws-gateway:** scale on an active-connection metric; tune servlet container connection limits and file descriptors; on SIGTERM deregister presence, send `reconnect {afterMs: random}`, drain; ingress WebSocket timeouts ≥ 1 h; no sticky sessions required.
- **chat-worker:** KEDA on Kafka consumer lag; ≥ 48 partitions on `chat.messages.inbound` to start.
- **Postgres:** CloudNativePG; read replica for history. Cap `replicas × HikariCP pool` below Postgres `max_connections` (add PgBouncer if needed). Liquibase runs as a Helm pre-upgrade **Job** (the service image with profile `migrate`, D34), never at app startup.
- **Kafka:** Strimzi, `acks=all`, idempotent producers, RF 3 (`KAFKA_TOPIC_REPLICAS=3`), DLQ topics. Topics are declared by the owning service and created at startup (D40); if Strimzi `KafkaTopic` resources manage them instead, set `spring.kafka.admin.auto-create=false`.
- **Valkey:** operator-managed; an outage must degrade to "offline ⇒ sync on reconnect", never message loss.
- **Secrets:** External Secrets; images via Buildpacks or Jib (distroless, non-root).
- **Observability:** RED metrics, live-connection gauge, Kafka lag, p99 send→ack and send→deliver, trace context through Kafka headers.
- **Security:** validation, per-user/IP rate limits (deferred for the POC, D46), CORS allow-list, CSP, upload checks, auth audit log.
- Scale targets are undecided until the POC works: design for horizontal scaling, do not optimize prematurely.
