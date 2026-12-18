package com.messaging.chat.api;

import com.messaging.chat.config.ChatProperties;
import com.messaging.chat.query.MessageQueries;
import com.messaging.chat.query.MessageQueries.ChangesPage;
import com.messaging.chat.query.MessageQueries.HistoryPage;
import com.messaging.chat.query.MessageView;
import com.messaging.common.security.CurrentUser;
import com.messaging.common.web.error.ApiException;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Reading messages. Sending, editing and deleting go over WebSocket (D26). */
@Profile("!migrate")
@RestController
@RequestMapping("/conversations/{conversationId}")
class MessageController {

    private final MessageQueries queries;
    private final ChatProperties properties;

    MessageController(MessageQueries queries, ChatProperties properties) {
        this.queries = queries;
        this.properties = properties;
    }

    /** Keyset history by {@code seq}: newest page by default, then {@code before} the oldest seq you hold. */
    @GetMapping("/messages")
    HistoryPage history(CurrentUser user, @PathVariable UUID conversationId,
                        @RequestParam(required = false) Long before, @RequestParam(required = false) Long after,
                        @RequestParam(required = false) Integer limit) {
        return queries.history(user.userId(), conversationId, before, after,
                PageLimits.resolve(limit, properties.historyPageMax()));
    }

    @GetMapping("/messages/{messageId}")
    MessageView message(CurrentUser user, @PathVariable UUID conversationId, @PathVariable UUID messageId) {
        return queries.message(user.userId(), conversationId, messageId);
    }

    /** Incremental sync of one conversation by event position (D18, D45). */
    @GetMapping("/changes")
    ChangesPage changes(CurrentUser user, @PathVariable UUID conversationId, @RequestParam long sinceEventSeq,
                        @RequestParam(required = false) Integer limit) {
        if (sinceEventSeq < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "sinceEventSeq must not be negative.");
        }
        return queries.changes(user.userId(), conversationId, sinceEventSeq,
                PageLimits.resolve(limit, properties.historyPageMax()));
    }
}
