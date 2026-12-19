# Messaging

Two Spring Boot applications run the backend. The web client is in [frontend](frontend).

| Application | Local port | Responsibilities |
| --- | --- | --- |
| processing-service | 8081 | Authentication, user directory, chat REST API, message and receipt consumers, outbox and scheduled jobs |
| ws-gateway | 8083 | WebSocket tickets, connections, presence, forwarding commands to Kafka and delivering live frames |
| Next.js | 3000 | Browser UI and HTTP rewrites to the processor |

Every processor serves HTTP and consumes Kafka. The gateway publishes sends and deletes keyed by conversation ID. The processor commits the message to PostgreSQL before sending live frames through Valkey. Clients recover missed changes via `/sync` and `/conversations/{id}/changes`.

## Local development

Use JDK 25, Maven 3.9+, Docker Desktop, Node 24+ and pnpm. From PowerShell at the repository root, run the following commands as needed.

```powershell
.\scripts\start-all.ps1 -Hidden
.\scripts\status.ps1
.\scripts\stop-all.ps1
```

Open [the client](http://localhost:3000) and [Mailpit](http://localhost:8025). Avoid running `seed.ps1` unless you want to replace existing users and chats.

For backend-only development, run `start-all.ps1 -NoFrontend -Hidden`. IntelliJ's **services** compound configuration runs both applications after infrastructure, build and migration. Set `PROCESSING_URL` to override the Next.js server's HTTP destination at build or dev startup. The browser uses `NEXT_PUBLIC_WS_URL` or the local gateway by default.

## Backend tests

Run these Maven commands from the repository root.

| Command | Coverage | Requires Docker |
| --- | --- | --- |
| `mvn test` | JUnit tests for registration proof expiry and reuse, and message visibility when members leave and rejoin | No |
| `mvn -Pintegration verify` | Unit tests plus the HTTP and WebSocket suite in [integration-tests](integration-tests) | Yes |

The integration profile packages both services. Testcontainers starts two processors and two gateways on a private network with PostgreSQL, Kafka, Valkey and Mailpit. The first processor applies Liquibase to an empty database. The second validates the schema. The suite uses temporary signing keys and random host ports. It leaves local Compose data untouched.

The tests exercise registration, login, refresh, direct and group chats, sync, membership enforcement, delivery across gateways, retries, receipts, deletion, ordering and session revocation. Find the integration reports in `integration-tests/target/failsafe-reports/`.

## Database

The `migrate` profile is a one-shot invocation of the processing image. Run `.\scripts\migrate.ps1` after building to apply both schemas. Normal startup validates the mappings. Liquibase owns `public.databasechangelog` and `public.databasechangeloglock`. Business tables remain in `identity` and `chat`.

## Multiple replicas

- Each gateway needs a distinct `GATEWAY_ID`. Each uses its own revocation group. No sticky sessions are required.
- All processors must share the database, Valkey, Kafka, `OTP_HMAC_SECRET` and the same ES256 signing key pair. The local scripts read `.secrets/jwt-private.pem` (PKCS#8) and `.secrets/jwt-public.pem` (X.509). Without these, a local processor generates a per-process key that cannot support cross-replica token validation.
- Keep the Kafka group `chat-worker` for both inbound topics. `MESSAGE_CONCURRENCY` and `RECEIPT_CONCURRENCY` each default to 2 per replica. Each topic has 48 partitions. Budget `DB_POOL_SIZE` (default 10) across all processors and allow for rolling upgrades.

## Deployment

See [cluster prerequisites](deploy/k8s/README.md). Build both service Dockerfiles from the repository root. Run `helm dependency build deploy/helm/platform` and `helm template messaging deploy/helm/platform` to preview the chart. The pre-install and pre-upgrade Job applies both schemas.

KEDA scales the processor from 2 to 12 pods on CPU and Kafka lag. The HTTP rate trigger is opt-in and requires Prometheus scraping and a calibrated threshold. Gateway autoscaling uses CPU by default. For connection-based scaling, configure Prometheus, enable gateway KEDA and disable its CPU HPA. Tune these starting values with representative traffic.
