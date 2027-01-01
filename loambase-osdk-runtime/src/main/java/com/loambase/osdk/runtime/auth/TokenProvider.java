package com.loambase.osdk.runtime.auth;

/**
 * Supplies Bearer access tokens for authenticating requests to LoamBase Foundry.
 */
public interface TokenProvider {

    /**
     * Returns a valid Bearer token (without the {@code "Bearer "} prefix).
     *
     * @return non-empty bearer token string
     */
    String getToken();

    /**
     * Invalidates any cached token so the next {@link #getToken()} call fetches a fresh token.
     */
    default void invalidate() {
        // No-op for static tokens
    }
}
