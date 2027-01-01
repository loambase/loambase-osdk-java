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

/**
 * Single action item inside a composite {@link ActionStagePlanRequest}.
 */
public final class ActionStagePlanItem {

    private final String objectName;
    private final String actionName;
    private final String primaryKeyValue;
    private final List<String> primaryKeyValues;
    private final Map<String, Object> input;
    private final Object typedInput;
    private final String purpose;
    private final String riskLevel;

    private ActionStagePlanItem(Builder builder) {
        if (builder.objectName == null || builder.objectName.trim().isEmpty()) {
            throw new IllegalArgumentException("objectName must not be null or empty");
        }
        if (builder.actionName == null || builder.actionName.trim().isEmpty()) {
            throw new IllegalArgumentException("actionName must not be null or empty");
        }
        this.objectName = builder.objectName.trim();
        this.actionName = builder.actionName.trim();
        this.primaryKeyValue = builder.primaryKeyValue;
        this.primaryKeyValues = builder.primaryKeyValues == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(builder.primaryKeyValues));
        this.input = Collections.unmodifiableMap(new LinkedHashMap<String, Object>(builder.input));
        this.typedInput = builder.typedInput;
        this.purpose = builder.purpose;
        this.riskLevel = builder.riskLevel;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getObjectName() {
        return objectName;
    }

    public String getActionName() {
        return actionName;
    }

    public String getPrimaryKeyValue() {
        return primaryKeyValue;
    }

    public List<String> getPrimaryKeyValues() {
        return primaryKeyValues;
    }

    public Map<String, Object> getInput() {
        return input;
    }

    public Object getTypedInput() {
        return typedInput;
    }

    public String getPurpose() {
        return purpose;
    }

    public String getRiskLevel() {
        return riskLevel;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> toWireMap(ObjectMapper mapper) {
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
        body.put("objectName", objectName);
        body.put("actionName", actionName);
        if (primaryKeyValue != null) {
            body.put("primaryKeyValue", primaryKeyValue);
        }
        if (!primaryKeyValues.isEmpty()) {
            body.put("primaryKeyValues", primaryKeyValues);
        }
        body.put("input", effectiveInput);
        if (purpose != null) {
            body.put("purpose", purpose);
        }
        if (riskLevel != null) {
            body.put("riskLevel", riskLevel);
        }
        return body;
    }

    public static final class Builder {
        private String objectName;
        private String actionName;
        private String primaryKeyValue;
        private List<String> primaryKeyValues;
        private final Map<String, Object> input = new LinkedHashMap<String, Object>();
        private Object typedInput;
        private String purpose;
        private String riskLevel;

        public Builder objectName(String objectName) {
            this.objectName = objectName;
            return this;
        }

        public Builder actionName(String actionName) {
            this.actionName = actionName;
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

        public Builder input(Map<String, Object> input) {
            this.typedInput = null;
            this.input.clear();
            if (input != null) {
                this.input.putAll(input);
            }
            return this;
        }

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

        public Builder purpose(String purpose) {
            this.purpose = purpose;
            return this;
        }

        public Builder riskLevel(String riskLevel) {
            this.riskLevel = riskLevel;
            return this;
        }

        public ActionStagePlanItem build() {
            return new ActionStagePlanItem(this);
        }
    }
}
