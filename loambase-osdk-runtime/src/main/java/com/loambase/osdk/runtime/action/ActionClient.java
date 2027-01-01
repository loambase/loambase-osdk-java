package com.loambase.osdk.runtime.action;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.query.PageResult;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Client for governed Ontology Action 2PC lifecycle endpoints:
 * {@code validate}, {@code dryRun}, {@code stage}, {@code commit}, {@code rollback}, and {@code execute/run}.
 */
public final class ActionClient {

    private final LoambaseClient client;

    public ActionClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    public ActionResult validate(String objectName, String actionName, ActionRequest request) {
        ActionRequest req = request != null ? request : ActionRequest.builder().build();
        String path = actionPath(objectName, actionName, "validate");
        JsonNode data = client.postJson(
                path,
                req.toWireMap(false, client.getObjectMapper()),
                Collections.singletonMap("Idempotency-Key", req.getIdempotencyKey()));
        return toActionResult(data, null, true);
    }

    public ActionResult dryRun(String objectName, String actionName, ActionRequest request) {
        ActionRequest req = request != null ? request : ActionRequest.builder().build();
        String path = actionPath(objectName, actionName, "dry-run");
        JsonNode data = client.postJson(
                path,
                req.toWireMap(true, client.getObjectMapper()),
                Collections.singletonMap("Idempotency-Key", req.getIdempotencyKey()));
        return toActionResult(data, null, false);
    }

    public ActionResult stage(String objectName, String actionName, ActionRequest request) {
        ActionRequest req = request != null ? request : ActionRequest.builder().build();
        String path = actionPath(objectName, actionName, "stage");
        JsonNode data = client.postJson(
                path,
                req.toWireMap(false, client.getObjectMapper()),
                Collections.singletonMap("Idempotency-Key", req.getIdempotencyKey()));
        return toActionResult(data, null, false);
    }

    public ActionResult run(String objectName, String actionName, ActionRequest request) {
        ActionRequest req = request != null ? request : ActionRequest.builder().build();
        String path = actionPath(objectName, actionName, "run");
        JsonNode data = client.postJson(
                path,
                req.toWireMap(false, client.getObjectMapper()),
                Collections.singletonMap("Idempotency-Key", req.getIdempotencyKey()));
        return toActionResult(data, null, false);
    }

    /**
     * Alias for {@link #run(String, String, ActionRequest)}.
     */
    public ActionResult execute(String objectName, String actionName, ActionRequest request) {
        return run(objectName, actionName, request);
    }

    public ActionResult commit(String runId) {
        if (runId == null || runId.trim().isEmpty()) {
            throw new IllegalArgumentException("runId must not be null or empty");
        }
        String path = "/api/v1/actions/runs/" + LoambaseClient.urlEncodeSegment(runId) + "/commit";
        JsonNode data = client.postJson(path, Collections.<String, Object>emptyMap());
        return toActionResult(data, runId, false);
    }

    public ActionResult rollback(String runId) {
        if (runId == null || runId.trim().isEmpty()) {
            throw new IllegalArgumentException("runId must not be null or empty");
        }
        String path = "/api/v1/actions/runs/" + LoambaseClient.urlEncodeSegment(runId) + "/rollback";
        JsonNode data = client.postJson(path, Collections.<String, Object>emptyMap());
        return toActionResult(data, runId, false);
    }

    /**
     * Retrieves the current status and output of an Action run via {@code GET /api/v1/actions/runs/{runId}}.
     */
    public ActionResult getRunStatus(String runId) {
        if (runId == null || runId.trim().isEmpty()) {
            throw new IllegalArgumentException("runId must not be null or empty");
        }
        String path = "/api/v1/actions/runs/" + LoambaseClient.urlEncodeSegment(runId.trim());
        JsonNode data = client.getJson(path);
        return toActionResult(data, runId.trim(), false);
    }

