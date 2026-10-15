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
@Profile("worker")
class InboundMessageListener {

    private static final Logger log = LoggerFactory.getLogger(InboundMessageListener.class);

    private final MessageSendService sendService;
    private final Fanout fanout;
    private final JsonMapper json;

    InboundMessageListener(MessageSendService sendService, Fanout fanout, JsonMapper json) {
        this.sendService = sendService;
        this.fanout = fanout;
        this.json = json;
    }

    @KafkaListener(topics = Topics.CHAT_MESSAGES_INBOUND)
    void onRecord(ConsumerRecord<String, String> record) {
        InboundHeaders headers = InboundHeaders.from(record.headers());
        InboundMessageCommand command = parse(record.value());
        SendResult result;
        try {
            result = sendService.send(headers.userId(), command);
        } catch (CommandRejectedException e) {
            log.debug("Rejected msg.send {} from {}: {}", command.clientMsgId(), headers.userId(), e.rejection());
            fanout.rejected(headers, command, e);
            return;
        }
        fanout.messageStored(headers, command, result);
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
