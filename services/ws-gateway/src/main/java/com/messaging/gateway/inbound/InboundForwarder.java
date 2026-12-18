package com.messaging.gateway.inbound;

import com.messaging.common.core.id.IdGenerator;
import com.messaging.common.kafka.MessagingHeaders;
import com.messaging.common.kafka.Topics;
import com.messaging.common.kafka.command.InboundMessageCommand;
import com.messaging.common.kafka.command.InboundReceiptCommand;
import com.messaging.gateway.config.GatewayProperties;
import com.messaging.gateway.connection.Connection;
import com.messaging.gateway.frame.ClientFrame;
import com.messaging.gateway.frame.ErrorCode;
import com.messaging.gateway.frame.FrameWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Headers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Turns client commands into Kafka records keyed by conversation id (per-conversation ordering). Identity goes
 * into headers from the authenticated socket, never from the frame. Only the shape is checked here; membership
 * and content rules are the worker's job. If Kafka does not take the record the client gets
 * {@code error UNAVAILABLE} and retries with the same {@code clientMsgId}.
 */
@Component
public class InboundForwarder {

    private static final Logger log = LoggerFactory.getLogger(InboundForwarder.class);

    private final KafkaTemplate<String, String> kafka;
    private final JsonMapper json;
    private final FrameWriter frames;
    private final IdGenerator ids;
    private final String gatewayId;

    InboundForwarder(KafkaTemplate<String, String> kafka, JsonMapper json, FrameWriter frames, IdGenerator ids,
                     GatewayProperties properties) {
        this.kafka = kafka;
        this.json = json;
        this.frames = frames;
        this.ids = ids;
        this.gatewayId = properties.id();
    }

    public void messageSend(Connection connection, ClientFrame frame) {
        MsgSendPayload payload = bind(connection, frame, MsgSendPayload.class);
        if (payload == null) {
            return;
        }
        if (payload.clientMsgId() == null || payload.conversationId() == null) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "clientMsgId and conversationId are required",
                    frame.id(), payload.clientMsgId(), payload.conversationId()));
            return;
        }
        InboundMessageCommand command = new InboundMessageCommand(InboundMessageCommand.OP_SEND, frame.id(),
                payload.clientMsgId(), payload.conversationId(), payload.type(), payload.body(),
                payload.replyToMessageId(), payload.uploadIds());
        publish(connection, Topics.CHAT_MESSAGES_INBOUND, payload.conversationId(), command, frame.id(),
                payload.clientMsgId());
    }

    public void messageDelete(Connection connection, ClientFrame frame) {
        MsgDeletePayload payload = bind(connection, frame, MsgDeletePayload.class);
        if (payload == null) {
            return;
        }
        if (payload.conversationId() == null || payload.messageId() == null) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "conversationId and messageId are required",
                    frame.id(), null, payload.conversationId()));
            return;
        }
        InboundMessageCommand command = InboundMessageCommand.delete(frame.id(), payload.conversationId(),
                payload.messageId());
        publish(connection, Topics.CHAT_MESSAGES_INBOUND, payload.conversationId(), command, frame.id(), null);
    }

    /** {@code receipt.delivered} / {@code receipt.read}; the frame type is the command op. */
    public void receipt(Connection connection, ClientFrame frame) {
        ReceiptPayload payload = bind(connection, frame, ReceiptPayload.class);
        if (payload == null) {
            return;
        }
        if (payload.conversationId() == null || payload.seq() == null || payload.seq() < 1) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "conversationId and seq >= 1 are required",
                    frame.id(), null, payload.conversationId()));
            return;
        }
        InboundReceiptCommand command = new InboundReceiptCommand(frame.t(), payload.conversationId(),
                payload.seq());
        publish(connection, Topics.CHAT_RECEIPTS_INBOUND, payload.conversationId(), command, frame.id(), null);
    }

    private <T> T bind(Connection connection, ClientFrame frame, Class<T> type) {
        if (frame.d() == null || !frame.d().isObject()) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "d must be an object", frame.id(), null, null));
            return null;
        }
        try {
            return json.treeToValue(frame.d(), type);
        } catch (JacksonException e) {
            connection.send(frames.error(ErrorCode.INVALID_MESSAGE, "Invalid " + frame.t() + " payload",
                    frame.id(), null, null));
            return null;
        }
    }

    private void publish(Connection connection, String topic, UUID conversationId, Object command, String frameId,
                         UUID clientMsgId) {
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, conversationId.toString(),
                json.writeValueAsString(command));
        Headers headers = record.headers();
        header(headers, MessagingHeaders.USER_ID, connection.identity().userId().toString());
        header(headers, MessagingHeaders.DEVICE_ID, connection.identity().deviceId());
        header(headers, MessagingHeaders.GATEWAY_ID, gatewayId);
        header(headers, MessagingHeaders.CONN_ID, connection.connId());
        header(headers, MessagingHeaders.TRACE_ID, ids.newId().toString());
        try {
            kafka.send(record).whenComplete((result, error) -> {
                if (error != null) {
                    unavailable(connection, topic, error, frameId, clientMsgId, conversationId);
                }
            });
        } catch (RuntimeException e) {
            unavailable(connection, topic, e, frameId, clientMsgId, conversationId);
        }
    }

    private void unavailable(Connection connection, String topic, Throwable error, String frameId, UUID clientMsgId,
                             UUID conversationId) {
        log.warn("Publish to {} failed: {}", topic, error.getMessage());
        connection.send(frames.error(ErrorCode.UNAVAILABLE, "Temporarily unavailable, retry", frameId, clientMsgId,
                conversationId));
    }

    private static void header(Headers headers, String name, String value) {
        headers.add(name, value.getBytes(StandardCharsets.UTF_8));
    }

    /** {@code d} of {@code msg.send} (contracts {@code ws/msg.send.v1}). */
    record MsgSendPayload(UUID clientMsgId, UUID conversationId, String type, String body, UUID replyToMessageId,
                          List<UUID> uploadIds) {
    }

    /** {@code d} of {@code msg.delete} (contracts {@code ws/msg.delete.v1}). */
    record MsgDeletePayload(UUID conversationId, UUID messageId) {
    }

    /** {@code d} of {@code receipt.delivered} / {@code receipt.read} (contracts {@code ws/receipt.v1}). */
    record ReceiptPayload(UUID conversationId, Long seq) {
    }
}
