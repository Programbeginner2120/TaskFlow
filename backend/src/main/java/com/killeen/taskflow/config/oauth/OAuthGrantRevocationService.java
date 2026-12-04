package com.killeen.taskflow.config.oauth;

import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Cuts off every OAuth client (e.g. a Claude connector) a user has authorized. Deleting the authorizations
 * invalidates their refresh tokens and authorization codes; already-issued access tokens are self-contained
 * JWTs and stay valid until they expire (at most 1 hour, see McpClientRegistrationConverter).
 * Consents are kept, so reconnecting skips the consent screen but still requires signing in.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class OAuthGrantRevocationService {

    private final JdbcOperations jdbcOperations;

    public void revokeAllForUser(Long userId) {
        // oauth2_authorization is owned by Spring Authorization Server; principal_name is the user id
        // (see TaskFlowUserDetailsService), and OAuth2AuthorizationService has no delete-by-principal
        int deleted = jdbcOperations.update(
                "DELETE FROM oauth2_authorization WHERE principal_name = ?", String.valueOf(userId));
        log.info("Revoked {} OAuth authorizations for userId={}", deleted, userId);
    }
}
