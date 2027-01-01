package com.loambase.osdk.runtime.function;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable result returned by executing a Hosted Ontology Function.
 */
public final class FunctionResult {

    private final String runId;
    private final String status;
    private final Object output;
    private final String traceId;
    private final Map<String, Object> raw;
    private final ObjectMapper objectMapper;

    public FunctionResult(
            String runId,
            String status,
            Object output,
            String traceId,
            Map<String, Object> raw,
            ObjectMapper objectMapper) {
        this.runId = runId;
        this.status = status;
        this.output = output;
        this.traceId = traceId;
        this.raw = raw == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(raw));
        this.objectMapper = objectMapper;
    }

    public String getRunId() {
        return runId;
    }

    public String getStatus() {
        return status;
    }

    public Object getOutput() {
        return output;
    }

    /**
     * Converts {@link #getOutput()} into a typed Java class using the client's {@link ObjectMapper}.
     */
    public <T> T getOutputAs(Class<T> targetType) {
        if (targetType == null) {
            throw new IllegalArgumentException("targetType must not be null");
        }
        if (output == null) {
            return null;
        }
        if (targetType.isInstance(output)) {
            return targetType.cast(output);
        }
        ObjectMapper mapper = objectMapper != null ? objectMapper : LoambaseClient.createDefaultObjectMapper();
        return mapper.convertValue(output, targetType);
    }

    public String getTraceId() {
        return traceId;
    }

    public String getErrorMessage() {
        Object msg = raw.get("errorMessage");
        if (msg == null) {
            msg = raw.get("error_message");
        }
        return msg != null ? String.valueOf(msg) : null;
    }

    public Map<String, Object> getRaw() {
        return raw;
    }

    public boolean isSucceeded() {
        return "SUCCEEDED".equalsIgnoreCase(status)
                || "SUCCESS".equalsIgnoreCase(status)
                || "COMPLETED".equalsIgnoreCase(status);
    }

    public boolean isFailed() {
        return "FAILED".equalsIgnoreCase(status)
                || "ERROR".equalsIgnoreCase(status)
                || "CANCELLED".equalsIgnoreCase(status)
                || "CANCELED".equalsIgnoreCase(status)
                || "TIMEOUT".equalsIgnoreCase(status)
                || "TIMED_OUT".equalsIgnoreCase(status);
    }

    public boolean isTerminal() {
        return isSucceeded() || isFailed();
    }

    @Override
    public String toString() {
        return "FunctionResult{runId='" + runId + "', status='" + status + "', traceId='" + traceId + "'}";
    }
}
