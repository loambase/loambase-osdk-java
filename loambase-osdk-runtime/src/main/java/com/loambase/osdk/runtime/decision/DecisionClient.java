package com.loambase.osdk.runtime.decision;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client for Ontology Decision Model evaluation endpoints:
 * {@code POST /api/v1/ontology/decision-models/{apiName}:evaluate} and
 * {@code POST /api/v1/ontology/decision-models/{apiName}:evaluate-batch}.
 */
public final class DecisionClient {

    private final LoambaseClient client;

    public DecisionClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    /**
     * Evaluates a published (or draft) Decision Model for a single target object or evidence payload.
     *
     * <p>Automatically adapts legacy {@code input} payloads into {@code evidenceOverrides} and
     * {@code primaryKeyValue} into {@code objectId} to match backend {@code DecisionEvaluateReqDTO},
     * and enriches {@code DecisionVerdictDTO} responses with a backward-compatible {@code verdict} key.</p>
     */
    public Map<String, Object> evaluate(String modelApiName, Map<String, Object> body) {
        JsonNode data = executeEvaluate(modelApiName, body);
        return toEnrichedMap(data);
    }

    /**
     * Evaluates a Decision Model and returns a typed {@link DecisionVerdict}.
     */
    public DecisionVerdict evaluateVerdict(String modelApiName, Map<String, Object> body) {
        JsonNode data = executeEvaluate(modelApiName, body);
        return DecisionVerdict.fromJson(data, client.getObjectMapper());
    }

    /**
     * Evaluates a Decision Model in batch mode over multiple items.
     */
    public Map<String, Object> evaluateBatch(String modelApiName, Map<String, Object> body) {
        if (modelApiName == null || modelApiName.trim().isEmpty()) {
            throw new IllegalArgumentException("modelApiName must not be null or empty");
        }
        String path = "/api/v1/ontology/decision-models/"
                + LoambaseClient.urlEncodeSegment(modelApiName.trim())
                + ":evaluate-batch";
        Map<String, Object> payload = normalizeBatchBody(body);
        JsonNode data = client.postJson(path, payload);
        return toMap(data);
    }

    private JsonNode executeEvaluate(String modelApiName, Map<String, Object> body) {
        if (modelApiName == null || modelApiName.trim().isEmpty()) {
            throw new IllegalArgumentException("modelApiName must not be null or empty");
        }
        String path = "/api/v1/ontology/decision-models/"
                + LoambaseClient.urlEncodeSegment(modelApiName.trim())
                + ":evaluate";
        Map<String, Object> payload = normalizeEvaluateBody(body);
        return client.postJson(path, payload);
    }

    private static Map<String, Object> normalizeEvaluateBody(Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return Collections.<String, Object>emptyMap();
        }
        Map<String, Object> normalized = new LinkedHashMap<String, Object>(body);
        if (normalized.containsKey("input") && !normalized.containsKey("evidenceOverrides")) {
            Object inputObj = normalized.get("input");
            if (inputObj instanceof Map) {
                normalized.put("evidenceOverrides", inputObj);
            }
        }
        if (normalized.containsKey("primaryKeyValue") && !normalized.containsKey("objectId")) {
            Object pk = normalized.get("primaryKeyValue");
            if (pk != null) {
                normalized.put("objectId", String.valueOf(pk));
            }
        }
        return normalized;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> normalizeBatchBody(Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return Collections.<String, Object>emptyMap();
        }
        Map<String, Object> normalized = new LinkedHashMap<String, Object>(body);
        Object rawItems = normalized.get("items");
        if (rawItems instanceof List) {
            List<?> items = (List<?>) rawItems;
            List<Object> converted = new ArrayList<Object>(items.size());
            for (Object item : items) {
                if (item instanceof Map) {
                    converted.add(normalizeEvaluateBody((Map<String, Object>) item));
                } else {
                    converted.add(item);
                }
            }
            normalized.put("items", converted);
        }
        return normalized;
    }

    private Map<String, Object> toEnrichedMap(JsonNode data) {
        Map<String, Object> map = toMap(data);
        if (map.isEmpty()) {
            return map;
        }
        if (!map.containsKey("verdict") || map.get("verdict") == null) {
            DecisionVerdict verdict = DecisionVerdict.fromJson(data, client.getObjectMapper());
            String computed = verdict.getVerdict();
            if (computed != null) {
                Map<String, Object> enriched = new LinkedHashMap<String, Object>(map);
                enriched.put("verdict", computed);
                return enriched;
            }
        }
        return map;
    }

    private Map<String, Object> toMap(JsonNode data) {
        if (data == null || data.isNull() || !data.isObject()) {
            return Collections.<String, Object>emptyMap();
        }
        return client.getObjectMapper().convertValue(data, new TypeReference<Map<String, Object>>() {});
    }
}
