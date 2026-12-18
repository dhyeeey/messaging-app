package com.messaging.chat.pipeline;

import com.messaging.common.kafka.InboundHeaders;
import com.messaging.common.kafka.NonRetryableRecordException;
import com.messaging.common.kafka.Topics;
import com.messaging.common.kafka.command.InboundReceiptCommand;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Consumes {@code chat.receipts.inbound}; invalid or no-op receipts are dropped silently. */
@Component
@Profile("!migrate")
class ReceiptListener {

    private final ReceiptService receipts;
    private final Fanout fanout;
    private final JsonMapper json;

    ReceiptListener(ReceiptService receipts, Fanout fanout, JsonMapper json) {
        this.receipts = receipts;
        this.fanout = fanout;
        this.json = json;
    }

    @KafkaListener(topics = Topics.CHAT_RECEIPTS_INBOUND,
            concurrency = "${messaging.processing.receipt-concurrency}")
    void onRecord(ConsumerRecord<String, String> record) {
        InboundHeaders headers = InboundHeaders.from(record.headers());
        InboundReceiptCommand command = parse(record.value());
        receipts.apply(headers.userId(), command).ifPresent(result -> fanout.receiptChanged(headers, result));
    }

    private InboundReceiptCommand parse(String value) {
        if (value == null) {
            throw new NonRetryableRecordException("Record has no value");
        }
        try {
            return json.readValue(value, InboundReceiptCommand.class);
        } catch (JacksonException e) {
            throw new NonRetryableRecordException("Malformed chat.receipts.inbound value", e);
        }
    }
}
