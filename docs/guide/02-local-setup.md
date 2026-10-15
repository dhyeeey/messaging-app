# 02 — Local setup

All commands are PowerShell, run from the repository root unless stated otherwise.

## Quick start with the scripts

`scripts/` automates every step below. One-time: allow local scripts with `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`.

```powershell
.\scripts\start-all.ps1                           # infra -> build -> migrate -> 4 services -> web client
.\scripts\start-all.ps1 -SkipBuild -SkipMigrate   # fast restart when nothing changed
.\scripts\status.ps1                              # what is up / healthy
.\scripts\stop-all.ps1                            # stop apps and containers (-KeepInfra keeps Docker running)
```

| Script | Does |
|---|---|
| `infra.ps1 up\|down\|reset\|status\|logs [service]` | Docker infrastructure; `up` waits until healthy, `reset` wipes data after confirmation |
| `build.ps1 [-Clean] [-Tests]` | `mvn install` (tests skipped unless `-Tests`) |
| `migrate.ps1` | Runs the `migrate` profile of auth-service and chat-service |
| `restart-backend.ps1 [-SkipBuild] [-SkipMigrate] [-Hidden]` | Backend only: stops the four services if running, builds, migrates, starts them again (Docker and the web client keep running) |
| `start-backend.ps1 [-Only <names>] [-Hidden]` | auth-service first (waits for health), then chat-api, chat-worker, ws-gateway |
| `start-frontend.ps1 [-Install] [-Hidden]` | `pnpm install` on first run, then `pnpm dev` on :3000 |

Each service runs from its built jar in its own window titled with its name; output is also written to `logs\<name>.log` (`-Hidden` runs without windows). Closing a window stops that service; `stop-all.ps1` stops all of them.

The scripts set the local environment themselves: database credentials and SMTP-to-Mailpit (`AUTH_EMAIL_DELIVERY=smtp`) from `deploy/docker-compose/.env.dev`, `AUTH_COOKIE_SECURE=false`, `GATEWAY_ID=local-gateway-1`, the JWT key pair if `.secrets\jwt-private.pem` / `jwt-public.pem` exist ([04](04-jwt-signing-keys.md)), and a stable `OTP_HMAC_SECRET` generated once into `.secrets\otp-hmac.key` (git-ignored). Variables already set in your terminal win; put personal overrides in `scripts\.env.local` (`KEY=value` lines, git-ignored).

The sections below are the same steps done by hand.

## 1. Start the infrastructure

```powershell
docker compose -f deploy/docker-compose/compose.yml --env-file deploy/docker-compose/.env.dev up -d
docker compose -f deploy/docker-compose/compose.yml --env-file deploy/docker-compose/.env.dev ps
```

| Container | Address on your machine | Purpose |
|---|---|---|
| `postgres` | `localhost:54321`, db `messaging` | Schemas `identity` (auth) and `chat` |
| `kafka` | `localhost:9092` | Message bus (KRaft, single broker) |
| `kafka-ui` | http://localhost:8090 | Browse topics and messages |
| `valkey` | `localhost:6379` | Session denylist, WS tickets, membership cache, presence |
| `mailpit` | SMTP `localhost:1025`, inbox http://localhost:8025 | Catches every email auth-service sends (sign-up and reset codes). Nothing reaches real inboxes; see [03](03-configuration.md#sending-real-email-no-purchase-needed) for Gmail/Brevo |

The schemas are created by `deploy/docker-compose/postgres-init/01-schemas.sql` **only when the data volume is empty**. If you change that script, reset the volume (see [05 — Database migrations](05-database-migrations.md#reset-everything)).

## 2. Build

```powershell
mvn clean install
```

Add `-DskipTests` once tests exist and you want a faster build.

## 3. Set the environment for the services

```powershell
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "root"
$env:AUTH_COOKIE_SECURE = "false"   # lets Postman/curl keep the refresh cookie over plain http
$env:AUTH_EMAIL_DELIVERY = "smtp"   # emails go to Mailpit (http://localhost:8025); leave unset to print them to the log
```

Everything else has local defaults; see [03 — Configuration](03-configuration.md). For logins that survive restarts, also set the JWT key paths and `OTP_HMAC_SECRET` ([04](04-jwt-signing-keys.md)).

## 4. Apply database migrations

Migrations never run on normal startup. Run each service once with the `migrate` profile; it applies Liquibase and exits.

```powershell
mvn -pl services/auth-service spring-boot:run "-Dspring-boot.run.profiles=migrate"
mvn -pl services/chat-service spring-boot:run "-Dspring-boot.run.profiles=migrate"
```

Repeat whenever a new changelog is added.

## 5. Run the services

One terminal per service, each with the variables from step 3:

```powershell
mvn -pl services/auth-service spring-boot:run
mvn -pl services/chat-service spring-boot:run "-Dspring-boot.run.profiles=api"
mvn -pl services/chat-service spring-boot:run "-Dspring-boot.run.profiles=worker"
mvn -pl services/ws-gateway spring-boot:run
```

| Service | Port | Health |
|---|---|---|
| auth-service | 8081 | http://localhost:8081/actuator/health |
| chat-service `api` | 8082 | http://localhost:8082/actuator/health |
| chat-service `worker` | 8092 | http://localhost:8092/actuator/health |
| ws-gateway | 8083 | http://localhost:8083/actuator/health |

For auth-only work you only need `auth-service`. chat-api needs auth-service running (token keys and user lookups).

## 6. Smoke test

Import the Postman collection ([06 — Testing with Postman](06-testing-with-postman.md)) and run the *Health* folder, then the sign-up flow.

## Stop

```powershell
docker compose -f deploy/docker-compose/compose.yml --env-file deploy/docker-compose/.env.dev down      # keep data
docker compose -f deploy/docker-compose/compose.yml --env-file deploy/docker-compose/.env.dev down -v   # wipe data
```
