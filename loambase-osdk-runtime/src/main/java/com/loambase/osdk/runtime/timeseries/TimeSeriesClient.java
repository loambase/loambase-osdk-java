package com.loambase.osdk.runtime.timeseries;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Client for querying Time-Series Properties (TSP) via
 * {@code POST /api/v1/ontology/objects/{obj}/timeseries/{prop}:query}.
 */
public final class TimeSeriesClient {

    private final LoambaseClient client;

    public TimeSeriesClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    public TimeSeriesResult query(String objectName, String propertyApiName, TimeSeriesQuery query) {
        if (objectName == null || objectName.trim().isEmpty()) {
            throw new IllegalArgumentException("objectName must not be null or empty");
        }
        if (propertyApiName == null || propertyApiName.trim().isEmpty()) {
            throw new IllegalArgumentException("propertyApiName must not be null or empty");
        }
        TimeSeriesQuery effective = query != null ? query : TimeSeriesQuery.builder().build();
        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/timeseries/"
                + LoambaseClient.urlEncodeSegment(propertyApiName)
                + ":query";
        JsonNode data = client.postJson(path, effective.toWireMap());
        return parseResult(objectName, propertyApiName, data);
    }

    public TimeSeriesResult query(
            String objectName,
            String propertyApiName,
            List<String> primaryKeys,
            String startTime,
            String endTime) {
        return query(
                objectName,
                propertyApiName,
                TimeSeriesQuery.builder()
                        .primaryKeys(primaryKeys)
                        .startTime(startTime)
                        .endTime(endTime)
                        .build());
    }

    private TimeSeriesResult parseResult(String fallbackObjectName, String fallbackPropName, JsonNode data) {
        Map<String, Object> raw = (data != null && data.isObject())
                ? client.getObjectMapper().convertValue(data, new TypeReference<Map<String, Object>>() {})
                : Collections.<String, Object>emptyMap();

        String respObj = textOrDefault(data, "objectName", fallbackObjectName);
        String respProp = textOrDefault(data, "propertyApiName", fallbackPropName);
        boolean truncated = data != null && data.has("truncated") && data.get("truncated").asBoolean(false);

        List<TimeSeriesSeries> seriesList = new ArrayList<TimeSeriesSeries>();
        long countedPoints = 0L;
        JsonNode seriesNode = data != null ? data.get("series") : null;
        if (seriesNode != null && seriesNode.isArray()) {
            for (JsonNode bucket : seriesNode) {
                String pk = textOrDefault(bucket, "primaryKey", textOrDefault(bucket, "seriesKey", ""));
                List<TimeSeriesPoint> points = new ArrayList<TimeSeriesPoint>();
                JsonNode ptsNode = bucket.get("points");
                if (ptsNode != null && ptsNode.isArray()) {
                    for (JsonNode pt : ptsNode) {
                        String ts = textOrDefault(pt, "timestamp", null);
                        Object val = (pt.has("value") && !pt.get("value").isNull())
                                ? client.getObjectMapper().convertValue(pt.get("value"), Object.class)
                                : null;
                        Map<String, Object> extra = (pt.has("extra") && pt.get("extra").isObject())
                                ? client.getObjectMapper().convertValue(pt.get("extra"), new TypeReference<Map<String, Object>>() {})
                                : Collections.<String, Object>emptyMap();
                        points.add(new TimeSeriesPoint(ts, val, extra));
                    }
                }
                countedPoints += points.size();
                Map<String, Object> summary = (bucket.has("summary") && bucket.get("summary").isObject())
                        ? client.getObjectMapper().convertValue(bucket.get("summary"), new TypeReference<Map<String, Object>>() {})
                        : Collections.<String, Object>emptyMap();
                seriesList.add(new TimeSeriesSeries(pk, points, summary));
            }
        }

        long totalPoints = (data != null && data.has("totalPoints") && data.get("totalPoints").isNumber())
                ? data.get("totalPoints").asLong()
                : countedPoints;

        return new TimeSeriesResult(respObj, respProp, seriesList, totalPoints, truncated, raw);
    }

    private static String textOrDefault(JsonNode node, String field, String defaultValue) {
        if (node != null && node.has(field) && !node.get(field).isNull()) {
            return node.get(field).asText();
        }
        return defaultValue;
    }
}
