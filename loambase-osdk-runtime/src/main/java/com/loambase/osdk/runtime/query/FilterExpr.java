package com.loambase.osdk.runtime.query;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable JDK 8 compatible Filter AST that serializes to the LoamBase backend wire format:
 *
 * <pre>{@code
 * {
 *   "logicOperator": "AND",
 *   "conditions": [
 *     { "propertyApiName": "status", "operator": "EQUALS", "value": "RUNNING" },
 *     { "propertyApiName": "oee_pct", "operator": "GREATER_OR_EQUALS", "value": 80 }
 *   ]
 * }
 * }</pre>
 */
public final class FilterExpr {

    public enum LogicOperator {
        AND,
        OR,
        NOT
    }

    public enum Operator {
        EQUALS,
        NOT_EQUALS,
        GREATER_THAN,
        GREATER_OR_EQUALS,
        LESS_THAN,
        LESS_OR_EQUALS,
        IN,
        NOT_IN,
        CONTAINS,
        STARTS_WITH,
        ENDS_WITH,
        IS_NULL,
        IS_NOT_NULL,
        LIKE,
        ILIKE,
        IS_EMPTY,
        IS_NOT_EMPTY,
        GEO_WITHIN_DISTANCE,
        GEO_BBOX,
        GEO_CONTAINS_POINT,
        GEO_INTERSECTS,
        TS_AGG_COMPARE,
        TS_LATEST_EQ,
        TS_ANY_MATCH,
        TS_MATCH_COUNT,
        TS_HAS_DATA,
        TS_NO_DATA
    }

    private final boolean group;
    private final LogicOperator logicOperator;
    private final List<FilterExpr> conditions;
    private final String propertyApiName;
    private final Operator operator;
    private final Object value;

    private FilterExpr(LogicOperator logicOperator, List<FilterExpr> conditions) {
        if (logicOperator == null) {
            throw new IllegalArgumentException("logicOperator must not be null");
        }
        if (conditions == null || conditions.isEmpty()) {
            throw new IllegalArgumentException("conditions must not be empty");
        }
        List<FilterExpr> copy = new ArrayList<FilterExpr>(conditions.size());
        for (FilterExpr c : conditions) {
            if (c != null) {
                copy.add(c);
            }
        }
        if (copy.isEmpty()) {
            throw new IllegalArgumentException("conditions must contain at least one non-null FilterExpr");
        }
        this.group = true;
        this.logicOperator = logicOperator;
        this.conditions = Collections.unmodifiableList(copy);
        this.propertyApiName = null;
        this.operator = null;
        this.value = null;
    }

    private FilterExpr(String propertyApiName, Operator operator, Object value) {
        if (propertyApiName == null || propertyApiName.trim().isEmpty()) {
            throw new IllegalArgumentException("propertyApiName must not be null or empty");
        }
        if (operator == null) {
            throw new IllegalArgumentException("operator must not be null");
        }
        this.group = false;
        this.logicOperator = null;
        this.conditions = Collections.emptyList();
        this.propertyApiName = propertyApiName;
        this.operator = operator;
        this.value = value;
    }

    public static FilterExpr eq(String propertyApiName, Object value) {
        return new FilterExpr(propertyApiName, Operator.EQUALS, value);
    }

    public static FilterExpr ne(String propertyApiName, Object value) {
        return new FilterExpr(propertyApiName, Operator.NOT_EQUALS, value);
    }

    public static FilterExpr gt(String propertyApiName, Object value) {
        return new FilterExpr(propertyApiName, Operator.GREATER_THAN, value);
    }

    public static FilterExpr gte(String propertyApiName, Object value) {
        return new FilterExpr(propertyApiName, Operator.GREATER_OR_EQUALS, value);
    }

    public static FilterExpr lt(String propertyApiName, Object value) {
        return new FilterExpr(propertyApiName, Operator.LESS_THAN, value);
    }

