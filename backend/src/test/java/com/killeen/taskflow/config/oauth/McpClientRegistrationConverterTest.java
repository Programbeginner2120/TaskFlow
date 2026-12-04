package com.killeen.taskflow.config.oauth;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.OAuth2ClientRegistration;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import static org.assertj.core.api.Assertions.*;

public class McpClientRegistrationConverterTest {

    private static final String CLAUDE_CALLBACK = "https://claude.ai/api/mcp/auth_callback";

    private McpClientRegistrationConverter converter;

    @BeforeEach
    void setUp() {
        OAuthProperties properties = new OAuthProperties();
        properties.setIssuer("https://taskflow.example");
        properties.setAllowedRedirectUris(List.of(CLAUDE_CALLBACK));
        converter = new McpClientRegistrationConverter(properties);
    }

    private OAuth2ClientRegistration registration(String... redirectUris) {
        OAuth2ClientRegistration.Builder builder = OAuth2ClientRegistration.builder()
                .clientName("Claude")
                .grantType("client_credentials")
                .grantType("authorization_code")
                .scope("admin");
        for (String uri : redirectUris) {
            builder.redirectUri(uri);
        }
        return builder.build();
    }

    @Test
    void convert_allowlistedRedirect_pinsGrantsScopesAndTokenLifetimes() {
        RegisteredClient client = converter.convert(registration(CLAUDE_CALLBACK));

        assertThat(client.getRedirectUris()).containsExactly(CLAUDE_CALLBACK);
        assertThat(client.getAuthorizationGrantTypes()).containsExactlyInAnyOrder(
                AuthorizationGrantType.AUTHORIZATION_CODE, AuthorizationGrantType.REFRESH_TOKEN);
        assertThat(client.getScopes()).containsExactlyInAnyOrder("tasks:read", "tasks:write");
        assertThat(client.getClientSettings().isRequireProofKey()).isTrue();
        assertThat(client.getClientSettings().isRequireAuthorizationConsent()).isTrue();
        assertThat(client.getTokenSettings().getAccessTokenTimeToLive()).isEqualTo(Duration.ofHours(1));
        assertThat(client.getTokenSettings().isReuseRefreshTokens()).isFalse();
    }

    @Test
    void convert_unlistedRedirect_rejected() {
        assertThatThrownBy(() -> converter.convert(registration(CLAUDE_CALLBACK, "https://evil.example/callback")))
                .isInstanceOf(OAuth2AuthenticationException.class)
                .extracting(e -> ((OAuth2AuthenticationException) e).getError().getErrorCode())
                .isEqualTo(OAuth2ErrorCodes.INVALID_REDIRECT_URI);
    }

    @Test
    void convert_noRedirect_rejected() {
        assertThatThrownBy(() -> converter.convert(registration()))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }

    @Test
    void isAllowed_loopbackHttpOnAnyPort_allowed() {
        assertThat(converter.isAllowed("http://localhost:33418/callback")).isTrue();
        assertThat(converter.isAllowed("http://127.0.0.1:6274/oauth/callback")).isTrue();
        assertThat(converter.isAllowed("http://[::1]:8080/cb")).isTrue();
    }

    @Test
    void isAllowed_lookalikesAndHttpsLoopback_rejected() {
        assertThat(converter.isAllowed("http://localhost.evil.example/cb")).isFalse();
        assertThat(converter.isAllowed("https://claude.ai/api/mcp/auth_callback/../evil")).isFalse();
        assertThat(converter.isAllowed("http://claude.ai/api/mcp/auth_callback")).isFalse();
        assertThat(converter.isAllowed("not a uri")).isFalse();
    }
}
