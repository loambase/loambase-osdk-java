package com.loambase.osdk.runtime.mutation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shared serialization and snapshot unwrapping utilities for direct ontology mutations.
 */
public final class MutationSnapshotHelper {

    private MutationSnapshotHelper() {
    }

    /**
     * Converts a {@link MutationPatch}, {@link Map}, or Jackson-serializable POJO/record into
     * a property map keyed by ontology property API name.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> toPropertyMap(Object payload, ObjectMapper mapper) {
        if (payload == null) {
            return Collections.<String, Object>emptyMap();
        }
        if (payload instanceof MutationPatch) {
            Map<String, Object> updates = ((MutationPatch) payload).toUpdateMap();
            return updates == null
                    ? Collections.<String, Object>emptyMap()
                    : new LinkedHashMap<String, Object>(updates);
        }
        if (payload instanceof Map) {
            return new LinkedHashMap<String, Object>((Map<String, Object>) payload);
        }
        ObjectMapper effectiveMapper = mapper != null ? mapper : LoambaseClient.createDefaultObjectMapper();
        Map<String, Object> converted = effectiveMapper.convertValue(
                payload,
                new TypeReference<Map<String, Object>>() {});
        return converted == null
                ? Collections.<String, Object>emptyMap()
                : new LinkedHashMap<String, Object>(converted);
    }

    /**
     * Unwraps a mutation snapshot JSON node, supporting BOTH:
     * <ul>
     *   <li>Flat snapshots: {@code { "equip_id": "EQ-001", "status": "RUNNING" }}</li>
     *   <li>Nested snapshots: {@code { "<objectName>": { ... } }} or {@code { "default": { ... } }}</li>
     * </ul>
     */
    public static JsonNode unwrapSnapshotNode(JsonNode snapshotNode, String objectName) {
        if (snapshotNode == null || snapshotNode.isNull() || !snapshotNode.isObject() || snapshotNode.size() == 0) {
            return null;
        }
        if (allValuesAreObjects(snapshotNode)) {
            if (objectName != null && snapshotNode.has(objectName) && snapshotNode.get(objectName).isObject()) {
                return snapshotNode.get(objectName);
            }
            if (snapshotNode.has("default") && snapshotNode.get("default").isObject()) {
                return snapshotNode.get("default");
            }
            if (snapshotNode.size() == 1) {
                String onlyKey = snapshotNode.fieldNames().next();
                JsonNode onlyVal = snapshotNode.get(onlyKey);
                if (onlyVal != null && onlyVal.isObject()
                        && ((objectName != null && onlyKey.equalsIgnoreCase(objectName))
                                || "default".equalsIgnoreCase(onlyKey))) {
                    return onlyVal;
                }
            }
        }
        return snapshotNode;
    }

    /**
     * Parses a mutation response JSON node into a typed {@link MutationResult}.
     */
    @SuppressWarnings("unchecked")
    public static <T> MutationResult<T> parseMutationResult(
            JsonNode data,
            String objectName,
            Class<T> recordType,
            ObjectMapper mapper) {
        ObjectMapper effectiveMapper = mapper != null ? mapper : LoambaseClient.createDefaultObjectMapper();
        int affectedRows = 0;
        if (data != null && data.has("affectedRows") && data.get("affectedRows").isNumber()) {
            affectedRows = data.get("affectedRows").asInt();
        } else if (data != null && data.has("affected_rows") && data.get("affected_rows").isNumber()) {
            affectedRows = data.get("affected_rows").asInt();
        }

        JsonNode rawSnapshotNode = data != null ? data.get("snapshot") : null;
        JsonNode unwrapped = unwrapSnapshotNode(rawSnapshotNode, objectName);
        Map<String, Object> rawSnapshot = null;
        T snapshot = null;
        if (unwrapped != null && unwrapped.isObject()) {
            rawSnapshot = effectiveMapper.convertValue(unwrapped, new TypeReference<Map<String, Object>>() {});
            if (Map.class.equals(recordType) || Object.class.equals(recordType)) {
                snapshot = (T) rawSnapshot;
            } else {
                snapshot = effectiveMapper.convertValue(unwrapped, recordType);
            }
        }

        Map<String, Object> ruleDecision = null;
        JsonNode ruleNode = null;
        if (data != null && data.has("ruleDecision") && data.get("ruleDecision").isObject()) {
            ruleNode = data.get("ruleDecision");
        } else if (data != null && data.has("rule_decision") && data.get("rule_decision").isObject()) {
            ruleNode = data.get("rule_decision");
        }
        if (ruleNode != null) {
            ruleDecision = effectiveMapper.convertValue(ruleNode, new TypeReference<Map<String, Object>>() {});
        }

        return new MutationResult<T>(affectedRows, snapshot, rawSnapshot, ruleDecision);
    }

    /**
     * Converts a single unwrapped snapshot node into {@code recordType}, or returns {@code null} when absent.
     */
    @SuppressWarnings("unchecked")
    public static <T> T convertSnapshotNode(
            JsonNode rawSnapshotNode,
            String objectName,
            Class<T> recordType,
            ObjectMapper mapper) {
        JsonNode unwrapped = unwrapSnapshotNode(rawSnapshotNode, objectName);
        if (unwrapped == null || !unwrapped.isObject()) {
            return null;
        }
        ObjectMapper effectiveMapper = mapper != null ? mapper : LoambaseClient.createDefaultObjectMapper();
        if (Map.class.equals(recordType) || Object.class.equals(recordType)) {
            return (T) effectiveMapper.convertValue(unwrapped, new TypeReference<Map<String, Object>>() {});
        }
        return effectiveMapper.convertValue(unwrapped, recordType);
    }

    private static boolean allValuesAreObjects(JsonNode objectNode) {
        Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
        boolean hasAny = false;
        while (fields.hasNext()) {
            hasAny = true;
            JsonNode value = fields.next().getValue();
            if (value == null || !value.isObject()) {
                return false;
            }
        }
        return hasAny;
    }
}
