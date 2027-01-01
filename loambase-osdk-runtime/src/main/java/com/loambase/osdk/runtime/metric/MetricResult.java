package com.loambase.osdk.runtime.metric;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable result of evaluating a BASE or DERIVED ontology metric.
 */
public final class MetricResult {

    private final Object value;
    private final List<Map<String, Object>> rows;
    private final Map<String, String> maskedProperties;
    private final List<String> warnings;
    private final ObjectMapper objectMapper;

    public MetricResult(
            Object value,
            List<Map<String, Object>> rows,
            Map<String, String> maskedProperties,
            List<String> warnings) {
        this(value, rows, maskedProperties, warnings, null);
    }

    public MetricResult(
            Object value,
            List<Map<String, Object>> rows,
            Map<String, String> maskedProperties,
            List<String> warnings,
            ObjectMapper objectMapper) {
        this.value = value;
        this.rows = rows == null
                ? Collections.<Map<String, Object>>emptyList()
                : Collections.unmodifiableList(new ArrayList<Map<String, Object>>(rows));
        this.maskedProperties = maskedProperties == null
                ? Collections.<String, String>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, String>(maskedProperties));
        this.warnings = warnings == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(warnings));
        this.objectMapper = objectMapper;
    }

    public Object getValue() {
        return value;
    }

    /**
     * Convenience accessor returning the scalar metric value as {@link BigDecimal}, or {@code null}
     * if the metric value is non-numeric or absent.
     */
    public BigDecimal getDecimalValue() {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return new BigDecimal(value.toString());
        }
        try {
            return new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Convenience accessor returning the scalar metric value as {@link Double}, or {@code null}
     * if the metric value is non-numeric or absent.
     */
    public Double getDoubleValue() {
        BigDecimal bd = getDecimalValue();
        return bd == null ? null : Double.valueOf(bd.doubleValue());
    }

    public List<Map<String, Object>> getRows() {
        return rows;
    }

    /**
     * Converts each row in {@link #getRows()} into a strongly-typed Java POJO or record using
     * the client's {@link ObjectMapper}.
     */
    @SuppressWarnings("unchecked")
    public <R> List<R> getRowsAs(Class<R> rowType) {
        if (rowType == null) {
            throw new IllegalArgumentException("rowType must not be null");
        }
        if (rows.isEmpty()) {
            return Collections.emptyList();
        }
        ObjectMapper mapper = objectMapper != null ? objectMapper : LoambaseClient.createDefaultObjectMapper();
        List<R> converted = new ArrayList<R>(rows.size());
        for (Map<String, Object> row : rows) {
            if (row == null) {
                converted.add(null);
            } else if (Map.class.equals(rowType) || Object.class.equals(rowType)) {
                converted.add((R) row);
            } else {
                converted.add(mapper.convertValue(row, rowType));
            }
        }
        return Collections.unmodifiableList(converted);
    }

    public Map<String, String> getMaskedProperties() {
        return maskedProperties;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    @Override
    public String toString() {
        return "MetricResult{value=" + value + ", rows=" + rows.size() + "}";
    }
}
