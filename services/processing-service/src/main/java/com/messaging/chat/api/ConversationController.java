package com.messaging.chat.api;

import com.messaging.chat.api.dto.ChatDtos.AddMembersRequest;
import com.messaging.chat.api.dto.ChatDtos.ChangeRoleRequest;
import com.messaging.chat.api.dto.ChatDtos.CreateDirectRequest;
import com.messaging.chat.api.dto.ChatDtos.CreateGroupRequest;
import com.messaging.chat.api.dto.ChatDtos.MuteRequest;
import com.messaging.chat.api.dto.ChatDtos.RenameRequest;
import com.messaging.chat.config.ChatProperties;
import com.messaging.chat.conversation.ConversationService;
import com.messaging.chat.conversation.MembershipService;
import com.messaging.chat.query.ConversationQueries;
import com.messaging.chat.query.ConversationQueries.ConversationDetail;
import com.messaging.chat.query.ConversationQueries.ConversationPage;
import com.messaging.common.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Conversations and group membership. Every endpoint acts as the authenticated user. */
@Profile("!migrate")
@RestController
@RequestMapping("/conversations")
class ConversationController {

    private final ConversationService conversations;
    private final MembershipService membership;
    private final ConversationQueries queries;
    private final ChatProperties properties;

    ConversationController(ConversationService conversations, MembershipService membership,
                           ConversationQueries queries, ChatProperties properties) {
        this.conversations = conversations;
        this.membership = membership;
        this.queries = queries;
        this.properties = properties;
    }

    /** 201 when created, 200 when the direct chat already existed. */
    @PostMapping("/direct")
    ResponseEntity<ConversationDetail> createDirect(CurrentUser user, @Valid @RequestBody CreateDirectRequest body) {
        ConversationService.CreateResult result = conversations.createDirect(user.userId(), body.userId());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(queries.detail(user.userId(), result.conversationId()));
    }

    @PostMapping("/groups")
    ResponseEntity<ConversationDetail> createGroup(CurrentUser user, @Valid @RequestBody CreateGroupRequest body) {
        UUID id = conversations.createGroup(user.userId(), body.title(), body.memberIds());
        return ResponseEntity.status(HttpStatus.CREATED).body(queries.detail(user.userId(), id));
    }

    @GetMapping
    ConversationPage list(CurrentUser user, @RequestParam(required = false) String cursor,
                          @RequestParam(required = false) Integer limit) {
        return queries.list(user.userId(), cursor, PageLimits.resolve(limit, properties.syncPageMax()));
    }

    @GetMapping("/{conversationId}")
    ConversationDetail detail(CurrentUser user, @PathVariable UUID conversationId) {
        return queries.detail(user.userId(), conversationId);
    }

    @PatchMapping("/{conversationId}")
    ConversationDetail rename(CurrentUser user, @PathVariable UUID conversationId,
                              @Valid @RequestBody RenameRequest body) {
        conversations.rename(user.userId(), conversationId, body.title());
        return queries.detail(user.userId(), conversationId);
    }

    @PostMapping("/{conversationId}/members")
    ConversationDetail addMembers(CurrentUser user, @PathVariable UUID conversationId,
                                  @Valid @RequestBody AddMembersRequest body) {
        membership.addMembers(user.userId(), conversationId, body.userIds());
        return queries.detail(user.userId(), conversationId);
    }

    @DeleteMapping("/{conversationId}/members/{userId}")
    ResponseEntity<Void> removeMember(CurrentUser user, @PathVariable UUID conversationId,
                                      @PathVariable UUID userId) {
        membership.removeMember(user.userId(), conversationId, userId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{conversationId}/members/{userId}/role")
    ResponseEntity<Void> changeRole(CurrentUser user, @PathVariable UUID conversationId, @PathVariable UUID userId,
                                    @Valid @RequestBody ChangeRoleRequest body) {
        membership.changeRole(user.userId(), conversationId, userId, body.role());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{conversationId}/leave")
    ResponseEntity<Void> leave(CurrentUser user, @PathVariable UUID conversationId) {
        membership.leave(user.userId(), conversationId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{conversationId}/mute")
    ResponseEntity<Void> mute(CurrentUser user, @PathVariable UUID conversationId, @RequestBody MuteRequest body) {
        membership.mute(user.userId(), conversationId, body.until());
        return ResponseEntity.noContent().build();
    }
}