    /**
     * Lists Action execution history via {@code GET /api/v1/actions/runs?...}.
     */
    public PageResult<Map<String, Object>> listRuns(Map<String, Object> filterParams) {
        String query = LoambaseClient.buildQueryString(filterParams);
        String path = query.isEmpty() ? "/api/v1/actions/runs" : "/api/v1/actions/runs?" + query;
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
                items.add(client.getObjectMapper().convertValue(node, new TypeReference<Map<String, Object>>() {}));
            }
        }

        long total = items.size();
        int current = intParam(filterParams, "current", 1);
        int size = intParam(filterParams, "size", 20);
        if (data != null && data.isObject()) {
            JsonNode pageNode = data.has("page") && data.get("page").isObject() ? data.get("page") : data;
            if (pageNode.has("total") && pageNode.get("total").isNumber()) {
                total = pageNode.get("total").asLong();
            }
            if (pageNode.has("current") && pageNode.get("current").isNumber()) {
                current = pageNode.get("current").asInt();
            }
            if (pageNode.has("size") && pageNode.get("size").isNumber()) {
                size = pageNode.get("size").asInt();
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
     * Stages a composite multi-action plan sharing a single {@code plan:<hash>} {@code stageId}
     * via {@code POST /api/v1/actions/stage-plan}.
     */
    public ActionStagePlanResult stagePlan(ActionStagePlanRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        JsonNode data = client.postJson(
                "/api/v1/actions/stage-plan",
                request.toWireMap(client.getObjectMapper()),
                Collections.singletonMap("Idempotency-Key", request.getIdempotencyKey()));
        return toStagePlanResult(data, null);
    }

    /**
     * Atomically commits all staged actions belonging to {@code stageId} via
     * {@code POST /api/v1/actions/stage-plan/{stageId}/commit}.
     */
    public ActionStagePlanResult commitPlan(String stageId) {
        if (stageId == null || stageId.trim().isEmpty()) {
            throw new IllegalArgumentException("stageId must not be null or empty");
        }
        String path = "/api/v1/actions/stage-plan/"
                + LoambaseClient.urlEncodeSegment(stageId.trim())
                + "/commit";
        JsonNode data = client.postJson(path, Collections.<String, Object>emptyMap());
        return toStagePlanResult(data, stageId.trim());
    }

    /**
     * Rolls back all staged actions belonging to {@code stageId} without a reason note.
     */
    public ActionStagePlanResult rollbackPlan(String stageId) {
        return rollbackPlan(stageId, null);
    }

    /**
     * Rolls back all staged actions belonging to {@code stageId} via
     * {@code POST /api/v1/actions/stage-plan/{stageId}/rollback}.
     */
    public ActionStagePlanResult rollbackPlan(String stageId, String reason) {
        if (stageId == null || stageId.trim().isEmpty()) {
            throw new IllegalArgumentException("stageId must not be null or empty");
        }
        StringBuilder path = new StringBuilder("/api/v1/actions/stage-plan/")
                .append(LoambaseClient.urlEncodeSegment(stageId.trim()))
                .append("/rollback");
        if (reason != null && !reason.trim().isEmpty()) {
            path.append("?reason=").append(LoambaseClient.urlEncodeQueryParam(reason.trim()));
        }
        JsonNode data = client.postJson(path.toString(), Collections.<String, Object>emptyMap());
        return toStagePlanResult(data, stageId.trim());
    }

    private static String actionPath(String objectName, String actionName, String verb) {
        if (objectName == null || objectName.trim().isEmpty()) {
            throw new IllegalArgumentException("objectName must not be null or empty");
        }
        if (actionName == null || actionName.trim().isEmpty()) {
            throw new IllegalArgumentException("actionName must not be null or empty");
        }
        return "/api/v1/actions/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/actions/"
                + LoambaseClient.urlEncodeSegment(actionName)
                + "/"
                + verb;
    }

    private ActionResult toActionResult(JsonNode payload, String fallbackRunId, boolean isValidate) {
        Map<String, Object> raw = payload != null && payload.isObject()
                ? client.getObjectMapper().convertValue(payload, new TypeReference<Map<String, Object>>() {})
                : Collections.<String, Object>emptyMap();

        String status = firstText(payload, "status");
        boolean success;
        if (isValidate) {
            success = "PENDING".equals(status)
                    || "SUCCESS".equals(status)
                    || "COMPLETED".equals(status)
                    || "DRY_RUN".equals(status);
        } else {
            success = "SUCCESS".equals(status)
                    || "COMPLETED".equals(status)
                    || "COMMITTED".equals(status)
                    || "DRY_RUN".equals(status)
                    || "ROLLED_BACK".equals(status);
        }
        boolean staged = !isValidate && ("STAGED".equals(status) || "PENDING".equals(status));
        boolean dryRun = payload != null && payload.has("dry_run") && payload.get("dry_run").asBoolean(false);
        String runId = firstText(payload, "action_run_id", "runId");
        if (runId == null) {
            runId = fallbackRunId;
        }
        String stageId = firstText(payload, "stage_id", "stageId");
        String traceId = firstText(payload, "trace_id", "traceId");

        Object diffPreview = raw.containsKey("dry_run_result") ? raw.get("dry_run_result") : raw.get("dryRunResult");
        Object resultData = raw.containsKey("result_json")
                ? raw.get("result_json")
                : (raw.containsKey("result") ? raw.get("result") : diffPreview);
        Object error = raw.containsKey("error_message") ? raw.get("error_message") : raw.get("error");

        List<String> warnings = new ArrayList<String>();
        if (payload != null && payload.has("warnings") && payload.get("warnings").isArray()) {
            for (JsonNode w : payload.get("warnings")) {
                if (w != null && !w.isNull()) {
                    warnings.add(w.asText());
                }
            }
        }

        return new ActionResult(
                success,
                staged,
                dryRun,
                runId,
                status,
                stageId,
                diffPreview,
                resultData,
                error,
                warnings,
                traceId,
                raw,
                client.getObjectMapper());
    }

    private ActionStagePlanResult toStagePlanResult(JsonNode payload, String fallbackStageId) {
        Map<String, Object> raw = payload != null && payload.isObject()
                ? client.getObjectMapper().convertValue(payload, new TypeReference<Map<String, Object>>() {})
                : Collections.<String, Object>emptyMap();

        String stageId = firstText(payload, "stageId", "stage_id");
        if (stageId == null) {
            stageId = fallbackStageId;
        }
        String planName = firstText(payload, "planName", "plan_name");
        String status = firstText(payload, "status");

        List<String> runIds = new ArrayList<String>();
        JsonNode runIdsNode = payload != null
                ? (payload.has("runIds") ? payload.get("runIds") : payload.get("run_ids"))
                : null;
        if (runIdsNode != null && runIdsNode.isArray()) {
            for (JsonNode idNode : runIdsNode) {
                if (idNode != null && !idNode.isNull()) {
                    runIds.add(idNode.asText());
                }
            }
        }

        List<ActionResult> runs = new ArrayList<ActionResult>();
        if (payload != null && payload.has("runs") && payload.get("runs").isArray()) {
            for (JsonNode runNode : payload.get("runs")) {
                runs.add(toActionResult(runNode, null, false));
            }
        }

        int actionCount = 0;
        if (payload != null && payload.has("actionCount") && payload.get("actionCount").isNumber()) {
            actionCount = payload.get("actionCount").asInt();
        } else if (payload != null && payload.has("action_count") && payload.get("action_count").isNumber()) {
            actionCount = payload.get("action_count").asInt();
        } else {
            actionCount = Math.max(runIds.size(), runs.size());
        }

        List<Map<String, Object>> combinedDiff = new ArrayList<Map<String, Object>>();
        JsonNode diffNode = payload != null
                ? (payload.has("combinedDiffPreview")
                        ? payload.get("combinedDiffPreview")
                        : payload.get("combined_diff_preview"))
                : null;
        if (diffNode != null && diffNode.isArray()) {
            for (JsonNode item : diffNode) {
                if (item != null && item.isObject()) {
                    combinedDiff.add(
                            client.getObjectMapper().convertValue(item, new TypeReference<Map<String, Object>>() {}));
                }
            }
        }

        Map<String, Object> impactPreview = Collections.<String, Object>emptyMap();
        JsonNode impactNode = payload != null
                ? (payload.has("impactPreview") ? payload.get("impactPreview") : payload.get("impact_preview"))
                : null;
        if (impactNode != null && impactNode.isObject()) {
            impactPreview = client.getObjectMapper().convertValue(
                    impactNode, new TypeReference<Map<String, Object>>() {});
        }

        List<String> warnings = new ArrayList<String>();
        if (payload != null && payload.has("warnings") && payload.get("warnings").isArray()) {
            for (JsonNode w : payload.get("warnings")) {
                if (w != null && !w.isNull()) {
                    warnings.add(w.asText());
                }
            }
        }

        return new ActionStagePlanResult(
                stageId,
                planName,
                status,
                actionCount,
                runIds,
                runs,
                combinedDiff,
                impactPreview,
                warnings,
                raw);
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

    private static String firstText(JsonNode node, String... fields) {
        if (node == null) {
            return null;
        }
        for (String f : fields) {
            if (node.has(f) && !node.get(f).isNull()) {
                return node.get(f).asText();
            }
        }
        return null;
    }
}
