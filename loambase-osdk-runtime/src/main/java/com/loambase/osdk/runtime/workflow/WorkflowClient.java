package com.loambase.osdk.runtime.workflow;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.query.PageResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Client for LoamBase Workflow Runtime endpoints:
 * starting instances, reading instance details, listing human tasks, and completing tasks.
 */
public final class WorkflowClient {

    private final LoambaseClient client;

    public WorkflowClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    /**
     * Starts a published workflow instance via {@code POST /api/v1/workflows/instances}.
     *
     * <p>Normalizes both string-ID responses ({@code "wf_inst_001"}) and object responses
     * ({@code {"instanceId": "..."}}) into a {@code Map<String, Object>}.</p>
     */
    public Map<String, Object> start(String workflowName, Map<String, Object> input) {
        if (workflowName == null || workflowName.trim().isEmpty()) {
            throw new IllegalArgumentException("workflowName must not be null or empty");
        }
        Map<String, Object> ctx = input == null
                ? Collections.<String, Object>emptyMap()
                : new LinkedHashMap<String, Object>(input);
        Map<String, Object> payload = new LinkedHashMap<String, Object>();
        payload.put("definitionId", workflowName.trim());
        payload.put("workflowName", workflowName.trim());
        payload.put("context", ctx);
        payload.put("input", ctx);

        JsonNode data = client.postJson("/api/v1/workflows/instances", payload);
        if (data == null || data.isNull()) {
            return Collections.<String, Object>emptyMap();
        }
        if (data.isTextual()) {
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            result.put("instanceId", data.asText());
            return Collections.unmodifiableMap(result);
        }
        if (data.isObject()) {
            Map<String, Object> result = client.getObjectMapper().convertValue(
                    data,
                    new TypeReference<Map<String, Object>>() {});
            if (!result.containsKey("instanceId") && result.containsKey("id") && result.get("id") != null) {
                Map<String, Object> normalized = new LinkedHashMap<String, Object>(result);
                normalized.put("instanceId", result.get("id"));
                return Collections.unmodifiableMap(normalized);
            }
            return result;
        }
        Map<String, Object> fallback = new LinkedHashMap<String, Object>();
        fallback.put("value", client.getObjectMapper().convertValue(data, Object.class));
        return Collections.unmodifiableMap(fallback);
    }

    /**
     * Retrieves workflow instance details via {@code GET /api/v1/workflows/instances/{instanceId}}.
     */
    public Map<String, Object> getInstance(String instanceId) {
        if (instanceId == null || instanceId.trim().isEmpty()) {
            throw new IllegalArgumentException("instanceId must not be null or empty");
        }
        String path = "/api/v1/workflows/instances/" + LoambaseClient.urlEncodeSegment(instanceId.trim());
        JsonNode data = client.getJson(path);
        if (data == null || data.isNull() || !data.isObject()) {
            return Collections.<String, Object>emptyMap();
        }
        return client.getObjectMapper().convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    /**
     * Lists workflow tasks via {@code GET /api/v1/workflows/tasks?...}.
     */
    public PageResult<Map<String, Object>> listTasks(Map<String, Object> filter) {
        String query = LoambaseClient.buildQueryString(filter);
        String path = query.isEmpty() ? "/api/v1/workflows/tasks" : "/api/v1/workflows/tasks?" + query;
        JsonNode data = client.getJson(path);

        List<Map<String, Object>> items = new ArrayList<Map<String, Object>>();
        JsonNode recordsNode = null;
        if (data != null && data.isArray()) {
            recordsNode = data;
        } else if (data != null && data.isObject()) {
            if (data.has("records") && data.get("records").isArray()) {
                recordsNode = data.get("records");
            } else if (data.has("items") && data.get("items").isArray()) {
                recordsNode = data.get("items");
            }
        }
        if (recordsNode != null) {
            for (JsonNode node : recordsNode) {
                Map<String, Object> task = client.getObjectMapper().convertValue(
                        node,
                        new TypeReference<Map<String, Object>>() {});
                if (task != null) {
                    if (!task.containsKey("taskId") && task.get("id") != null) {
                        task.put("taskId", task.get("id"));
                    } else if (!task.containsKey("id") && task.get("taskId") != null) {
                        task.put("id", task.get("taskId"));
                    }
                    items.add(task);
                }
            }
        }

        long total = items.size();
        int current = intParam(filter, "current", 1);
        int size = intParam(filter, "size", 20);
        if (data != null && data.isObject()) {
            if (data.has("total") && data.get("total").isNumber()) {
                total = data.get("total").asLong();
            }
            if (data.has("current") && data.get("current").isNumber()) {
                current = data.get("current").asInt();
            }
            if (data.has("size") && data.get("size").isNumber()) {
                size = data.get("size").asInt();
            }
        }
        return new PageResult<Map<String, Object>>(
                items,
                total,
                current,
                size,
                Collections.<String, String>emptyMap(),
                Collections.<String>emptyList());
    }

    /**
     * Completes a workflow task via {@code POST /api/v1/workflows/tasks/{taskId}/complete}.
     */
    public Map<String, Object> completeTask(String taskId, Map<String, Object> output) {
        if (taskId == null || taskId.trim().isEmpty()) {
            throw new IllegalArgumentException("taskId must not be null or empty");
        }
        String path = "/api/v1/workflows/tasks/" + LoambaseClient.urlEncodeSegment(taskId.trim()) + "/complete";
        Map<String, Object> payload;
        if (output == null || output.isEmpty()) {
            payload = Collections.<String, Object>emptyMap();
        } else if (output.containsKey("outcome") || output.containsKey("variables")) {
            payload = new LinkedHashMap<String, Object>(output);
        } else {
            payload = new LinkedHashMap<String, Object>();
            payload.put("variables", new LinkedHashMap<String, Object>(output));
        }

        JsonNode data = client.postJson(path, payload);
        if (data == null || data.isNull()) {
            return Collections.<String, Object>emptyMap();
        }
        if (data.isBoolean()) {
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            result.put("completed", Boolean.valueOf(data.asBoolean()));
            result.put("taskId", taskId.trim());
            return Collections.unmodifiableMap(result);
        }
        if (data.isObject()) {
            Map<String, Object> result = client.getObjectMapper().convertValue(
                    data,
                    new TypeReference<Map<String, Object>>() {});
            if (!result.containsKey("instanceId") && result.containsKey("id") && result.get("id") != null) {
                Map<String, Object> normalized = new LinkedHashMap<String, Object>(result);
                normalized.put("instanceId", result.get("id"));
                return Collections.unmodifiableMap(normalized);
            }
            return result;
        }
        Map<String, Object> fallback = new LinkedHashMap<String, Object>();
        fallback.put("result", client.getObjectMapper().convertValue(data, Object.class));
        return Collections.unmodifiableMap(fallback);
    }

    private static int intParam(Map<String, Object> map, String key, int defaultValue) {
        if (map == null || !map.containsKey(key) || map.get(key) == null) {
            return defaultValue;
        }
        Object val = map.get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(val));
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }
}