    public static FilterExpr lte(String propertyApiName, Object value) {
        return new FilterExpr(propertyApiName, Operator.LESS_OR_EQUALS, value);
    }

    public static FilterExpr in(String propertyApiName, Collection<?> values) {
        List<Object> copy = values == null
                ? Collections.<Object>emptyList()
                : Collections.unmodifiableList(new ArrayList<Object>(values));
        return new FilterExpr(propertyApiName, Operator.IN, copy);
    }

    public static FilterExpr in(String propertyApiName, Object... values) {
        return in(propertyApiName, values == null ? Collections.emptyList() : Arrays.asList(values));
    }

    public static FilterExpr nin(String propertyApiName, Collection<?> values) {
        List<Object> copy = values == null
                ? Collections.<Object>emptyList()
                : Collections.unmodifiableList(new ArrayList<Object>(values));
        return new FilterExpr(propertyApiName, Operator.NOT_IN, copy);
    }

    public static FilterExpr nin(String propertyApiName, Object... values) {
        return nin(propertyApiName, values == null ? Collections.emptyList() : Arrays.asList(values));
    }

    public static FilterExpr contains(String propertyApiName, String value) {
        return new FilterExpr(propertyApiName, Operator.CONTAINS, value);
    }

    public static FilterExpr startsWith(String propertyApiName, String value) {
        return new FilterExpr(propertyApiName, Operator.STARTS_WITH, value);
    }

    public static FilterExpr endsWith(String propertyApiName, String value) {
        return new FilterExpr(propertyApiName, Operator.ENDS_WITH, value);
    }

    public static FilterExpr isNull(String propertyApiName) {
        return new FilterExpr(propertyApiName, Operator.IS_NULL, null);
    }

    public static FilterExpr isNotNull(String propertyApiName) {
        return new FilterExpr(propertyApiName, Operator.IS_NOT_NULL, null);
    }

    public static FilterExpr like(String propertyApiName, String pattern) {
        return new FilterExpr(propertyApiName, Operator.LIKE, pattern);
    }

    public static FilterExpr ilike(String propertyApiName, String pattern) {
        return new FilterExpr(propertyApiName, Operator.ILIKE, pattern);
    }

    public static FilterExpr isEmpty(String propertyApiName) {
        return new FilterExpr(propertyApiName, Operator.IS_EMPTY, null);
    }

    public static FilterExpr isNotEmpty(String propertyApiName) {
        return new FilterExpr(propertyApiName, Operator.IS_NOT_EMPTY, null);
    }

