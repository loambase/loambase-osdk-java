package com.loambase.osdk.runtime.query;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable paginated query result with Column-Level Security (CLS) masking metadata and warnings.
 *
 * @param <T> record element type
 */
public final class PageResult<T> {

    private final List<T> records;
    private final long total;
    private final Long exactTotal;
    private final boolean hasExactTotal;
    private final Boolean hasMore;
    private final String nextCursor;
    private final int current;
    private final int size;
    private final Map<String, String> maskedProperties;
    private final List<String> warnings;

    public PageResult(
            List<T> records,
            long total,
            int current,
            int size,
            Map<String, String> maskedProperties,
            List<String> warnings) {
        this(
                records,
                total >= 0L ? Long.valueOf(total) : null,
                total >= 0L,
                null,
                null,
                current,
                size,
                maskedProperties,
                warnings);
    }

    public PageResult(
            List<T> records,
            Long exactTotal,
            boolean hasExactTotal,
            Boolean hasMore,
            String nextCursor,
            int current,
            int size,
            Map<String, String> maskedProperties,
            List<String> warnings) {
        this.records = records == null
                ? Collections.<T>emptyList()
                : Collections.unmodifiableList(new ArrayList<T>(records));
        boolean known = hasExactTotal && exactTotal != null && exactTotal.longValue() >= 0L;
        this.hasExactTotal = known;
        this.exactTotal = known ? exactTotal : null;
        this.total = known ? exactTotal.longValue() : (long) this.records.size();
        this.hasMore = hasMore;
        this.nextCursor = (nextCursor != null && !nextCursor.isEmpty()) ? nextCursor : null;
        this.current = current;
        this.size = size;
        this.maskedProperties = maskedProperties == null
                ? Collections.<String, String>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, String>(maskedProperties));
        this.warnings = warnings == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(warnings));
    }

    public List<T> getRecords() {
        return records;
    }

    /**
     * Returns the exact match count when {@link #hasExactTotal()} is {@code true},
     * or falls back to {@code getRecords().size()} when the total is unknown (never {@code -1L}).
     */
    public long getTotal() {
        return total;
    }

    /**
     * Returns the exact match count from the server, or {@code null} when unknown.
     */
    public Long getExactTotal() {
        return exactTotal;
    }

    /**
     * Returns {@code true} iff {@link #getExactTotal()} is an exact non-negative count.
     */
    public boolean hasExactTotal() {
        return hasExactTotal;
    }

    /**
     * Alias for {@link #hasExactTotal()}.
     */
    public boolean isTotalKnown() {
        return hasExactTotal;
    }

    /**
     * Returns whether more pages follow ({@code Boolean.TRUE} / {@code Boolean.FALSE}),
     * or {@code null} if indeterminate (e.g. non-cursor full page with {@code countTotal=false}).
     */
    public Boolean getHasMore() {
        return hasMore;
    }

    /**
     * Returns the keyset cursor token for the next page, or {@code null} when absent.
     */
    public String getNextCursor() {
        return nextCursor;
    }

    public int getCurrent() {
        return current;
    }

    public int getSize() {
        return size;
    }

    public Map<String, String> getMaskedProperties() {
        return maskedProperties;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public boolean isMasked(String propertyApiName) {
        return propertyApiName != null && maskedProperties.containsKey(propertyApiName);
    }

    public String getMaskPolicy(String propertyApiName) {
        return propertyApiName == null ? null : maskedProperties.get(propertyApiName);
    }

    public boolean hasNextPage() {
        if (hasMore != null) {
            return hasMore.booleanValue();
        }
        if (nextCursor != null && !nextCursor.isEmpty()) {
            return true;
        }
        if (hasExactTotal) {
            return size > 0 && ((long) current * size) < total;
        }
        return size > 0 && records.size() >= size;
    }

    /**
     * Instance convenience helper that formats a potentially CLS-masked field value using this page's
     * {@link #getMaskedProperties()} metadata.
     */
    public String formatField(Object rawValue, String fieldApiName) {
        return formatMaskedValue(rawValue, fieldApiName, this.maskedProperties);
    }

    /**
     * Safely formats a potentially CLS-masked field value for display without throwing
     * formatting exceptions or producing {@code NaN}.
     *
     * @param rawValue   raw value returned by the API (may be {@code null}, {@code "***"}, {@code "sha256:..."}, or a scalar)
     * @param maskPolicy optional CLS policy from {@link #getMaskedProperties()} (e.g. {@code "MASK"}, {@code "HASH"}, {@code "REDACT"})
     * @return human-safe display string, never {@code null} and never {@code "NaN"}
     */
    public static String formatMaskedValue(Object rawValue, String maskPolicy) {
        boolean hasPolicy = maskPolicy != null && !maskPolicy.trim().isEmpty();
        if (rawValue == null) {
            if (!hasPolicy) {
                return "";
            }
            String upper = maskPolicy.trim().toUpperCase();
            if ("REDACT".equals(upper) || "DENY".equals(upper) || "NULL".equals(upper)) {
                return "[REDACTED]";
            }
            return "***";
        }

        if (rawValue instanceof Double && ((Double) rawValue).isNaN()) {
            return hasPolicy ? "***" : "-";
        }
        if (rawValue instanceof Float && ((Float) rawValue).isNaN()) {
            return hasPolicy ? "***" : "-";
        }

        String text = String.valueOf(rawValue);
        if ("NaN".equals(text)) {
            return hasPolicy ? "***" : "-";
        }
        if ("***".equals(text) || text.startsWith("sha256:")) {
            return text;
        }
        if (hasPolicy) {
            String upper = maskPolicy.trim().toUpperCase();
            if ("MASK".equals(upper)) {
                return "***";
            }
            if ("REDACT".equals(upper) || "DENY".equals(upper)) {
                return "[REDACTED]";
            }
        }
        return text;
    }

    /**
     * Convenience overload that resolves the CLS mask policy from a {@code maskedProperties} map.
     */
    public static String formatMaskedValue(
            Object rawValue,
            String propertyApiName,
            Map<String, String> maskedProperties) {
        String policy = (maskedProperties != null && propertyApiName != null)
                ? maskedProperties.get(propertyApiName)
                : null;
        return formatMaskedValue(rawValue, policy);
    }
}
