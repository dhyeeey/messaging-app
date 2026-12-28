package com.messaging.it;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Timeout(120)
class BackendIT {
    private static final Pattern CODE = Pattern.compile("\\b\\d{6}\\b");
    private final BackendStack stack = new BackendStack();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final JsonMapper json = JsonMapper.builder().build();

    private record User(String id, String token) {}

    @BeforeAll
    void start() throws Exception {
        stack.start();
    }

    @AfterAll
    void stop() {
        http.close();
        stack.close();
    }

    @Test
    void newChatsSyncAcrossApiReplicas() throws Exception {
        User alice = register();
        User bob = register();
        String id = direct(alice, bob);
        assertEquals(id, direct(bob, alice));
        JsonNode group = post(stack.api, "/conversations/groups", alice,
                Map.of("title", "Test group", "memberIds", List.of(bob.id())));
        assertEquals(2, group.get("members").size());
        var synced = get(stack.peerApi, "/sync", bob).get("conversations").values().stream()
                .map(chat -> chat.get("id").asString()).toList();
        assertTrue(synced.contains(id));
        assertTrue(synced.contains(group.get("conversation").get("id").asString()));
    }

    @Test
    void nonMemberCannotPostIntoADirectChat() throws Exception {
        User alice = register();
        String id = direct(alice, register());
        try (var outsider = connect(register(), stack.peerGateway)) {
            outsider.send("msg.send", message(id));
            assertEquals("NOT_A_MEMBER", outsider.receive("error").get("code").asString());
        }
        assertTrue(get(stack.api, "/conversations/" + id + "/messages", alice).get("messages").isEmpty());
    }

    @Test
    void retriesReceiptsAndDeletesReachTheOtherGateway() throws Exception {
        User alice = register();
        User bob = register();
        String id = direct(alice, bob);
        String path = "/conversations/" + id;
        try (var a = connect(alice, stack.gateway); var b = connect(bob, stack.peerGateway)) {
            var message = message(id);
            a.send("msg.send", message);
            var ack = a.receive("msg.ack");
            String stored = ack.get("messageId").asString();
            assertEquals(stored, b.receive("msg.new").get("id").asString());
            a.send("msg.send", message);
            assertEquals(stored, a.receive("msg.ack").get("messageId").asString());
            assertEquals(1, get(stack.api, path + "/messages", bob).get("messages").size());

            for (String kind : List.of("delivered", "read")) {
                b.send("receipt." + kind, Map.of("conversationId", id, "seq", ack.get("seq").asLong()));
                assertEquals(ack.get("seq").asLong(), a.receive("receipt.update").get(kind + "Seq").asLong());
            }
            a.send("msg.delete", Map.of("conversationId", id, "messageId", stored));
            assertEquals(stored, b.receive("msg.deleted").get("id").asString());
            assertTrue(get(stack.peerApi, path + "/messages", bob).get("messages").isEmpty());
            var changes = get(stack.api, path + "/changes?sinceEventSeq=0", bob).get("messages");
            assertEquals(1, changes.size());
            assertEquals(stored, changes.get(0).get("id").asString());
            assertTrue(changes.get(0).path("deletedAt").isString());
        }
    }

    @Test
    void burstKeepsClientOrderInAcknowledgementsAndHistory() throws Exception {
        User alice = register();
        User bob = register();
        String id = direct(alice, bob);
        var ids = new ArrayList<String>();
        try (var client = connect(alice, stack.gateway)) {
            for (int i = 0; i < 8; i++) {
                var message = message(id);
                ids.add(message.get("clientMsgId"));
                client.send("msg.send", message);
            }
            for (int i = 0; i < ids.size(); i++) {
                var ack = client.receive("msg.ack");
                assertEquals(ids.get(i), ack.get("clientMsgId").asString());
                assertEquals(i + 1, ack.get("seq").asLong());
            }
        }
        var history = get(stack.peerApi, "/conversations/" + id + "/messages", bob).get("messages");
        assertEquals(ids, history.values().stream().map(m -> m.get("clientMsgId").asString()).toList());
    }

    @Test
    void logoutClosesBothConnectionsForOneSession() throws Exception {
        User user = register();
        try (var a = connect(user, stack.gateway); var b = connect(user, stack.peerGateway)) {
            var response = request(stack.peerAuth, "/auth/logout-all", user, Map.of(), null);
            assertEquals(204, response.statusCode());
            assertEquals(4401, a.closeCode());
            assertEquals(4401, b.closeCode());
        }
    }

