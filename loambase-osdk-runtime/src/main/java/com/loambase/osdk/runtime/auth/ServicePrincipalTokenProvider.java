package com.loambase.osdk.runtime.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.http.HttpResponse;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.http.HttpUrlConnectionTransport;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Thread-safe OAuth2 {@code client_credentials} {@link TokenProvider} with automatic caching
 * and proactive pre-expiry refresh.
 */
public final class ServicePrincipalTokenProvider implements TokenProvider {

    public static final long DEFAULT_REFRESH_MARGIN_SECONDS = 60L;

    private final String tokenEndpoint;
    private final String clientId;
    private final String clientSecret;
    private final String scope;
    private final String tenantId;
    private final long refreshMarginSeconds;
    private final boolean formEncoded;
    private final HttpTransport transport;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    private final Object lock = new Object();
    private volatile CachedToken cached;

    private ServicePrincipalTokenProvider(Builder builder) {
        if (builder.tokenEndpoint == null || builder.tokenEndpoint.trim().isEmpty()) {
            throw new IllegalArgumentException("tokenEndpoint must not be null or empty");
        }
        if (builder.clientId == null || builder.clientId.trim().isEmpty()) {
            throw new IllegalArgumentException("clientId must not be null or empty");
        }
        if (builder.clientSecret == null || builder.clientSecret.trim().isEmpty()) {
            throw new IllegalArgumentException("clientSecret must not be null or empty");
        }
        this.tokenEndpoint = builder.tokenEndpoint.trim();
        this.clientId = builder.clientId.trim();
        this.clientSecret = builder.clientSecret;
        this.scope = builder.scope;
        this.tenantId = (builder.tenantId != null && !builder.tenantId.trim().isEmpty())
                ? builder.tenantId.trim()
                : null;
        this.refreshMarginSeconds = builder.refreshMarginSeconds;
        this.formEncoded = builder.formEncoded;
        this.transport = builder.transport != null ? builder.transport : new HttpUrlConnectionTransport();
        this.objectMapper = builder.objectMapper != null ? builder.objectMapper : new ObjectMapper();
        this.clock = builder.clock != null ? builder.clock : Clock.systemUTC();
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getTokenEndpoint() {
        return tokenEndpoint;
    }

    public String getTenantId() {
        return tenantId;
    }

    public boolean isFormEncoded() {
        return formEncoded;
    }

    @Override
    public String getToken() {
        long nowMillis = clock.millis();
        CachedToken current = this.cached;
        if (current != null && !current.isExpiredAt(nowMillis)) {
            return current.accessToken;
        }
        synchronized (lock) {
            nowMillis = clock.millis();
            current = this.cached;
            if (current != null && !current.isExpiredAt(nowMillis)) {
                return current.accessToken;
            }
            CachedToken refreshed = fetchToken(nowMillis);
            this.cached = refreshed;
            return refreshed.accessToken;
        }
    }

    @Override
    public void invalidate() {
        synchronized (lock) {
            this.cached = null;
        }
    }

    private CachedToken fetchToken(long nowMillis) {
        try {
            Map<String, String> headers = new LinkedHashMap<String, String>();
            headers.put("Accept", "application/json");
            if (tenantId != null && !tenantId.isEmpty()) {
                headers.put("X-Tenant-Id", tenantId);
            }
            String body;
            if (formEncoded) {
                headers.put("Content-Type", "application/x-www-form-urlencoded");
                StringBuilder form = new StringBuilder();
                form.append("grant_type=client_credentials");
                form.append("&client_id=").append(urlEncode(clientId));
                form.append("&client_secret=").append(urlEncode(clientSecret));
                if (scope != null && !scope.trim().isEmpty()) {
                    form.append("&scope=").append(urlEncode(scope.trim()));
                }
                body = form.toString();
            } else {
                headers.put("Content-Type", "application/json");
                Map<String, Object> payload = new LinkedHashMap<String, Object>();
                payload.put("grant_type", "client_credentials");
                payload.put("client_id", clientId);
                payload.put("client_secret", clientSecret);
                if (scope != null && !scope.trim().isEmpty()) {
                    payload.put("scope", scope.trim());
                }
                body = objectMapper.writeValueAsString(payload);
            }

            HttpResponse response = transport.execute("POST", tokenEndpoint, headers, body);
            if (!response.isSuccessful()) {
                throw new LoambaseException(
                        "Failed to obtain OAuth2 service principal token (HTTP " + response.getStatusCode() + ")",
                        response.getStatusCode(),
                        "OAUTH_TOKEN_ERROR",
                        null,
                        null,
                        response.getBody());
            }

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode tokenNode = root.has("data") && root.get("data").isObject() ? root.get("data") : root;
            String accessToken = textValue(tokenNode, "access_token");
            if (accessToken == null || accessToken.trim().isEmpty()) {
                accessToken = textValue(tokenNode, "accessToken");
            }
            if (accessToken == null || accessToken.trim().isEmpty()) {
                throw new LoambaseException(
                        "OAuth2 token response missing access_token",
                        response.getStatusCode(),
                        "OAUTH_TOKEN_INVALID",
                        null,
                        null,
                        response.getBody());
            }

            long expiresIn = 3600L;
            if (tokenNode.has("expires_in") && tokenNode.get("expires_in").isNumber()) {
                expiresIn = tokenNode.get("expires_in").asLong();
            } else if (tokenNode.has("expiresIn") && tokenNode.get("expiresIn").isNumber()) {
                expiresIn = tokenNode.get("expiresIn").asLong();
            }

            long effectiveTtlSeconds = Math.max(1L, expiresIn - refreshMarginSeconds);
            long refreshAtMillis = nowMillis + effectiveTtlSeconds * 1000L;
            return new CachedToken(accessToken.trim(), refreshAtMillis);
        } catch (LoambaseException e) {
            throw e;
        } catch (IOException e) {
            throw new LoambaseException("I/O error while fetching OAuth2 service principal token", 0, "OAUTH_IO_ERROR", e);
        }
    }

    private static String textValue(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        return node.get(field).asText();
    }

    private static String urlEncode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 encoding not available", e);
        }
    }

    private static final class CachedToken {
        final String accessToken;
        final long refreshAtMillis;

        CachedToken(String accessToken, long refreshAtMillis) {
            this.accessToken = accessToken;
            this.refreshAtMillis = refreshAtMillis;
        }

        boolean isExpiredAt(long nowMillis) {
            return nowMillis >= refreshAtMillis;
        }
    }

    public static final class Builder {
        private String tokenEndpoint;
        private String clientId;
        private String clientSecret;
        private String scope;
        private String tenantId;
        private long refreshMarginSeconds = DEFAULT_REFRESH_MARGIN_SECONDS;
        private boolean formEncoded = true;
        private HttpTransport transport;
        private ObjectMapper objectMapper;
        private Clock clock;

        public Builder tokenEndpoint(String tokenEndpoint) {
            this.tokenEndpoint = tokenEndpoint;
            return this;
        }

        public Builder clientId(String clientId) {
            this.clientId = clientId;
            return this;
        }

        public Builder clientSecret(String clientSecret) {
            this.clientSecret = clientSecret;
            return this;
        }

        public Builder scope(String scope) {
            this.scope = scope;
            return this;
        }

        public Builder tenantId(String tenantId) {
            this.tenantId = tenantId;
            return this;
        }

        public Builder refreshMarginSeconds(long refreshMarginSeconds) {
            if (refreshMarginSeconds < 0) {
                throw new IllegalArgumentException("refreshMarginSeconds must be >= 0");
            }
            this.refreshMarginSeconds = refreshMarginSeconds;
            return this;
        }

        public Builder formEncoded(boolean formEncoded) {
            this.formEncoded = formEncoded;
            return this;
        }

        public Builder transport(HttpTransport transport) {
            this.transport = transport;
            return this;
        }

        public Builder objectMapper(ObjectMapper objectMapper) {
            this.objectMapper = objectMapper;
            return this;
        }

        public Builder clock(Clock clock) {
            this.clock = clock;
            return this;
        }

        public ServicePrincipalTokenProvider build() {
            return new ServicePrincipalTokenProvider(this);
        }
    }
}
