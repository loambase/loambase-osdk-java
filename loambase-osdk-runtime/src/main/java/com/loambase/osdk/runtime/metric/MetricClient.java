package com.loambase.osdk.runtime.metric;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.query.AggregateSpec;
import com.loambase.osdk.runtime.query.FilterExpr;
import com.loambase.osdk.runtime.query.PageResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Evaluates Ontology Metrics:
 * <ul>
 *   <li>{@code BASE} metrics via {@code POST /api/v1/ontology/query} aggregations</li>
 *   <li>{@code DERIVED} metrics via {@code POST /api/v1/view-runtime/dashboard/query}</li>
 * </ul>
 */
public final class MetricClient {

    private final LoambaseClient client;

    public MetricClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    public MetricResult evaluate(MetricQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("query must not be null");
        }
        boolean isDerived = query.getPropertyApiName() == null
                && query.getMetricType() != null
                && "DERIVED".equalsIgnoreCase(query.getMetricType().trim());
        if (isDerived) {
            return evaluateViaDashboardEngine(query);
        }

        AggregateSpec spec = query.getPropertyApiName() != null
                ? AggregateSpec.of(
                        query.getPropertyApiName(),
                        query.getOperator() != null ? query.getOperator() : AggregateSpec.Operator.COUNT,
                        query.getAlias() != null ? query.getAlias() : query.getPropertyApiName())
                : AggregateSpec.metric(query.getMetricApiName(), query.getAlias());

        try {
            PageResult<Map<String, Object>> aggPage = client.rawObjectSet(query.getObjectName())
                    .where(query.getFilter())
                    .aggregate(Collections.singletonList(spec), query.getGroupBy());
            List<Map<String, Object>> rows = aggPage.getRecords();
            Object value = extractValue(rows, query.getAlias(), query.getMetricApiName());
            return new MetricResult(
                    value,
                    rows,
                    aggPage.getMaskedProperties(),
                    aggPage.getWarnings(),
                    client.getObjectMapper());
        } catch (LoambaseException ex) {
            String msg = ex.getMessage() != null ? ex.getMessage().toLowerCase(Locale.ROOT) : "";
            if (query.getPropertyApiName() == null
                    && (msg.contains("derived") || msg.contains("expression") || msg.contains("composite"))) {
                return evaluateViaDashboardEngine(query);
            }
            throw ex;
        }
    }

    public MetricResult evaluateBase(
            String objectName,
            String metricApiName,
            FilterExpr filter,
            List<String> groupBy) {
        return evaluate(MetricQuery.builder()
                .objectName(objectName)
                .metricApiName(metricApiName)
                .metricType("BASE")
                .filter(filter)
                .groupBy(groupBy)
                .build());
    }

    public MetricResult evaluateDerived(
            String objectName,
            String metricApiName,
            FilterExpr filter,
            List<String> groupBy) {
        return evaluate(MetricQuery.builder()
                .objectName(objectName)
                .metricApiName(metricApiName)
                .metricType("DERIVED")
                .filter(filter)
                .groupBy(groupBy)
                .build());
    }

    public MetricResult evaluateProperty(
            String objectName,
            String propertyApiName,
            AggregateSpec.Operator operator,
            FilterExpr filter,
            List<String> groupBy) {
        String alias = operator.name().toLowerCase(Locale.ROOT) + "_" + propertyApiName;
        return evaluate(MetricQuery.builder()
                .objectName(objectName)
                .propertyApiName(propertyApiName)
                .operator(operator)
                .alias(alias)
                .filter(filter)
                .groupBy(groupBy)
                .build());
    }

    private MetricResult evaluateViaDashboardEngine(MetricQuery query) {
        Map<String, Object> metricQuery = new LinkedHashMap<String, Object>();
        metricQuery.put("objectName", query.getObjectName());
        metricQuery.put("metricApiName", query.getMetricApiName());
        if (!query.getGroupBy().isEmpty()) {
            metricQuery.put("groupBy", query.getGroupBy());
        }
        if (query.getFilter() != null) {
            metricQuery.put("filters", query.getFilter().toDashboardFilters());
        }
        if (!query.getTimeRange().isEmpty()) {
            metricQuery.put("timeRange", query.getTimeRange());
        }

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("metricQueries", Collections.singletonMap("m", metricQuery));

        JsonNode data = client.postJson("/api/v1/view-runtime/dashboard/query", body);
        if (data != null && data.has("errors") && data.get("errors").isObject() && data.get("errors").size() > 0) {
            String errMsg = data.get("errors").has("m")
                    ? data.get("errors").get("m").asText()
                    : data.get("errors").toString();
            throw new LoambaseException("Derived metric evaluation failed: " + errMsg, 400, "METRIC_EVALUATION_ERROR", null, null, data.toString());
        }

        JsonNode resultsNode = data != null ? data.get("results") : null;
        JsonNode bucket = resultsNode != null ? resultsNode.get("m") : null;
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (bucket != null && bucket.has("rows") && bucket.get("rows").isArray()) {
            for (JsonNode rowNode : bucket.get("rows")) {
                rows.add(client.getObjectMapper().convertValue(rowNode, new TypeReference<Map<String, Object>>() {}));
            }
        }
        Object bucketValue = (bucket != null && bucket.has("value") && !bucket.get("value").isNull())
                ? client.getObjectMapper().convertValue(bucket.get("value"), Object.class)
                : null;
        Object value = extractValue(rows, query.getAlias(), query.getMetricApiName());
        if (value == null) {
            value = bucketValue;
        }
        return new MetricResult(
                value,
                rows,
                Collections.<String, String>emptyMap(),
                Collections.<String>emptyList(),
                client.getObjectMapper());
    }

    private static Object extractValue(List<Map<String, Object>> rows, String alias, String metricApiName) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        Map<String, Object> first = rows.get(0);
        if (alias != null && first.containsKey(alias)) {
            return first.get(alias);
        }
        if (metricApiName != null && first.containsKey(metricApiName)) {
            return first.get(metricApiName);
        }
        if (first.containsKey("value")) {
            return first.get("value");
        }
        return null;
    }
}
