package com.loambase.osdk.spring;

import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.http.HttpUrlConnectionTransport;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for LoamBase OSDK ({@code loambase.osdk.*}).
 */
@ConfigurationProperties(prefix = "loambase.osdk")
public class LoambaseOsdkProperties {

    private boolean enabled = true;
    private String baseUrl;
    private String token;
    private String workspaceId;
    private String tenantId;
    private int connectTimeoutMs = HttpUrlConnectionTransport.DEFAULT_CONNECT_TIMEOUT_MS;
    private int readTimeoutMs = HttpUrlConnectionTransport.DEFAULT_READ_TIMEOUT_MS;
    private String remoteFunctionSecret;
    private final OAuth oauth = new OAuth();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    public void setWorkspaceId(String workspaceId) {
        this.workspaceId = workspaceId;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public int getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(int connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public int getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(int readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public String getRemoteFunctionSecret() {
        return remoteFunctionSecret;
    }

    public void setRemoteFunctionSecret(String remoteFunctionSecret) {
        this.remoteFunctionSecret = remoteFunctionSecret;
    }

    public OAuth getOauth() {
        return oauth;
    }

    /**
     * OAuth2 Service Principal ({@code client_credentials}) settings.
     */
    public static class OAuth {
        private String tokenEndpoint;
        private String clientId;
        private String clientSecret;
        private String scope;
        private String tenantId;
        private long refreshMarginSeconds = ServicePrincipalTokenProvider.DEFAULT_REFRESH_MARGIN_SECONDS;
        private boolean formEncoded = true;

        public String getTokenEndpoint() {
            return tokenEndpoint;
        }

        public void setTokenEndpoint(String tokenEndpoint) {
            this.tokenEndpoint = tokenEndpoint;
        }

        public String getClientId() {
            return clientId;
        }

        public void setClientId(String clientId) {
            this.clientId = clientId;
        }

        public String getClientSecret() {
            return clientSecret;
        }

        public void setClientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
        }

        public String getScope() {
            return scope;
        }

        public void setScope(String scope) {
            this.scope = scope;
        }

        public String getTenantId() {
            return tenantId;
        }

        public void setTenantId(String tenantId) {
            this.tenantId = tenantId;
        }

        public long getRefreshMarginSeconds() {
            return refreshMarginSeconds;
        }

        public void setRefreshMarginSeconds(long refreshMarginSeconds) {
            this.refreshMarginSeconds = refreshMarginSeconds;
        }

        public boolean isFormEncoded() {
            return formEncoded;
        }

        public void setFormEncoded(boolean formEncoded) {
            this.formEncoded = formEncoded;
        }

        public String resolveTokenEndpoint(String baseUrl) {
            if (tokenEndpoint != null && !tokenEndpoint.trim().isEmpty()) {
                return tokenEndpoint.trim();
            }
            if (baseUrl == null || baseUrl.trim().isEmpty()) {
                return null;
            }
            String normalized = baseUrl.trim();
            while (normalized.endsWith("/")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            return normalized + "/api/v1/iam/oauth/token";
        }

        public boolean isConfigured() {
            return clientId != null && !clientId.trim().isEmpty()
                    && clientSecret != null && !clientSecret.trim().isEmpty();
        }
    }
}
