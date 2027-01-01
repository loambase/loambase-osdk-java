package com.loambase.osdk.runtime;

import java.util.Objects;

/**
 * Result of comparing a generated SDK's expected ontology schema fingerprint against the live
 * workspace schema returned by {@code GET /api/v1/ontology/sdk/schema}.
 */
public final class SchemaVerificationResult {

    private final boolean matched;
    private final String expectedFingerprint;
    private final String actualFingerprint;
    private final String message;

    public SchemaVerificationResult(
            boolean matched,
            String expectedFingerprint,
            String actualFingerprint,
            String message) {
        this.matched = matched;
        this.expectedFingerprint = expectedFingerprint;
        this.actualFingerprint = actualFingerprint;
        this.message = message;
    }

    public boolean isMatched() {
        return matched;
    }

    public String getExpectedFingerprint() {
        return expectedFingerprint;
    }

    public String getActualFingerprint() {
        return actualFingerprint;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SchemaVerificationResult)) {
            return false;
        }
        SchemaVerificationResult that = (SchemaVerificationResult) o;
        return matched == that.matched
                && Objects.equals(expectedFingerprint, that.expectedFingerprint)
                && Objects.equals(actualFingerprint, that.actualFingerprint)
                && Objects.equals(message, that.message);
    }

    @Override
    public int hashCode() {
        return Objects.hash(Boolean.valueOf(matched), expectedFingerprint, actualFingerprint, message);
    }

    @Override
    public String toString() {
        return "SchemaVerificationResult{matched=" + matched
                + ", expectedFingerprint='" + expectedFingerprint + '\''
                + ", actualFingerprint='" + actualFingerprint + '\''
                + ", message='" + message + "'}";
    }
}
