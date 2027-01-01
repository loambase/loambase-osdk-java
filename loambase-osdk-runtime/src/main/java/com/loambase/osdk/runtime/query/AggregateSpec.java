package com.loambase.osdk.runtime.query;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable aggregation specification for {@code POST /api/v1/ontology/query}.
 */
public final class AggregateSpec {

    public enum Operator {
        SUM,
        COUNT,
        AVG,
        MIN,
        MAX,
        COUNT_DISTINCT,
        P50,
        P90,
        P95,
        STDDEV
    }

    private final String propertyApiName;
    private final String metricApiName;
    private final Operator operator;
    private final String alias;

    private AggregateSpec(String propertyApiName, String metricApiName, Operator operator, String alias) {
        this.propertyApiName = propertyApiName;
        this.metricApiName = metricApiName;
        this.operator = operator;
        this.alias = alias;
    }

    public static AggregateSpec of(String propertyApiName, Operator operator, String alias) {
        if (operator == null) {
            throw new IllegalArgumentException("operator must not be null");
        }
        return new AggregateSpec(propertyApiName, null, operator, alias);
    }

    public static AggregateSpec sum(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.SUM, alias);
    }

    public static AggregateSpec count(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.COUNT, alias);
    }

    public static AggregateSpec countAll(String alias) {
        return of(null, Operator.COUNT, alias);
    }

    public static AggregateSpec avg(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.AVG, alias);
    }

    public static AggregateSpec min(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.MIN, alias);
    }

    public static AggregateSpec max(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.MAX, alias);
    }

    public static AggregateSpec countDistinct(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.COUNT_DISTINCT, alias);
    }

    public static AggregateSpec p50(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.P50, alias);
    }

    public static AggregateSpec p90(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.P90, alias);
    }

    public static AggregateSpec p95(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.P95, alias);
    }

    public static AggregateSpec stddev(String propertyApiName, String alias) {
        return of(propertyApiName, Operator.STDDEV, alias);
    }

    public static AggregateSpec metric(String metricApiName, String alias) {
        if (metricApiName == null || metricApiName.trim().isEmpty()) {
            throw new IllegalArgumentException("metricApiName must not be null or empty");
        }
        return new AggregateSpec(null, metricApiName, null, alias != null ? alias : metricApiName);
    }

    public String getPropertyApiName() {
        return propertyApiName;
    }

    public String getMetricApiName() {
        return metricApiName;
    }

    public Operator getOperator() {
        return operator;
    }

    public String getAlias() {
        return alias;
    }

    public Map<String, Object> toWireMap() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (propertyApiName != null) {
            map.put("propertyApiName", propertyApiName);
        }
        if (metricApiName != null) {
            map.put("metricApiName", metricApiName);
        }
        if (operator != null) {
            map.put("operator", operator.name());
        }
        if (alias != null) {
            map.put("alias", alias);
        }
        return map;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AggregateSpec)) {
            return false;
        }
        AggregateSpec that = (AggregateSpec) o;
        return Objects.equals(propertyApiName, that.propertyApiName)
                && Objects.equals(metricApiName, that.metricApiName)
                && operator == that.operator
                && Objects.equals(alias, that.alias);
    }

    @Override
    public int hashCode() {
        return Objects.hash(propertyApiName, metricApiName, operator, alias);
    }
}
