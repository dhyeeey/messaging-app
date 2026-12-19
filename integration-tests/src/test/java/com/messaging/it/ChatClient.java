package com.messaging.it;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class ChatClient implements WebSocket.Listener, AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final LinkedBlockingQueue<JsonNode> frames = new LinkedBlockingQueue<>();
    private final CompletableFuture<Integer> closed = new CompletableFuture<>();
    private final StringBuilder text = new StringBuilder();
    private final WebSocket socket;

    ChatClient(HttpClient client, URI gateway, String ticket) throws Exception {
        socket = client.newWebSocketBuilder()
                .buildAsync(gateway.resolve("/ws?ticket=" + ticket), this).get(10, SECONDS);
    }

    @Override
    public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
        text.append(data);
        if (last) {
            frames.add(JSON.readTree(text.toString()));
            text.setLength(0);
        }
        ws.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket ws, int status, String reason) {
        closed.complete(status);
        return null;
    }

    @Override
    public void onError(WebSocket ws, Throwable error) {
        closed.completeExceptionally(error);
    }

    void send(String type, Map<String, ?> payload) throws Exception {
        String frame = JSON.writeValueAsString(Map.of("v", 1, "id", UUID.randomUUID(),
                "t", type, "ts", System.currentTimeMillis(), "d", payload));
        socket.sendText(frame, true).get(10, SECONDS);
    }

    JsonNode receive(String type) throws Exception {
        long deadline = System.nanoTime() + SECONDS.toNanos(20);
        while (true) {
            JsonNode frame = frames.poll(deadline - System.nanoTime(), java.util.concurrent.TimeUnit.NANOSECONDS);
            assertNotNull(frame, "Timed out waiting for " + type);
            String actual = frame.path("t").asString();
            if (actual.equals(type)) return frame.get("d");
            // A retried send can deliver a second notification for the same stored message.
            if (!actual.equals("msg.new")) fail("Expected " + type + ", received " + frame);
        }
    }

    int closeCode() throws Exception {
        return closed.get(20, SECONDS);
    }

    @Override
    public void close() {
        socket.abort();
    }
}