    @Test
    void phoneIsOptionalAndOnlyChangesAfterVerification() throws Exception {
        User user = register();
        String phone = "/auth/identities/phone";
        String verify = "/auth/identities/verify";
        assertTrue(get(stack.auth, "/auth/me", user).get("phone").isNull());
        var first = post(stack.auth, phone, user, Map.of("phone", "+14155550123"));
        assertTrue(get(stack.peerAuth, "/auth/me", user).get("phone").isNull());
        request(stack.peerAuth, verify, user, Map.of("challengeId", first.get("challengeId").asString(),
                "code", mailCode("14155550123@sms.local")), null);
        var second = post(stack.peerAuth, phone, user, Map.of("phone", "+14155550124"));
        assertEquals("+14155550123", get(stack.auth, "/auth/me", user).get("phone").asString());
        String code = mailCode("14155550124@sms.local");
        String challenge = second.get("challengeId").asString();
        var wrong = Map.of("challengeId", challenge, "code", code.equals("000000") ? "111111" : "000000");
        assertEquals(400, rawRequest(stack.auth, verify, user, wrong, null).statusCode());
        assertEquals("+14155550123", get(stack.auth, "/auth/me", user).get("phone").asString());
        var proof = Map.of("challengeId", challenge, "code", code);
        request(stack.auth, verify, user, proof, null);
        assertEquals(400, rawRequest(stack.peerAuth, verify, user, proof, null).statusCode());
        assertEquals("+14155550124", get(stack.auth, "/auth/me", user).get("phone").asString());

        var remove = HttpRequest.newBuilder(stack.peerAuth.resolve(phone))
                .header("Authorization", "Bearer " + user.token()).DELETE().build();
        assertEquals(204, http.send(remove, HttpResponse.BodyHandlers.discarding()).statusCode());
        assertTrue(get(stack.auth, "/auth/me", user).get("phone").isNull());
        String username = "edit" + UUID.randomUUID().toString().substring(0, 8);
        request(stack.peerAuth, "/auth/profile", user, Map.of("displayName", "Updated", "username", username), null);
        assertEquals(username, get(stack.auth, "/auth/me", user).get("username").asString());
    }

    private Map<String, String> message(String id) {
        return Map.of("conversationId", id, "clientMsgId", UUID.randomUUID().toString(),
                "type", "TEXT", "body", "Hello");
    }

    private String direct(User user, User peer) throws Exception {
        return post(stack.peerApi, "/conversations/direct", user, Map.of("userId", peer.id()))
                .get("conversation").get("id").asString();
    }

    private ChatClient connect(User user, URI gateway) throws Exception {
        var ticket = post(stack.peerAuth, "/auth/ws-ticket", user, Map.of()).get("ticket").asString();
        var client = new ChatClient(http, gateway, ticket);
        try {
            client.receive("auth.ok");
            return client;
        } catch (Exception | AssertionError e) {
            client.close();
            throw e;
        }
    }

    private User register() throws Exception {
        String name = "test" + UUID.randomUUID().toString().substring(0, 8);
        String email = name + "@example.test";
        String path = "/auth/register/verifications";
        String challenge = post(stack.auth, path, null, Map.of("type", "EMAIL", "value", email))
                .get("challengeId").asString();
        request(stack.peerAuth, path + "/" + challenge + "/confirm", null, Map.of("code", mailCode(email)), null);

        var device = Map.of("deviceId", UUID.randomUUID());
        String password = UUID.randomUUID().toString();
        var check = Map.of("username", name, "emailChallengeId", challenge);
        assertTrue(post(stack.auth, "/auth/register/username", null, check).asBoolean());
        var created = post(stack.auth, "/auth/register", null, Map.of("username", name, "displayName", name,
                "password", password, "device", device, "email", email, "emailChallengeId", challenge));
        assertEquals(400, rawRequest(stack.peerAuth, "/auth/register/username", null, check, null).statusCode());
        var login = request(stack.peerAuth, "/auth/login", null,
                Map.of("identifier", name, "password", password, "device", device), null);
        String cookie = login.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
        var refreshed = json.readTree(request(stack.auth, "/auth/refresh", null, Map.of(), cookie).body());
        String id = created.get("user").get("id").asString();
        assertEquals(id, refreshed.get("user").get("id").asString());
        return new User(id, refreshed.get("accessToken").asString());
    }

    private String mailCode(String email) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        do {
            for (var mail : get(stack.inbox, "/api/v1/messages", null).get("messages")) {
                if (email.equals(mail.get("To").get(0).get("Address").asString())) {
                    var body = get(stack.inbox, "/api/v1/message/" + mail.get("ID").asString(), null);
                    var match = CODE.matcher(body.get("Text").asString());
                    assertTrue(match.find(), "Expected a six-digit verification code");
                    return match.group();
                }
            }
            Thread.sleep(100);
        } while (System.nanoTime() < deadline);
        return fail("Verification email did not arrive");
    }

    private JsonNode post(URI base, String path, User user, Map<String, ?> body) throws Exception {
        return json.readTree(request(base, path, user, body, null).body());
    }

    private JsonNode get(URI base, String path, User user) throws Exception {
        return json.readTree(request(base, path, user, null, null).body());
    }

    private HttpResponse<String> request(URI base, String path, User user, Map<String, ?> body, String cookie)
            throws Exception {
        var response = rawRequest(base, path, user, body, cookie);
        assertEquals(2, response.statusCode() / 100, () -> path + " returned HTTP " + response.statusCode());
        return response;
    }

    private HttpResponse<String> rawRequest(URI base, String path, User user, Map<String, ?> body, String cookie)
            throws Exception {
        var builder = HttpRequest.newBuilder(base.resolve(path)).timeout(Duration.ofSeconds(15));
        if (user != null) builder.header("Authorization", "Bearer " + user.token());
        if (cookie != null) builder.header("Cookie", cookie);
        if (body != null) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
