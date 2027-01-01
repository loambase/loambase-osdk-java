package com.loambase.osdk.runtime.timeseries;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single observation point in a Time-Series Property (TSP) query response.
 */
public final class TimeSeriesPoint {

    private final String rawTimestamp;
    private final Instant timestamp;
    private final Object value;
    private final Map<String, Object> extra;

    public TimeSeriesPoint(String rawTimestamp, Object value, Map<String, Object> extra) {
        this.rawTimestamp = rawTimestamp;
        this.timestamp = parseInstantOrNull(rawTimestamp);
        this.value = value;
        this.extra = extra == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(extra));
    }

    private static Instant parseInstantOrNull(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            return Instant.parse(raw.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    public String getRawTimestamp() {
        return rawTimestamp;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public Object getValue() {
        return value;
    }

    public Double getNumericValue() {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return Double.valueOf(((Number) value).doubleValue());
        }
        try {
            return Double.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Convenience accessor returning the point value as {@link BigDecimal}, handling
     * {@link BigDecimal}, {@link Number}, and numeric {@link String} values, or {@code null}
     * safely when the value is absent or non-numeric.
     */
    public BigDecimal getDecimalValue() {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            try {
                return new BigDecimal(value.toString());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Convenience accessor returning the point value as {@link Double}, or {@code null}
     * safely when the value is absent or non-numeric.
     */
    public Double getDoubleValue() {
        BigDecimal bd = getDecimalValue();
        return bd == null ? null : Double.valueOf(bd.doubleValue());
    }

    public Map<String, Object> getExtra() {
        return extra;
    }

    @Override
    public String toString() {
        return "TimeSeriesPoint{timestamp='" + rawTimestamp + "', value=" + value + "}";
    }
}
