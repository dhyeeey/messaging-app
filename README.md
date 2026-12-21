# Messaging ? decoupled backend

This long-lived branch (`architecture/decoupled`) develops the four-service architecture in parallel with the unified backend on `main`. Each service has its own Spring Boot entry point, Maven artifact, Dockerfile and deployment. No runtime profile selects the API or worker.

| Application | Local port | Responsibilities |
| --- | --- | --- |
| [auth-service](services/auth-service) | 8081 | Registration, sessions, JWT issuance, user directory, WebSocket tickets and revocation outbox |
| [chat-api](services/chat-api) | 8082 | Conversations, membership, message history and synchronization |
| [chat-worker](services/chat-worker) | 8092 | Kafka message and receipt consumers, persistence and live delivery. HTTP serves management endpoints only. |
| [ws-gateway](services/ws-gateway) | 8083 | Persistent connections, presence, command forwarding and WebSocket delivery |
| [Next.js](frontend) | 3000 | Browser UI and HTTP rewrites |

The chat API validates tokens using the auth service's public keys and checks participants through `POST /users/batch`. Only auth holds signing keys. The API and worker share [chat-store](libs/chat-store) for JPA entities, repositories, jOOQ and message views. The library has no controllers or Kafka listeners.

The gateway publishes commands keyed by conversation ID. The worker commits messages to PostgreSQL before sending live frames through Valkey. Clients recover missed changes through the API's `/sync` and `/conversations/{id}/changes` endpoints.

## Local development

Use JDK 25, Maven 3.9+, Docker Desktop, Node 24+ and pnpm. From PowerShell at the repository root, run the following commands as needed.

```powershell
.\scripts\start-all.ps1 -Hidden
.\scripts\status.ps1
.\scripts\stop-all.ps1
```

Open [the client](http://localhost:3000) and [Mailpit](http://localhost:8025). Avoid running `seed.ps1` unless you want to replace existing users and chats.

Run `.\scripts\start-all.ps1 -NoFrontend -Hidden` for the backend alone. IntelliJ's **services** configuration starts all four applications. To select an individual process, run its named IntelliJ configuration or use PowerShell after starting infrastructure, building and migrating.

```powershell
.\scripts\infra.ps1 up
.\scripts\build.ps1
.\scripts\migrate.ps1
.\scripts\start-backend.ps1 -Only chat-worker -Hidden
```

Set `AUTH_URL` and `CHAT_API_URL` for Next.js rewrites. The browser uses `NEXT_PUBLIC_WS_URL` or the local gateway. For custom service addresses, set `AUTH_BASE_URL` and `AUTH_JWKS_URI` on the chat API. Stop the other branch's processes before switching branches because ports, Kafka groups and data stores overlap.

## Backend tests

Run these Maven commands from the repository root.

| Command | Coverage | Requires Docker |
| --- | --- | --- |
| `mvn test` | JUnit tests for registration proof expiry and reuse, and message visibility when members leave and rejoin | No |
| `mvn -Pintegration verify` | Unit tests plus the HTTP and WebSocket suite in [integration-tests](integration-tests) | Yes |

The integration profile packages all four services. Testcontainers starts two auth replicas, two chat API replicas, a worker and two gateways on a private network with PostgreSQL, Kafka, Valkey and Mailpit. Auth and chat API initialize their respective schemas in order. The other replicas validate the mappings. The suite uses temporary signing keys and random host ports. It leaves local Compose data untouched.

The tests exercise registration, login, refresh, direct and group chats, sync, membership enforcement, delivery across gateways, retries, receipts, deletion, ordering and session revocation. Find the integration reports in `integration-tests/target/failsafe-reports/`.

## Database

Run `.\scripts\migrate.ps1` after building. It runs the auth and chat API jars sequentially in one-shot `migrate` mode, then exits. They own the `identity` and `chat` schemas respectively. Both keep Liquibase metadata in `public.databasechangelog` and `public.databasechangeloglock`. Existing SQL changeset paths are preserved. Run migrations before starting the chat worker. Regenerate chat jOOQ sources from the `libs/chat-store` module.

## Multiple replicas

- Each gateway needs a distinct `GATEWAY_ID`. Each uses its own revocation group. No sticky sessions are required.
- Auth replicas must share `OTP_HMAC_SECRET` and the same ES256 signing key pair. The local scripts read `.secrets/jwt-private.pem` (PKCS#8) and `.secrets/jwt-public.pem` (X.509). Without these, a local auth instance generates a per-process key that cannot support cross-replica token validation.
- Keep the Kafka group `chat-worker` for both inbound topics. `MESSAGE_CONCURRENCY` and `RECEIPT_CONCURRENCY` each default to 2 per replica. Each topic has 48 partitions. Budget `DB_POOL_SIZE` (default 10) across auth, chat API and worker replicas and allow for rolling upgrades.

## Deployment

See [cluster prerequisites](deploy/k8s/README.md). Build all four service Dockerfiles from the repository root. Run `helm dependency build deploy/helm/platform` and `helm template messaging deploy/helm/platform` to preview the chart. Helm runs the auth and chat API migration jobs before installation or upgrade.

KEDA scales the chat worker from 2 to 12 pods on CPU and Kafka lag. Auth and chat API scale independently on CPU. Their HTTP rate trigger is opt-in and requires Prometheus scraping and a calibrated threshold. Gateway autoscaling uses CPU by default. For connection-based scaling, configure Prometheus, enable gateway KEDA and disable its CPU HPA. Tune these starting values with representative traffic.
