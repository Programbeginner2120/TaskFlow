package com.killeen.taskflow.config.oauth;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.JdbcOAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientRegistrationAuthenticationProvider;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientRegistrationAuthenticationValidator;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;

/**
 * OAuth 2.1 authorization server (login, consent, tokens, dynamic client registration) and the resource
 * server rules for the MCP endpoint. Both chains are ordered ahead of SecurityConfig's REST API chain,
 * which is unchanged and keeps using its own JWTs.
 */
@Configuration
public class AuthorizationServerConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain authorizationServerSecurityFilterChain(HttpSecurity http,
            OAuthProperties oauthProperties) throws Exception {
        McpClientRegistrationConverter registrationConverter = new McpClientRegistrationConverter(oauthProperties);
        http
            .oauth2AuthorizationServer(authorizationServer -> {
                http.securityMatcher(new OrRequestMatcher(
                        authorizationServer.getEndpointsMatcher(),
                        PathPatternRequestMatcher.withDefaults().matcher(OAuthLoginController.LOGIN_PAGE)));
                authorizationServer.clientRegistrationEndpoint(registration -> registration
                        // MCP clients (Claude) register themselves anonymously; the converter constrains what they get
                        .openRegistrationAllowed(true)
                        .authenticationProviders(providers -> providers.forEach(provider -> {
                            if (provider instanceof OAuth2ClientRegistrationAuthenticationProvider registrationProvider) {
                                registrationProvider.setRegisteredClientConverter(registrationConverter);
                                // Default validators reject any requested scope; MCP clients often send one. Safe
                                // to accept because the converter overwrites scopes with TaskFlow's own.
                                registrationProvider.setAuthenticationValidator(
                                        OAuth2ClientRegistrationAuthenticationValidator.DEFAULT_REDIRECT_URI_VALIDATOR
                                                .andThen(OAuth2ClientRegistrationAuthenticationValidator.DEFAULT_JWK_SET_URI_VALIDATOR)
                                                .andThen(OAuth2ClientRegistrationAuthenticationValidator.SIMPLE_SCOPE_VALIDATOR));
                            }
                        })));
            })
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/oauth2/register").permitAll()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form.loginPage(OAuthLoginController.LOGIN_PAGE).permitAll());

        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain mcpSecurityFilterChain(HttpSecurity http, OAuthProperties oauthProperties) throws Exception {
        JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

        http
            .securityMatcher(OAuthProperties.MCP_PATH, OAuthProperties.MCP_PATH + "/**",
                    "/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
            .oauth2ResourceServer(resourceServer -> resourceServer
                // Principal is the user id (Long) so AuthUtils.getAuthenticatedUserId() works unchanged
                .jwt(jwt -> jwt.jwtAuthenticationConverter(token -> new UsernamePasswordAuthenticationToken(
                        Long.valueOf(token.getSubject()), token, scopes.convert(token))))
                // RFC 9728 metadata; the default entry point's 401 points clients here to discover sign-in
                .protectedResourceMetadata(metadata -> metadata.protectedResourceMetadataCustomizer(builder -> builder
                        .resource(oauthProperties.getResource())
                        .authorizationServer(oauthProperties.getIssuer())
                        .scope(McpClientRegistrationConverter.SCOPE_READ)
                        .scope(McpClientRegistrationConverter.SCOPE_WRITE)
                        .tlsClientCertificateBoundAccessTokens(false))));

        return http.build();
    }

    // JDBC-backed so client registrations and refresh tokens survive restarts/deploys
    @Bean
    public RegisteredClientRepository registeredClientRepository(JdbcOperations jdbcOperations) {
        return new JdbcRegisteredClientRepository(jdbcOperations);
    }

    @Bean
    public OAuth2AuthorizationService authorizationService(JdbcOperations jdbcOperations,
            RegisteredClientRepository registeredClientRepository) {
        return new JdbcOAuth2AuthorizationService(jdbcOperations, registeredClientRepository);
    }

    @Bean
    public OAuth2AuthorizationConsentService authorizationConsentService(JdbcOperations jdbcOperations,
            RegisteredClientRepository registeredClientRepository) {
        return new JdbcOAuth2AuthorizationConsentService(jdbcOperations, registeredClientRepository);
    }

    @Bean
    public AuthorizationServerSettings authorizationServerSettings(OAuthProperties oauthProperties) {
        return AuthorizationServerSettings.builder().issuer(oauthProperties.getIssuer()).build();
    }

    @Bean
    public RSAKey oauthSigningKey(OAuthProperties oauthProperties) throws Exception {
        RSAPrivateCrtKey privateKey = (RSAPrivateCrtKey) RsaKeyConverters.pkcs8().convert(
                new ByteArrayInputStream(oauthProperties.getJwkPrivateKey().getBytes(StandardCharsets.UTF_8)));
        RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(
                new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        return new RSAKey.Builder(publicKey)
                .privateKey(privateKey)
                .keyID(oauthProperties.getJwkKeyId())
                .build();
    }

    @Bean
    public JWKSource<SecurityContext> jwkSource(RSAKey oauthSigningKey) {
        return new ImmutableJWKSet<>(new JWKSet(oauthSigningKey));
    }

    @Bean
    public JwtDecoder jwtDecoder(RSAKey oauthSigningKey, OAuthProperties oauthProperties) throws Exception {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(oauthSigningKey.toRSAPublicKey()).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(oauthProperties.getIssuer()),
                new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
                        aud -> aud != null && aud.contains(oauthProperties.getResource()))));
        return decoder;
    }

    // shortcut: every access token is audience-bound to /mcp regardless of the requested "resource",
    // fine while /mcp is the only protected resource; honour RFC 8707 resource indicators if another is added
    @Bean
    public OAuth2TokenCustomizer<JwtEncodingContext> accessTokenAudienceCustomizer(OAuthProperties oauthProperties) {
        return context -> {
            if (OAuth2TokenType.ACCESS_TOKEN.equals(context.getTokenType())) {
                // Single string, not List.of(): claims are persisted by JdbcOAuth2AuthorizationService and its
                // Jackson allowlist can't read ImmutableCollections back (breaks the refresh grant)
                context.getClaims().claim(JwtClaimNames.AUD, oauthProperties.getResource());
            }
        };
    }
}
