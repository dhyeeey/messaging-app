package com.messaging.it;

import java.net.URI;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.utility.MountableFile;

/** All services share a private network. Only test clients use the random host ports. */
final class BackendStack implements AutoCloseable {
    private final Network network = Network.newNetwork();
    private final List<GenericContainer<?>> containers = new ArrayList<>();
    private final String password = UUID.randomUUID().toString();
    private final String otpKey = UUID.randomUUID().toString();

    URI auth;
    URI peerAuth;
    URI api;
    URI peerApi;
    URI gateway;
    URI peerGateway;
    URI inbox;

    void start() throws Exception {
        var postgres = container("postgres", "postgres:18")
                .withEnv("POSTGRES_PASSWORD", password)
                .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\n", 2));
        var cache = container("valkey", "valkey/valkey:9.1.2")
                .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*\\n", 1));
        var mail = container("mailpit", "axllent/mailpit:v1.31.5")
                .withExposedPorts(8025).waitingFor(Wait.forHttp("/api/v1/messages"));
        var kafka = container("kafka", "apache/kafka:4.4.0")
                .withEnv(Map.ofEntries(
                        Map.entry("KAFKA_NODE_ID", "1"),
                        Map.entry("KAFKA_PROCESS_ROLES", "broker,controller"),
                        Map.entry("KAFKA_CONTROLLER_QUORUM_VOTERS", "1@kafka:9093"),
                        Map.entry("KAFKA_LISTENERS", "PLAINTEXT://:9092,CONTROLLER://:9093"),
                        Map.entry("KAFKA_ADVERTISED_LISTENERS", "PLAINTEXT://kafka:9092"),
                        Map.entry("KAFKA_LISTENER_SECURITY_PROTOCOL_MAP", "PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT"),
                        Map.entry("KAFKA_CONTROLLER_LISTENER_NAMES", "CONTROLLER"),
                        Map.entry("KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR", "1"),
                        Map.entry("KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR", "1"),
                        Map.entry("KAFKA_TRANSACTION_STATE_LOG_MIN_ISR", "1"),
                        Map.entry("KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS", "0"),
                        Map.entry("KAFKA_AUTO_CREATE_TOPICS_ENABLE", "false")))
                .waitingFor(Wait.forLogMessage(".*Kafka Server started.*\\n", 1));
        Startables.deepStart(postgres, cache, mail, kafka).join();
        inbox = endpoint(mail, "http", 8025);

        var generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        var keys = generator.generateKeyPair();
        var privateKey = pem("PRIVATE KEY", keys.getPrivate().getEncoded());
        var publicKey = pem("PUBLIC KEY", keys.getPublic().getEncoded());
        // Apply each schema once, in order, before starting the consumers.
        var authA = authService("auth-a", privateKey, publicKey).withEnv("SPRING_LIQUIBASE_ENABLED", "true");
        authA.start();
        var apiA = chatApi("api-a").withEnv("SPRING_LIQUIBASE_ENABLED", "true");
        apiA.start();
        var authB = authService("auth-b", privateKey, publicKey);
        var apiB = chatApi("api-b");
        var worker = databaseApp("worker", "chat-worker", 8092).withEnv("KAFKA_INBOUND_PARTITIONS", "4");
        var left = application("gateway-a", "ws-gateway", 8083).withEnv("GATEWAY_ID", "gateway-a");
        var right = application("gateway-b", "ws-gateway", 8083).withEnv("GATEWAY_ID", "gateway-b");
        Startables.deepStart(authB, apiB, worker, left, right).join();
        auth = endpoint(authA, "http", 8081);
        peerAuth = endpoint(authB, "http", 8081);
        api = endpoint(apiA, "http", 8082);
        peerApi = endpoint(apiB, "http", 8082);
        gateway = endpoint(left, "ws", 8083);
        peerGateway = endpoint(right, "ws", 8083);
    }

