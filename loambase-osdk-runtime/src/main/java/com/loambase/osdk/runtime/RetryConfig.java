package com.loambase.osdk.runtime;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Immutable retry policy configuration for safe read-only and idempotent LoamBase API requests.
 */
public final class RetryConfig {

    public static final int DEFAULT_MAX_RETRIES = 2;
    public static final long DEFAULT_BASE_DELAY_MS = 250L;
    public static final long DEFAULT_MAX_DELAY_MS = 5000L;
    public static final boolean DEFAULT_JITTER = true;

    private final int maxRetries;
    private final long baseDelayMs;
    private final long maxDelayMs;
    private final boolean jitter;

    private RetryConfig(Builder builder) {
        if (builder.maxRetries < 0) {
            throw new IllegalArgumentException("maxRetries must be >= 0");
        }
        if (builder.baseDelayMs < 0) {
            throw new IllegalArgumentException("baseDelayMs must be >= 0");
        }
        if (builder.maxDelayMs < 0) {
            throw new IllegalArgumentException("maxDelayMs must be >= 0");
        }
        this.maxRetries = builder.maxRetries;
        this.baseDelayMs = builder.baseDelayMs;
        this.maxDelayMs = builder.maxDelayMs;
        this.jitter = builder.jitter;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Returns the default retry configuration ({@code maxRetries=2, baseDelayMs=250, maxDelayMs=5000, jitter=true}).
     */
    public static RetryConfig defaults() {
        return builder().build();
    }

    /**
     * Returns a configuration with retries completely disabled ({@code maxRetries=0}).
     */
    public static RetryConfig disabled() {
        return builder().maxRetries(0).build();
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public long getBaseDelayMs() {
        return baseDelayMs;
    }

    public long getMaxDelayMs() {
        return maxDelayMs;
    }

    public boolean isJitter() {
        return jitter;
    }

    /**
     * Computes backoff delay in milliseconds for a 1-based retry attempt, honoring an optional
     * parsed {@code Retry-After} delay when supplied.
     */
    public long computeDelayMs(int retryAttempt, Long retryAfterMs) {
        if (retryAfterMs != null && retryAfterMs.longValue() >= 0L) {
            long delay = retryAfterMs.longValue();
            if (maxDelayMs > 0L) {
                return Math.min(delay, maxDelayMs);
            }
            return delay;
        }
        if (baseDelayMs <= 0L) {
            return 0L;
        }
        int shift = Math.min(Math.max(0, retryAttempt - 1), 30);
        long multiplier = 1L << shift;
        long exp = (baseDelayMs > Long.MAX_VALUE / multiplier) ? Long.MAX_VALUE : baseDelayMs * multiplier;
        long capped = maxDelayMs > 0L ? Math.min(exp, maxDelayMs) : exp;
        if (!jitter || capped <= 1L) {
            return capped;
        }
        long half = capped / 2L;
        long span = capped - half;
        return half + (span > 0L ? ThreadLocalRandom.current().nextLong(span + 1L) : 0L);
    }

    /**
     * Parses a standard HTTP {@code Retry-After} header (integer delta-seconds or RFC-1123 HTTP-date)
     * into milliseconds, or returns {@code null} if absent or unparseable.
     */
    public static Long parseRetryAfterMs(String retryAfterHeader) {
        if (retryAfterHeader == null) {
            return null;
        }
        String trimmed = retryAfterHeader.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            long seconds = Long.parseLong(trimmed);
            return Long.valueOf(Math.max(0L, seconds * 1000L));
        } catch (NumberFormatException ignored) {
            // Fall through to RFC-1123 HTTP-date parsing
        }
        try {
            ZonedDateTime target = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME);
            long deltaMs = target.toInstant().toEpochMilli() - Instant.now().toEpochMilli();
            return Long.valueOf(Math.max(0L, deltaMs));
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RetryConfig)) {
            return false;
        }
        RetryConfig that = (RetryConfig) o;
        return maxRetries == that.maxRetries
                && baseDelayMs == that.baseDelayMs
                && maxDelayMs == that.maxDelayMs
                && jitter == that.jitter;
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                Integer.valueOf(maxRetries),
                Long.valueOf(baseDelayMs),
                Long.valueOf(maxDelayMs),
                Boolean.valueOf(jitter));
    }

    @Override
    public String toString() {
        return "RetryConfig{maxRetries=" + maxRetries
                + ", baseDelayMs=" + baseDelayMs
                + ", maxDelayMs=" + maxDelayMs
                + ", jitter=" + jitter + "}";
    }

    public static final class Builder {
        private int maxRetries = DEFAULT_MAX_RETRIES;
        private long baseDelayMs = DEFAULT_BASE_DELAY_MS;
        private long maxDelayMs = DEFAULT_MAX_DELAY_MS;
        private boolean jitter = DEFAULT_JITTER;

        public Builder maxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
            return this;
        }

        public Builder baseDelayMs(long baseDelayMs) {
            this.baseDelayMs = baseDelayMs;
            return this;
        }

        public Builder maxDelayMs(long maxDelayMs) {
            this.maxDelayMs = maxDelayMs;
            return this;
        }

        public Builder jitter(boolean jitter) {
            this.jitter = jitter;
            return this;
        }

        public RetryConfig build() {
            return new RetryConfig(this);
        }
    }
}
