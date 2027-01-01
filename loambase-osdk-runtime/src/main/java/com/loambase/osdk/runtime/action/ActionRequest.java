package com.loambase.osdk.runtime.action;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable request payload for executing, validating, dry-running, or staging an Ontology Action.
 */
public final class ActionRequest {

    private final Map<String, Object> input;
    private final Object typedInput;
    private final String idempotencyKey;
    private final String primaryKeyValue;
    private final List<String> primaryKeyValues;
    private final String executionMode;
    private final String stageId;
    private final String parentRunId;
    private final String actorId;
    private final String actorType;
    private final String purpose;
    private final String scenario;
    private final String decisionId;
    private final String traceId;
    private final String riskLevel;

    private ActionRequest(Builder builder) {
        this.input = builder.input == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(builder.input));
        this.typedInput = builder.typedInput;
        this.idempotencyKey = (builder.idempotencyKey == null || builder.idempotencyKey.trim().isEmpty())
                ? UUID.randomUUID().toString()
                : builder.idempotencyKey.trim();
        this.primaryKeyValue = builder.primaryKeyValue;
        this.primaryKeyValues = builder.primaryKeyValues == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(builder.primaryKeyValues));
        this.executionMode = builder.executionMode;
        this.stageId = builder.stageId;
        this.parentRunId = builder.parentRunId;
        this.actorId = builder.actorId;
        this.actorType = builder.actorType;
        this.purpose = builder.purpose;
        this.scenario = builder.scenario;
        this.decisionId = builder.decisionId;
        this.traceId = builder.traceId;
        this.riskLevel = builder.riskLevel;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static ActionRequest of(Map<String, Object> input) {
        return builder().input(input).build();
    }

    public static ActionRequest of(Object typedInput) {
        return builder().input(typedInput).build();
    }

    public Map<String, Object> getInput() {
        return input;
    }

    /**
     * Returns the optional strongly-typed input POJO/record configured via {@link Builder#input(Object)},
     * or {@code null} when only map parameters were supplied.
     */
    public Object getTypedInput() {
        return typedInput;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getPrimaryKeyValue() {
        return primaryKeyValue;
    }

    public List<String> getPrimaryKeyValues() {
        return primaryKeyValues;
    }

    public String getExecutionMode() {
        return executionMode;
    }

    public String getStageId() {
        return stageId;
    }

    public String getParentRunId() {
        return parentRunId;
    }

    public String getActorId() {
        return actorId;
    }

    public String getActorType() {
        return actorType;
    }

    public String getPurpose() {
        return purpose;
    }

    public String getScenario() {
        return scenario;
    }

    public String getDecisionId() {
        return decisionId;
    }

    public String getTraceId() {
        return traceId;
    }

    public String getRiskLevel() {
        return riskLevel;
    }

    public Map<String, Object> toWireMap(boolean forceDryRun) {
        return toWireMap(forceDryRun, null);
    }

    /**
     * Converts this action request into its JSON wire map using the supplied {@link ObjectMapper}.
     * When {@link #getTypedInput()} is non-null, it is serialized to a map and any explicit
     * {@link Builder#param(String, Object)} overrides are merged on top.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> toWireMap(boolean forceDryRun, ObjectMapper mapper) {
        Map<String, Object> effectiveInput;
        if (typedInput != null) {
            Map<String, Object> merged;
            if (typedInput instanceof Map) {
                merged = new LinkedHashMap<String, Object>((Map<String, Object>) typedInput);
            } else {
                ObjectMapper effectiveMapper = mapper != null ? mapper : LoambaseClient.createDefaultObjectMapper();
                Map<String, Object> converted = effectiveMapper.convertValue(
                        typedInput,
                        new TypeReference<Map<String, Object>>() {});
                merged = converted == null
                        ? new LinkedHashMap<String, Object>()
                        : new LinkedHashMap<String, Object>(converted);
            }
            if (!input.isEmpty()) {
                merged.putAll(input);
            }
            effectiveInput = merged;
        } else {
            effectiveInput = input;
        }

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("input", effectiveInput);
        body.put("idempotencyKey", idempotencyKey);
        if (primaryKeyValue != null) {
            body.put("primaryKeyValue", primaryKeyValue);
        }
        if (!primaryKeyValues.isEmpty()) {
            body.put("primaryKeyValues", primaryKeyValues);
        }
        if (forceDryRun) {
            body.put("dryRun", Boolean.TRUE);
        }
        putIfNonNull(body, "executionMode", executionMode);
        putIfNonNull(body, "stageId", stageId);
        putIfNonNull(body, "parentRunId", parentRunId);
        putIfNonNull(body, "actorId", actorId);
        putIfNonNull(body, "actorType", actorType);
        putIfNonNull(body, "purpose", purpose);
        putIfNonNull(body, "scenario", scenario);
        putIfNonNull(body, "decisionId", decisionId);
        putIfNonNull(body, "traceId", traceId);
        putIfNonNull(body, "riskLevel", riskLevel);
        return body;
    }

    private static void putIfNonNull(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    public static final class Builder {
        private final Map<String, Object> input = new LinkedHashMap<String, Object>();
        private Object typedInput;
        private String idempotencyKey;
        private String primaryKeyValue;
        private List<String> primaryKeyValues;
        private String executionMode;
        private String stageId;
        private String parentRunId;
        private String actorId;
        private String actorType;
        private String purpose;
        private String scenario;
        private String decisionId;
        private String traceId;
        private String riskLevel;

        public Builder input(Map<String, Object> input) {
            this.typedInput = null;
            this.input.clear();
            if (input != null) {
                this.input.putAll(input);
            }
            return this;
        }

        /**
         * Sets a strongly-typed input POJO or record to be serialized into the action {@code input} payload.
         * Explicit {@link #param(String, Object)} entries are preserved and merged on top during serialization.
         */
        public Builder input(Object typedInput) {
            this.typedInput = typedInput;
            return this;
        }

        public Builder param(String key, Object value) {
            if (key != null) {
                this.input.put(key, value);
            }
            return this;
        }

        public Builder idempotencyKey(String idempotencyKey) {
            this.idempotencyKey = idempotencyKey;
            return this;
        }

        public Builder primaryKeyValue(String primaryKeyValue) {
            this.primaryKeyValue = primaryKeyValue;
            return this;
        }

        public Builder primaryKeyValues(Collection<String> primaryKeyValues) {
            this.primaryKeyValues = primaryKeyValues == null ? null : new ArrayList<String>(primaryKeyValues);
            return this;
        }

        public Builder executionMode(String executionMode) {
            this.executionMode = executionMode;
            return this;
        }

        public Builder stageId(String stageId) {
            this.stageId = stageId;
            return this;
        }

        public Builder parentRunId(String parentRunId) {
            this.parentRunId = parentRunId;
            return this;
        }

        public Builder actorId(String actorId) {
            this.actorId = actorId;
            return this;
        }

        public Builder actorType(String actorType) {
            this.actorType = actorType;
            return this;
        }

        public Builder purpose(String purpose) {
            this.purpose = purpose;
            return this;
        }

        public Builder scenario(String scenario) {
            this.scenario = scenario;
            return this;
        }

        public Builder decisionId(String decisionId) {
            this.decisionId = decisionId;
            return this;
        }

        public Builder traceId(String traceId) {
            this.traceId = traceId;
            return this;
        }

        public Builder riskLevel(String riskLevel) {
            this.riskLevel = riskLevel;
            return this;
        }

        public ActionRequest build() {
            return new ActionRequest(this);
        }
    }
}