    private GenericContainer<?> databaseApp(String alias, String module, int port) {
        return application(alias, module, port)
                .withEnv("DB_URL", "jdbc:postgresql://postgres:5432/postgres")
                .withEnv("DB_USERNAME", "postgres").withEnv("DB_PASSWORD", password);
    }

    private GenericContainer<?> chatApi(String alias) {
        return databaseApp(alias, "chat-api", 8082)
                .withEnv("AUTH_BASE_URL", "http://auth-a:8081")
                .withEnv("AUTH_JWKS_URI", "http://auth-a:8081/.well-known/jwks.json");
    }

    private GenericContainer<?> authService(String alias, Transferable privateKey, Transferable publicKey) {
        return databaseApp(alias, "auth-service", 8081)
                .withEnv("AUTH_COOKIE_SECURE", "false")
                .withEnv("MAIL_PORT", "1025").withEnv("MAIL_FROM", "test@example.test")
                .withEnv("MAIL_SMTP_AUTH", "false").withEnv("MAIL_STARTTLS", "false")
                .withEnv("PASSWORD_HASHING_THREADS", "2").withEnv("DEFAULT_PHONE_REGION", "IN")
                .withEnv("AUTH_SMS_DELIVERY", "mailpit")
                .withEnv("AUTH_EMAIL_DELIVERY", "smtp").withEnv("MAIL_HOST", "mailpit")
                .withEnv("OTP_HMAC_SECRET", otpKey)
                .withEnv("JWT_PRIVATE_KEY_PATH", "/private.pem").withEnv("JWT_PUBLIC_KEY_PATH", "/public.pem")
                .withCopyToContainer(privateKey, "/private.pem").withCopyToContainer(publicKey, "/public.pem")
                .withEnv("KAFKA_REVOCATION_PARTITIONS", "1");
    }

    private GenericContainer<?> application(String alias, String module, int port) {
        Path jar = Path.of(System.getProperty("servicesDir"), module, "target",
                module + "-" + System.getProperty("serviceVersion") + ".jar");
        return container(alias, "eclipse-temurin:25-jre-noble")
                .withCopyFileToContainer(MountableFile.forHostPath(jar), "/app.jar")
                .withCommand("java", "-XX:ActiveProcessorCount=2", "-Xmx320m", "-jar", "/app.jar")
                .withEnv("KAFKA_BOOTSTRAP", "kafka:9092").withEnv("VALKEY_HOST", "valkey")
                .withEnv("PORT", Integer.toString(port))
                .withEnv("DB_POOL_SIZE", "4").withEnv("VALKEY_PORT", "6379")
                .withEnv("GATEWAY_ALLOWED_ORIGINS", "http://localhost:3000")
                .withEnv("AUTH_ISSUER", "integration").withEnv("CHAT_MAX_GROUP_SIZE", "256")
                .withEnv("KAFKA_DLQ_PARTITIONS", "1").withEnv("KAFKA_TOPIC_REPLICAS", "1")
                .withEnv("MESSAGE_CONCURRENCY", "2").withEnv("RECEIPT_CONCURRENCY", "2")
                .withExposedPorts(port)
                .waitingFor(Wait.forHttp("/actuator/health").withStartupTimeout(Duration.ofMinutes(2)));
    }

    private GenericContainer<?> container(String alias, String image) {
        var container = new GenericContainer<>(image).withNetwork(network).withNetworkAliases(alias);
        containers.add(container);
        return container;
    }

    private static Transferable pem(String type, byte[] bytes) {
        return Transferable.of("-----BEGIN " + type + "-----\n" + Base64.getEncoder().encodeToString(bytes)
                + "\n-----END " + type + "-----\n");
    }

    private static URI endpoint(GenericContainer<?> container, String scheme, int port) {
        return URI.create(scheme + "://" + container.getHost() + ":" + container.getMappedPort(port));
    }

    @Override
    public void close() {
        try {
            containers.reversed().forEach(GenericContainer::stop);
        } finally {
            network.close();
        }
    }
}
