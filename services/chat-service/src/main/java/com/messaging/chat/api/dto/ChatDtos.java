package com.messaging.chat.api.dto;

import com.messaging.chat.domain.MemberRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request bodies of the chat-api endpoints. Group size limits are enforced by the services. */
public final class ChatDtos {

    private static final int MAX_IDS_PER_REQUEST = 200;

    private ChatDtos() {
    }

    public record CreateDirectRequest(@NotNull UUID userId) {
    }

    public record CreateGroupRequest(
            @NotBlank @Size(max = 128) String title,
            @NotEmpty @Size(max = MAX_IDS_PER_REQUEST) List<@NotNull UUID> memberIds) {
    }

    public record RenameRequest(@NotBlank @Size(max = 128) String title) {
    }

    public record AddMembersRequest(@NotEmpty @Size(max = MAX_IDS_PER_REQUEST) List<@NotNull UUID> userIds) {
    }

    public record ChangeRoleRequest(@NotNull MemberRole role) {
    }

    /** {@code until} null unmutes. */
    public record MuteRequest(Instant until) {
    }
}
