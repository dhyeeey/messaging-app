package com.messaging.chat.directory;

import com.messaging.chat.config.ChatProperties;
import com.messaging.common.web.error.ApiException;
import java.net.http.HttpClient;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Calls {@code POST /users/batch} on auth-service with the caller's own access token, so auth-service
 * applies its normal authorization and no service credential is needed.
 */
@Component
class RestUserDirectory implements UserDirectory {

    private static final Logger log = LoggerFactory.getLogger(RestUserDirectory.class);
    private static final int MAX_BATCH = 200;

    private final RestClient client;

    RestUserDirectory(ChatProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.directoryConnectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.directoryReadTimeout());
        this.client = RestClient.builder()
                .baseUrl(properties.authBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    private record DirectoryUser(UUID id, String username, String displayName, String avatarUrl) {
    }

    @Override
    public void requireExisting(Set<UUID> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        if (userIds.size() > MAX_BATCH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_USERS",
                    "At most " + MAX_BATCH + " users per request.");
        }
        String token = callerToken();
        List<DirectoryUser> found;
        try {
            found = client.post()
                    .uri("/users/batch")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("ids", List.copyOf(userIds)))
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<DirectoryUser>>() { });
        } catch (RestClientException e) {
            log.warn("User directory call failed: {}", e.getMessage());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "USER_DIRECTORY_UNAVAILABLE",
                    "User lookup is temporarily unavailable, please retry.");
        }
        Set<UUID> missing = new HashSet<>(userIds);
        if (found != null) {
            found.forEach(user -> missing.remove(user.id()));
        }
        if (!missing.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Unknown user ids: " + missing);
        }
    }

    private static String callerToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        throw new IllegalStateException("User directory lookups require an authenticated request");
    }
}
