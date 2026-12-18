package com.messaging.chat.pipeline;

import com.messaging.common.kafka.InboundHeaders;
import com.messaging.common.kafka.NonRetryableRecordException;
import com.messaging.common.kafka.Topics;
import com.messaging.common.kafka.command.InboundMessageCommand;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumes {@code chat.messages.inbound}. A rejected command is answered with an {@code error} frame and its
 * offset committed; a malformed record goes straight to the DLQ; any other failure (database, Kafka) is
 * retried by the error handler and then sent to the DLQ.
 */
@Component
@Profile("!migrate")
class InboundMessageListener {

    private static final Logger log = LoggerFactory.getLogger(InboundMessageListener.class);

    private final MessageSendService sendService;
    private final MessageDeleteService deleteService;
    private final Fanout fanout;
    private final JsonMapper json;

    InboundMessageListener(MessageSendService sendService, MessageDeleteService deleteService, Fanout fanout,
                           JsonMapper json) {
        this.sendService = sendService;
        this.deleteService = deleteService;
        this.fanout = fanout;
        this.json = json;
    }

    @KafkaListener(topics = Topics.CHAT_MESSAGES_INBOUND,
            concurrency = "${messaging.processing.message-concurrency}")
    void onRecord(ConsumerRecord<String, String> record) {
        InboundHeaders headers = InboundHeaders.from(record.headers());
        InboundMessageCommand command = parse(record.value());
        try {
            if (InboundMessageCommand.OP_DELETE.equals(command.op())) {
                DeleteResult deleted = deleteService.delete(headers.userId(), command);
                fanout.messageDeleted(deleted);
                return;
            }
            if (InboundMessageCommand.OP_SEND.equals(command.op())) {
                SendResult result = sendService.send(headers.userId(), command);
                fanout.messageStored(headers, command, result);
                return;
            }
            throw new CommandRejectedException(Rejection.UNSUPPORTED_TYPE, "Unsupported op: " + command.op());
        } catch (CommandRejectedException e) {
            log.debug("Rejected {} from {}: {}", command.op(), headers.userId(), e.rejection());
            fanout.rejected(headers, command, e);
        }
    }

    private InboundMessageCommand parse(String value) {
        if (value == null) {
            throw new NonRetryableRecordException("Record has no value");
        }
        try {
            return json.readValue(value, InboundMessageCommand.class);
        } catch (JacksonException e) {
            throw new NonRetryableRecordException("Malformed chat.messages.inbound value", e);
        }
    }
}