    public static FilterExpr geoWithinDistance(
            String propertyApiName, double centerLat, double centerLon, double radiusMeters) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("centerLat", Double.valueOf(centerLat));
        payload.put("centerLon", Double.valueOf(centerLon));
        payload.put("radiusMeters", Double.valueOf(radiusMeters));
        return new FilterExpr(
                propertyApiName, Operator.GEO_WITHIN_DISTANCE, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr geoBbox(
            String propertyApiName, double minLon, double minLat, double maxLon, double maxLat) {
        List<Double> bbox = Collections.unmodifiableList(Arrays.asList(
                Double.valueOf(minLon),
                Double.valueOf(minLat),
                Double.valueOf(maxLon),
                Double.valueOf(maxLat)));
        return new FilterExpr(propertyApiName, Operator.GEO_BBOX, bbox);
    }

    public static FilterExpr geoContainsPoint(String propertyApiName, double pointLat, double pointLon) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("pointLat", Double.valueOf(pointLat));
        payload.put("pointLon", Double.valueOf(pointLon));
        return new FilterExpr(
                propertyApiName, Operator.GEO_CONTAINS_POINT, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr geoIntersects(String propertyApiName, Map<String, Object> geometry) {
        if (geometry == null) {
            throw new IllegalArgumentException("geometry must not be null");
        }
        Map<String, Object> copy = Collections.unmodifiableMap(new LinkedHashMap<String, Object>(geometry));
        return new FilterExpr(propertyApiName, Operator.GEO_INTERSECTS, copy);
    }

    public static FilterExpr tsAggCompare(
            String propertyApiName, String agg, String compareOp, double threshold) {
        return tsAggCompare(propertyApiName, agg, compareOp, threshold, null);
    }

    public static FilterExpr tsAggCompare(
            String propertyApiName,
            String agg,
            String compareOp,
            double threshold,
            Map<String, Object> window) {
        if (agg == null || agg.trim().isEmpty()) {
            throw new IllegalArgumentException("agg must not be null or empty");
        }
        if (compareOp == null || compareOp.trim().isEmpty()) {
            throw new IllegalArgumentException("compareOp must not be null or empty");
        }
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("agg", agg);
        payload.put("op", compareOp);
        payload.put("threshold", Double.valueOf(threshold));
        if (window != null) {
            payload.put("window", Collections.unmodifiableMap(new LinkedHashMap<String, Object>(window)));
        }
        return new FilterExpr(
                propertyApiName, Operator.TS_AGG_COMPARE, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr tsLatestEq(String propertyApiName, Object value) {
        return tsLatestEq(propertyApiName, value, null);
    }

    public static FilterExpr tsLatestEq(String propertyApiName, Object value, Map<String, Object> window) {
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("value", value);
        if (window != null) {
            payload.put("window", Collections.unmodifiableMap(new LinkedHashMap<String, Object>(window)));
        }
        return new FilterExpr(
                propertyApiName, Operator.TS_LATEST_EQ, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr tsAnyMatch(String propertyApiName, Collection<?> values) {
        return tsAnyMatch(propertyApiName, values, null);
    }

    public static FilterExpr tsAnyMatch(
            String propertyApiName, Collection<?> values, Map<String, Object> window) {
        List<Object> copy = values == null
                ? Collections.<Object>emptyList()
                : Collections.unmodifiableList(new ArrayList<Object>(values));
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("values", copy);
        if (window != null) {
            payload.put("window", Collections.unmodifiableMap(new LinkedHashMap<String, Object>(window)));
        }
        return new FilterExpr(
                propertyApiName, Operator.TS_ANY_MATCH, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr tsMatchCount(String propertyApiName, Collection<?> values, long minCount) {
        return tsMatchCount(propertyApiName, values, minCount, null);
    }

    public static FilterExpr tsMatchCount(
            String propertyApiName, Collection<?> values, long minCount, Map<String, Object> window) {
        List<Object> copy = values == null
                ? Collections.<Object>emptyList()
                : Collections.unmodifiableList(new ArrayList<Object>(values));
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("values", copy);
        payload.put("minCount", Long.valueOf(minCount));
        if (window != null) {
            payload.put("window", Collections.unmodifiableMap(new LinkedHashMap<String, Object>(window)));
        }
        return new FilterExpr(
                propertyApiName, Operator.TS_MATCH_COUNT, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr tsHasData(String propertyApiName) {
        return tsHasData(propertyApiName, null);
    }

    public static FilterExpr tsHasData(String propertyApiName, Map<String, Object> window) {
        if (window == null) {
            return new FilterExpr(propertyApiName, Operator.TS_HAS_DATA, null);
        }
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("window", Collections.unmodifiableMap(new LinkedHashMap<String, Object>(window)));
        return new FilterExpr(
                propertyApiName, Operator.TS_HAS_DATA, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr tsNoData(String propertyApiName) {
        return tsNoData(propertyApiName, null);
    }

    public static FilterExpr tsNoData(String propertyApiName, Map<String, Object> window) {
        if (window == null) {
            return new FilterExpr(propertyApiName, Operator.TS_NO_DATA, null);
        }
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("window", Collections.unmodifiableMap(new LinkedHashMap<String, Object>(window)));
        return new FilterExpr(
                propertyApiName, Operator.TS_NO_DATA, Collections.unmodifiableMap(payload));
    }

    public static FilterExpr and(FilterExpr... conditions) {
        return new FilterExpr(LogicOperator.AND, Arrays.asList(conditions));
    }

    public static FilterExpr and(List<FilterExpr> conditions) {
        return new FilterExpr(LogicOperator.AND, conditions);
    }

    public static FilterExpr or(FilterExpr... conditions) {
        return new FilterExpr(LogicOperator.OR, Arrays.asList(conditions));
    }

    public static FilterExpr or(List<FilterExpr> conditions) {
        return new FilterExpr(LogicOperator.OR, conditions);
    }

    public static FilterExpr not(FilterExpr condition) {
        if (condition == null) {
            throw new IllegalArgumentException("condition must not be null");
        }
        return new FilterExpr(LogicOperator.NOT, Collections.singletonList(condition));
    }

    public boolean isGroup() {
        return group;
    }

    public LogicOperator getLogicOperator() {
        return logicOperator;
    }

    public List<FilterExpr> getConditions() {
        return conditions;
    }

    public String getPropertyApiName() {
        return propertyApiName;
    }

    public Operator getOperator() {
        return operator;
    }

    public Object getValue() {
        return value;
    }

    /**
     * Serializes this node to the LoamBase wire map structure.
     */
    @JsonValue
    public Map<String, Object> toWireMap() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (group) {
            map.put("logicOperator", logicOperator.name());
            List<Map<String, Object>> children = new ArrayList<Map<String, Object>>(conditions.size());
            for (FilterExpr child : conditions) {
                children.add(child.toWireMap());
            }
            map.put("conditions", children);
        } else {
            map.put("propertyApiName", propertyApiName);
            map.put("operator", operator.name());
            if (!shouldOmitValue(operator, value)) {
                map.put("value", value);
            }
        }
        return map;
    }

    /**
     * Serializes this node as a root filter object, wrapping a bare leaf in an {@code AND} group.
     */
    public Map<String, Object> toRootWireMap() {
        if (group) {
            return toWireMap();
        }
        Map<String, Object> root = new LinkedHashMap<String, Object>();
        root.put("logicOperator", LogicOperator.AND.name());
        root.put("conditions", Collections.singletonList(toWireMap()));
        return root;
    }

    /**
     * Flattens leaf conditions for dashboard metric queries ({@code /api/v1/view-runtime/dashboard/query}).
     */
    public List<Map<String, Object>> toDashboardFilters() {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        collectDashboardLeaves(this, out);
        return out;
    }

    private static void collectDashboardLeaves(FilterExpr expr, List<Map<String, Object>> out) {
        if (expr.group) {
            for (FilterExpr child : expr.conditions) {
                collectDashboardLeaves(child, out);
            }
        } else {
            Map<String, Object> leaf = new LinkedHashMap<String, Object>();
            leaf.put("field", expr.propertyApiName);
            leaf.put("operator", expr.operator.name());
            if (!shouldOmitValue(expr.operator, expr.value)) {
                leaf.put("value", expr.value);
            }
            out.add(leaf);
        }
    }

    private static boolean shouldOmitValue(Operator operator, Object value) {
        if (operator == Operator.IS_NULL
                || operator == Operator.IS_NOT_NULL
                || operator == Operator.IS_EMPTY
                || operator == Operator.IS_NOT_EMPTY) {
            return true;
        }
        return (operator == Operator.TS_HAS_DATA || operator == Operator.TS_NO_DATA) && value == null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof FilterExpr)) {
            return false;
        }
        FilterExpr that = (FilterExpr) o;
        return group == that.group
                && logicOperator == that.logicOperator
                && Objects.equals(conditions, that.conditions)
                && Objects.equals(propertyApiName, that.propertyApiName)
                && operator == that.operator
                && Objects.equals(value, that.value);
    }

    @Override
    public int hashCode() {
        return Objects.hash(group, logicOperator, conditions, propertyApiName, operator, value);
    }

    @Override
    public String toString() {
        return toWireMap().toString();
    }
}
