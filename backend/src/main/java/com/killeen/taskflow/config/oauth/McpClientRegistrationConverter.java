package com.killeen.taskflow.config.oauth;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.List;
import java.util.Set;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.OAuth2ClientRegistration;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.converter.OAuth2ClientRegistrationRegisteredClientConverter;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;

import lombok.RequiredArgsConstructor;

/**
 * Converts open (anonymous) dynamic client registrations into registered clients, constraining what any
 * caller may register: allowlisted redirect URIs only, authorization code + refresh token grants only,
 * and TaskFlow's scopes. PKCE and the consent screen are already required by the default converter.
 * Not a @Component: web MVC test slices auto-register Converter beans and would drag in OAuthProperties.
 */
@RequiredArgsConstructor
public class McpClientRegistrationConverter implements Converter<OAuth2ClientRegistration, RegisteredClient> {

    public static final String SCOPE_READ  = "tasks:read";
    public static final String SCOPE_WRITE = "tasks:write";

    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    private final OAuthProperties oauthProperties;
    private final OAuth2ClientRegistrationRegisteredClientConverter delegate =
            new OAuth2ClientRegistrationRegisteredClientConverter();

    @Override
    public RegisteredClient convert(OAuth2ClientRegistration registration) {
        List<String> redirectUris = registration.getRedirectUris();
        // Without this, anyone could register a redirect that sends a victim's authorization code to them
        if (redirectUris == null || redirectUris.isEmpty() || !redirectUris.stream().allMatch(this::isAllowed)) {
            throw new OAuth2AuthenticationException(
                    new OAuth2Error(OAuth2ErrorCodes.INVALID_REDIRECT_URI, "redirect_uri is not allowed", null));
        }

        return RegisteredClient.from(delegate.convert(registration))
                .authorizationGrantTypes(grantTypes -> {
                    grantTypes.clear();
                    grantTypes.add(AuthorizationGrantType.AUTHORIZATION_CODE);
                    grantTypes.add(AuthorizationGrantType.REFRESH_TOKEN);
                })
                .scopes(scopes -> {
                    scopes.clear();
                    scopes.add(SCOPE_READ);
                    scopes.add(SCOPE_WRITE);
                })
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(Duration.ofHours(1))
                        .refreshTokenTimeToLive(Duration.ofDays(30))
                        .reuseRefreshTokens(false)
                        .build())
                .build();
    }

    boolean isAllowed(String redirectUri) {
        if (oauthProperties.getAllowedRedirectUris().contains(redirectUri)) {
            return true;
        }
        // Native/CLI clients (Claude Code, MCP Inspector) listen on loopback, per RFC 8252
        try {
            URI uri = new URI(redirectUri);
            return "http".equals(uri.getScheme()) && LOOPBACK_HOSTS.contains(uri.getHost());
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
