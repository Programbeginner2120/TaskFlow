package com.killeen.taskflow.config.oauth;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Data;

/**
 * Configuration properties for the OAuth 2.1 authorization server that protects the MCP endpoint.
 * Binds properties from application.yaml with prefix "app.oauth"
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.oauth")
public class OAuthProperties {

    public static final String MCP_PATH = "/mcp";

    /**
     * Public origin clients see (no trailing slash). Must match exactly or token/metadata validation fails.
     */
    private String issuer;

    /**
     * RSA private key (PKCS#8 PEM) used to sign access tokens. Must be stable across restarts.
     */
    private String jwkPrivateKey;

    private String jwkKeyId = "taskflow-1";

    /**
     * Exact redirect URIs dynamic client registration accepts, in addition to loopback (http://localhost etc.).
     */
    private List<String> allowedRedirectUris = new ArrayList<>();

    /**
     * The protected resource (RFC 8707/9728 identifier) and the only valid access token audience.
     */
    public String getResource() {
        return issuer + MCP_PATH;
    }
}
