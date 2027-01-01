package com.loambase.osdk.runtime.function;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.error.LoambaseException;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/**
 * Client for executing Hosted Ontology Functions via {@code POST /api/v1/functions/{apiName}/execute}.
 */
public final class FunctionClient {

    public static final long DEFAULT_WAIT_TIMEOUT_MS = 60_000L;
    public static final long DEFAULT_POLL_INTERVAL_MS = 500L;

    private final LoambaseClient client;

    public FunctionClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    public FunctionResult execute(String apiName, Map<String, Object> input) {
        if (apiName == null || apiName.trim().isEmpty()) {
            throw new IllegalArgumentException("apiName must not be null or empty");
        }
        String path = "/api/v1/functions/" + LoambaseClient.urlEncodeSegment(apiName) + "/execute";
        Map<String, Object> payload = input != null ? input : Collections.<String, Object>emptyMap();
        JsonNode data = client.postJson(path, payload);
        return toFunctionResult(data);
    }

    /**
     * Executes a hosted function with either a {@code Map}, a strongly-typed input POJO/record, or {@code null}.
     */
    public FunctionResult execute(String apiName, Object input) {
        return execute(apiName, toInputMap(input));
    }

    public <T> T execute(String apiName, Map<String, Object> input, Class<T> outputType) {
        FunctionResult result = execute(apiName, input);
        return result.getOutputAs(outputType);
    }

    /**
     * Executes a hosted function with a strongly-typed input POJO/record (or {@code Map}/{@code null})
     * and deserializes the output directly into {@code outputType}.
     */
    public <R> R execute(String apiName, Object input, Class<R> outputType) {
        return execute(apiName, input).getOutputAs(outputType);
    }

    public FunctionResult executeAsync(String apiName, Map<String, Object> input) {
        if (apiName == null || apiName.trim().isEmpty()) {
            throw new IllegalArgumentException("apiName must not be null or empty");
        }
        String path = "/api/v1/functions/" + LoambaseClient.urlEncodeSegment(apiName) + ":execute-async";
        Map<String, Object> payload = input != null ? input : Collections.<String, Object>emptyMap();
        JsonNode data = client.postJson(path, payload);
        return toFunctionResult(data);
    }

    /**
     * Asynchronously executes a hosted function with a strongly-typed input POJO/record (or {@code Map}/{@code null}).
     */
    public FunctionResult executeAsync(String apiName, Object input) {
        return executeAsync(apiName, toInputMap(input));
    }

    /**
     * Executes an object-scoped Ontology Function bound to a specific object instance via
     * {@code POST /api/v1/ontology/objects/{objectName}/instances/{primaryKey}/functions/{apiName}:execute}.
     */
    public FunctionResult executeOnObject(String objectName, String primaryKey, String apiName, Object input) {
        requireNonEmpty(objectName, "objectName");
        requireNonEmpty(primaryKey, "primaryKey");
        requireNonEmpty(apiName, "apiName");
        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/instances/"
                + LoambaseClient.urlEncodeSegment(primaryKey)
                + "/functions/"
                + LoambaseClient.urlEncodeSegment(apiName)
                + ":execute";
        JsonNode data = client.postJson(path, toInputMap(input));
        return toFunctionResult(data);
    }

    /**
     * Executes an object-scoped Ontology Function and deserializes its output directly into {@code outputType}.
     */
    public <R> R executeOnObject(
            String objectName,
            String primaryKey,
            String apiName,
            Object input,
            Class<R> outputType) {
        return executeOnObject(objectName, primaryKey, apiName, input).getOutputAs(outputType);
    }

    /**
     * Asynchronously executes an object-scoped Ontology Function via
     * {@code POST /api/v1/ontology/objects/{objectName}/instances/{primaryKey}/functions/{apiName}:execute-async}.
     */
    public FunctionResult executeOnObjectAsync(String objectName, String primaryKey, String apiName, Object input) {
        requireNonEmpty(objectName, "objectName");
        requireNonEmpty(primaryKey, "primaryKey");
        requireNonEmpty(apiName, "apiName");
        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/instances/"
                + LoambaseClient.urlEncodeSegment(primaryKey)
                + "/functions/"
                + LoambaseClient.urlEncodeSegment(apiName)
                + ":execute-async";
        JsonNode data = client.postJson(path, toInputMap(input));
        return toFunctionResult(data);
    }

