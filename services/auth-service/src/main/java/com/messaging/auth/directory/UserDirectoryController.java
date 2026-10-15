package com.messaging.auth.directory;

import com.messaging.auth.api.dto.AuthDtos.UserView;
import com.messaging.auth.identity.IdentifierNormalizer;
import com.messaging.auth.identity.UserRepository;
import com.messaging.common.security.CurrentUser;
import com.messaging.common.web.error.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public profile lookup for any logged-in user (D33): id, username, display name, avatar. Never exposes
 * emails or phones. People search (D56) matches usernames and display names only.
 */
@RestController
@RequestMapping("/users")
class UserDirectoryController {

    static final int MAX_BATCH = 200;
    static final int MIN_QUERY = 2;
    static final int MAX_QUERY = 64;
    static final int MAX_RESULTS = 50;

    private final UserRepository users;
    private final IdentifierNormalizer normalizer;

    UserDirectoryController(UserRepository users, IdentifierNormalizer normalizer) {
        this.users = users;
        this.normalizer = normalizer;
    }

    record BatchRequest(@NotEmpty @Size(max = MAX_BATCH) List<@NotNull UUID> ids) {
    }

    /**
     * Active users other than the caller whose username or display name contains {@code q}. Queries shorter
     * than {@value #MIN_QUERY} characters return an empty list.
     */
    @GetMapping("/search")
    List<UserView> search(CurrentUser user, @RequestParam("q") String q,
                          @RequestParam(defaultValue = "20") int limit) {
        String query = q.strip().replaceFirst("^@", "").replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (query.length() > MAX_QUERY) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUERY",
                    "Search text must be at most " + MAX_QUERY + " characters.");
        }
        if (query.length() < MIN_QUERY) {
            return List.of();
        }
        String escaped = escapeLike(query);
        return users.search(query, escaped + "%", "% " + escaped + "%", "%" + escaped + "%", user.userId(),
                        Limit.of(Math.clamp(limit, 1, MAX_RESULTS)))
                .stream()
                .map(UserView::of)
                .toList();
    }

    @GetMapping("/{id}")
    UserView byId(@PathVariable UUID id) {
        return users.findById(id).map(UserView::of).orElseThrow(UserDirectoryController::notFound);
    }

    @GetMapping("/by-username/{username}")
    UserView byUsername(@PathVariable String username) {
        return users.findByUsername(normalizer.username(username))
                .map(UserView::of)
                .orElseThrow(UserDirectoryController::notFound);
    }

    /** Unknown ids are omitted from the result. */
    @PostMapping("/batch")
    List<UserView> batch(@Valid @RequestBody BatchRequest request) {
        return users.findByIdIn(request.ids().stream().distinct().toList()).stream().map(UserView::of).toList();
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found.");
    }
}
