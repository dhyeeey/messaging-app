package com.messaging.chat.api;

import com.messaging.chat.config.ChatProperties;
import com.messaging.chat.query.ConversationQueries;
import com.messaging.chat.query.ConversationQueries.SyncPage;
import com.messaging.common.security.CurrentUser;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Conversation-level catch-up (D19): which conversations and memberships changed since the client's last
 * sync. The client then calls {@code /conversations/{id}/changes} for each one it holds a cursor for.
 */
@Profile("!migrate")
@RestController
class SyncController {

    private final ConversationQueries queries;
    private final ChatProperties properties;

    SyncController(ConversationQueries queries, ChatProperties properties) {
        this.queries = queries;
        this.properties = properties;
    }

    /** Omit {@code since} for a full sync. Continue with {@code nextSince}/{@code nextAfterId} while {@code hasMore}. */
    @GetMapping("/sync")
    SyncPage sync(CurrentUser user, @RequestParam(required = false) Instant since,
                  @RequestParam(required = false) UUID afterId, @RequestParam(required = false) Integer limit) {
        return queries.sync(user.userId(), since, afterId, PageLimits.resolve(limit, properties.syncPageMax()));
    }
}