    private static void requireNonEmpty(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be null or empty");
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> toInputMap(Object input) {
        if (input == null) {
            return Collections.<String, Object>emptyMap();
        }
        if (input instanceof Map) {
            return (Map<String, Object>) input;
        }
        Map<String, Object> converted = client.getObjectMapper().convertValue(
                input,
                new TypeReference<Map<String, Object>>() {});
        return converted != null ? converted : Collections.<String, Object>emptyMap();
    }

    public FunctionResult getRun(String runId) {
        if (runId == null || runId.trim().isEmpty()) {
            throw new IllegalArgumentException("runId must not be null or empty");
        }
        String path = "/api/v1/ontology/functions/runs/" + LoambaseClient.urlEncodeSegment(runId);
        JsonNode data = client.getJson(path);
        return toFunctionResult(data);
    }

    /**
     * Alias for {@link #getRun(String)} to retrieve the status and output of an asynchronous function run.
     */
    public FunctionResult getRunStatus(String runId) {
        return getRun(runId);
    }

    /**
     * Polls {@link #getRun(String)} with default timeout and poll interval until the function run reaches
     * a terminal status ({@code SUCCEEDED}, {@code FAILED}, {@code CANCELLED}, or {@code TIMEOUT}).
     */
    public FunctionResult waitForRun(String runId) {
        return waitForRun(runId, DEFAULT_WAIT_TIMEOUT_MS, DEFAULT_POLL_INTERVAL_MS);
    }

    /**
     * Polls {@link #getRun(String)} until the function run reaches a terminal status or {@code timeoutMs} elapses.
     */
    public FunctionResult waitForRun(String runId, long timeoutMs, long pollIntervalMs) {
        requireNonEmpty(runId, "runId");
        long effectiveTimeout = timeoutMs > 0L ? timeoutMs : DEFAULT_WAIT_TIMEOUT_MS;
        long effectivePoll = pollIntervalMs > 0L ? pollIntervalMs : DEFAULT_POLL_INTERVAL_MS;
        long deadlineMillis = System.currentTimeMillis() + effectiveTimeout;

        FunctionResult latest = getRun(runId);
        while (!latest.isTerminal()) {
            long remaining = deadlineMillis - System.currentTimeMillis();
            if (remaining <= 0L) {
                throw new LoambaseException(
                        "Timed out waiting for function run " + runId + " (lastStatus=" + latest.getStatus() + ")",
                        408,
                        "FUNCTION_RUN_TIMEOUT",
                        latest.getTraceId(),
                        Collections.<String, Object>singletonMap("runId", runId),
                        null);
            }
            long sleepMs = Math.min(effectivePoll, remaining);
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                throw new LoambaseException(
                        "Interrupted while waiting for function run " + runId,
                        0,
                        "FUNCTION_WAIT_INTERRUPTED",
                        ie);
            }
            latest = getRun(runId);
        }
        return latest;
    }

    private FunctionResult toFunctionResult(JsonNode data) {
        if (data == null || data.isNull()) {
            return new FunctionResult(
                    null,
                    "SUCCEEDED",
                    null,
                    null,
                    Collections.<String, Object>emptyMap(),
                    client.getObjectMapper());
        }

        if (!data.isObject()) {
            Object primitiveOrArray = client.getObjectMapper().convertValue(data, Object.class);
            return new FunctionResult(
                    null,
                    "SUCCEEDED",
                    primitiveOrArray,
                    null,
                    Collections.<String, Object>emptyMap(),
                    client.getObjectMapper());
        }

        Map<String, Object> raw = client.getObjectMapper().convertValue(
                data,
                new TypeReference<Map<String, Object>>() {});
        String explicitRunId = firstText(data, "runId", "run_id");
        String idField = firstText(data, "id");
        String runId = explicitRunId != null ? explicitRunId : idField;
        String status = firstText(data, "status");
        String traceId = firstText(data, "traceId", "trace_id");

        boolean hasWrapperOutput = raw.containsKey("output")
                || raw.containsKey("resultJson")
                || raw.containsKey("result_json")
                || raw.containsKey("result");
        boolean hasErrorField = raw.containsKey("errorMessage") || raw.containsKey("error_message");
        boolean hasRunEnvelope = explicitRunId != null
                || hasErrorField
                || (idField != null && isRunLifecycleStatus(status));

        Object output;
        String resolvedStatus;
        if (hasWrapperOutput) {
            if (raw.containsKey("output")) {
                output = raw.get("output");
            } else if (raw.containsKey("resultJson")) {
                output = raw.get("resultJson");
            } else if (raw.containsKey("result_json")) {
                output = raw.get("result_json");
            } else {
                output = raw.get("result");
            }
            resolvedStatus = (status != null && !status.trim().isEmpty()) ? status : "SUCCEEDED";
        } else if (hasRunEnvelope) {
            output = null;
            resolvedStatus = status;
        } else {
            // Real backend synchronous execution returns the raw JsonNode output directly inside data
            output = raw;
            resolvedStatus = (status != null && !status.trim().isEmpty()) ? status : "SUCCEEDED";
        }

        return new FunctionResult(runId, resolvedStatus, output, traceId, raw, client.getObjectMapper());
    }

    private static boolean isRunLifecycleStatus(String status) {
        if (status == null || status.trim().isEmpty()) {
            return false;
        }
        String upper = status.trim().toUpperCase(Locale.ROOT);
        return "PENDING".equals(upper)
                || "QUEUED".equals(upper)
                || "RUNNING".equals(upper)
                || "SUCCEEDED".equals(upper)
                || "SUCCESS".equals(upper)
                || "COMPLETED".equals(upper)
                || "FAILED".equals(upper)
                || "ERROR".equals(upper)
                || "CANCELLED".equals(upper)
                || "CANCELED".equals(upper)
                || "TIMEOUT".equals(upper)
                || "TIMED_OUT".equals(upper);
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
