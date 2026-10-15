# 12 — Open items (not blocking the POC)

0. **Automated testing** — deferred. Later add JUnit 5 + Testcontainers, BlockHound, Vitest/Playwright and WebSocket load tests.
1. **E2EE design** — after the POC. Until then keep `messages.body` opaque.
2. **Scale targets** (users, concurrent connections, messages/sec, max group/channel size) — after the POC. Large channels will need fan-out-on-read.
3. **SMS vendor** for verification codes — choose before production; until then phone sign-up is off (D55, `AUTH_SMS_DELIVERY=disabled`). Email already goes over SMTP (Mailpit locally); for production pick a transactional relay (e.g. Brevo, Resend, Amazon SES) and set up SPF/DKIM for the sending domain. Sending SMS to Indian numbers requires DLT registration (sender ID + approved message templates) with an Indian provider; plan time for it.
4. **Long-term shape of `chat-service`** — revisit if the domain or team grows.
5. **Native mobile apps** (Android/iOS, FCM/APNs push) — after the web POC succeeds (D37).
6. **Push notifications** (Web Push first) — removed for the POC (D38); re-add as a separate service fed by an outbox event from `chat-service`.
7. **Local object storage for media** — MinIO no longer publishes community Docker images; choose an S3-compatible store for `deploy/docker-compose` before building uploads (D39).
8. **Rate limiting** — removed for the POC (D46). Before any public deployment add per-IP / per-identifier limits on login, code sending and checking, refresh, and per-connection / per-user limits on WebSocket frames.
