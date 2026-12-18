package com.messaging.chat.pipeline;

import com.messaging.chat.query.MessageView;
import com.messaging.common.kafka.InboundHeaders;
import com.messaging.common.kafka.command.InboundMessageCommand;
import com.messaging.presence.DeliveryTransport;
import com.messaging.presence.GatewayDelivery;
import com.messaging.presence.PresenceEntry;
import com.messaging.presence.PresenceRegistry;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Live delivery after commit: one pipelined presence lookup, then one {@code SPUBLISH} per gateway pod.
 * Best effort; failures are logged and never fail the record, because Postgres plus REST sync is the
 * durable path. Runs inline on the partition thread, which is why group size is capped (D25).
 */
@Component
@Profile("!migrate")
class Fanout {

    private static final Logger log = LoggerFactory.getLogger(Fanout.class);

    private final PresenceRegistry presence;
    private final DeliveryTransport transport;
    private final FrameFactory frames;

    Fanout(PresenceRegistry presence, DeliveryTransport transport, FrameFactory frames) {
        this.presence = presence;
        this.transport = transport;
        this.frames = frames;
    }

    /** {@code msg.ack} to the sending connection, {@code msg.new} to every other connection of every member. */
    void messageStored(InboundHeaders sender, InboundMessageCommand command, SendResult result) {
        var message = result.message();
        Frame ack = frames.create(Frame.MSG_ACK, new FramePayloads.MsgAck(command.frameId(), message.getClientMsgId(),
                message.getConversationId(), message.getMessageId(), message.getSeq(), message.getSentAt()));
        publish(sender.gatewayId(), List.of(sender.connId()), ack);

        Frame created = frames.create(Frame.MSG_NEW, MessageView.of(message));
        toMembers(result.memberIds(), sender, created);
    }

    /**
     * {@code msg.deleted} to every connection of every member, including the actor (other tabs need it).
     * History omits tombstones; this frame (and {@code /changes}) is how open clients remove the bubble.
     */
    void messageDeleted(DeleteResult result) {
        Frame deleted = frames.create(Frame.MSG_DELETED, MessageView.of(result.message()));
        toMembers(result.memberIds(), null, deleted);
    }

    /** {@code error} to the sending connection only. */
    void rejected(InboundHeaders sender, InboundMessageCommand command, CommandRejectedException rejection) {
        Frame error = frames.create(Frame.ERROR, new FramePayloads.Error(rejection.rejection().name(),
                rejection.getMessage(), command == null ? null : command.frameId(),
                command == null ? null : command.clientMsgId(),
                command == null ? null : command.conversationId()));
        publish(sender.gatewayId(), List.of(sender.connId()), error);
    }

    /** {@code receipt.update} to every member's connections except the one that sent the receipt. */
    void receiptChanged(InboundHeaders sender, ReceiptResult result) {
        Frame update = frames.create(Frame.RECEIPT_UPDATE, new FramePayloads.ReceiptUpdate(result.conversationId(),
                result.userId(), result.deliveredSeq(), result.readSeq()));
        toMembers(result.memberIds(), sender, update);
    }

    private void toMembers(Collection<UUID> memberIds, InboundHeaders exclude, Frame frame) {
        Map<UUID, List<PresenceEntry>> online;
        try {
            online = presence.lookupAll(memberIds);
        } catch (RuntimeException e) {
            log.warn("Presence lookup failed; members will catch up via sync: {}", e.getMessage());
            return;
        }
        Map<String, List<String>> byGateway = new LinkedHashMap<>();
        for (List<PresenceEntry> entries : online.values()) {
            for (PresenceEntry entry : entries) {
                if (exclude != null
                        && entry.gatewayId().equals(exclude.gatewayId())
                        && entry.connId().equals(exclude.connId())) {
                    continue;
                }
                byGateway.computeIfAbsent(entry.gatewayId(), g -> new ArrayList<>()).add(entry.connId());
            }
        }
        byGateway.forEach((gatewayId, connIds) -> publish(gatewayId, connIds, frame));
    }

    private void publish(String gatewayId, List<String> connIds, Frame frame) {
        try {
            transport.publish(gatewayId, new GatewayDelivery(connIds, frame));
        } catch (RuntimeException e) {
            log.warn("Delivery of {} to gateway {} failed: {}", frame.t(), gatewayId, e.getMessage());
        }
    }
}
