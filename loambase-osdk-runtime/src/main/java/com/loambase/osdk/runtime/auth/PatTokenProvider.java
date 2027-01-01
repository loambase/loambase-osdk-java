package com.loambase.osdk.runtime.auth;

/**
 * Static Personal Access Token (PAT) implementation of {@link TokenProvider}.
 */
public final class PatTokenProvider implements TokenProvider {

    private final String token;

    public PatTokenProvider(String token) {
        if (token == null || token.trim().isEmpty()) {
            throw new IllegalArgumentException("PAT token must not be null or empty");
        }
        this.token = token.trim();
    }

    @Override
    public String getToken() {
        return token;
    }
}
