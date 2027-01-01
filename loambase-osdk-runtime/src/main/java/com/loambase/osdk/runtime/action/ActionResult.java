package com.loambase.osdk.runtime.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable result of an Ontology Action lifecycle operation
 * ({@code validate}, {@code dryRun}, {@code stage}, {@code commit}, {@code rollback}, or {@code execute}).
 */
public final class ActionResult {

    private final boolean success;
    private final boolean staged;
    private final boolean dryRun;
    private final String runId;
    private final String status;
    private final String stageId;
    private final Object diffPreview;
    private final Object data;
    private final Object error;
    private final List<String> warnings;
    private final String traceId;
    private final Map<String, Object> raw;
    private final ObjectMapper objectMapper;

    public ActionResult(
            boolean success,
            boolean staged,
            boolean dryRun,
            String runId,
            String status,
            String stageId,
            Object diffPreview,
            Object data,
            Object error,
            List<String> warnings,
            String traceId,
            Map<String, Object> raw) {
        this(success, staged, dryRun, runId, status, stageId, diffPreview, data, error, warnings, traceId, raw, null);
    }

    public ActionResult(
            boolean success,
            boolean staged,
            boolean dryRun,
            String runId,
            String status,
            String stageId,
            Object diffPreview,
            Object data,
            Object error,
            List<String> warnings,
            String traceId,
            Map<String, Object> raw,
            ObjectMapper objectMapper) {
        this.success = success;
        this.staged = staged;
        this.dryRun = dryRun;
        this.runId = runId;
        this.status = status;
        this.stageId = stageId;
        this.diffPreview = diffPreview;
        this.data = data;
        this.error = error;
        this.warnings = warnings == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(warnings));
        this.traceId = traceId;
        this.raw = raw == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(raw));
        this.objectMapper = objectMapper;
    }

    public boolean isSuccess() {
        return success;
    }

    public boolean isStaged() {
        return staged;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public String getRunId() {
        return runId;
    }

    public String getStatus() {
        return status;
    }

    public String getStageId() {
        return stageId;
    }

    public Object getDiffPreview() {
        return diffPreview;
    }

    /**
     * Converts {@link #getDiffPreview()} into a typed Java class using the client's {@link ObjectMapper}.
     */
    public <T> T getDiffPreviewAs(Class<T> targetType) {
        return convertValue(diffPreview, targetType);
    }

    public Object getData() {
        return data;
    }

    /**
     * Converts {@link #getData()} into a typed Java class using the client's {@link ObjectMapper}.
     */
    public <T> T getDataAs(Class<T> targetType) {
        return convertValue(data, targetType);
    }

    private <T> T convertValue(Object source, Class<T> targetType) {
        if (targetType == null) {
            throw new IllegalArgumentException("targetType must not be null");
        }
        if (source == null) {
            return null;
        }
        if (targetType.isInstance(source)) {
            return targetType.cast(source);
        }
        ObjectMapper mapper = objectMapper != null ? objectMapper : LoambaseClient.createDefaultObjectMapper();
        return mapper.convertValue(source, targetType);
    }

    public Object getError() {
        return error;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public String getTraceId() {
        return traceId;
    }

    public Map<String, Object> getRaw() {
        return raw;
    }

    @Override
    public String toString() {
        return "ActionResult{runId='" + runId + "', status='" + status + "', success=" + success
                + ", staged=" + staged + ", dryRun=" + dryRun + ", traceId='" + traceId + "'}";
    }
}
