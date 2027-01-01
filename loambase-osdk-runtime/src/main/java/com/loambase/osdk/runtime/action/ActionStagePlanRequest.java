package com.loambase.osdk.runtime.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable request payload for staging a composite ActionPlan via {@code POST /api/v1/actions/stage-plan}.
 */
public final class ActionStagePlanRequest {

    private final String planName;
    private final String idempotencyKey;
    private final String purpose;
    private final String scenario;
    private final String decisionId;
    private final String traceId;
    private final String riskLevel;
    private final Map<String, Object> impactPreview;
    private final Boolean shadowOnly;
    private final String caseId;
    private final List<ActionStagePlanItem> actions;

    private ActionStagePlanRequest(Builder builder) {
        if (builder.actions.isEmpty()) {
            throw new IllegalArgumentException("actions must not be empty");
        }
        this.planName = builder.planName;
        this.idempotencyKey = (builder.idempotencyKey == null || builder.idempotencyKey.trim().isEmpty())
                ? UUID.randomUUID().toString()
                : builder.idempotencyKey.trim();
        this.purpose = builder.purpose;
        this.scenario = builder.scenario;
        this.decisionId = builder.decisionId;
        this.traceId = builder.traceId;
        this.riskLevel = builder.riskLevel;
        this.impactPreview = builder.impactPreview == null
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(builder.impactPreview));
        this.shadowOnly = builder.shadowOnly;
        this.caseId = builder.caseId;
        this.actions = Collections.unmodifiableList(new ArrayList<ActionStagePlanItem>(builder.actions));
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getPlanName() {
        return planName;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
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

    public Map<String, Object> getImpactPreview() {
        return impactPreview;
    }

    public Boolean getShadowOnly() {
        return shadowOnly;
    }

    public String getCaseId() {
        return caseId;
    }

    public List<ActionStagePlanItem> getActions() {
        return actions;
    }

    public Map<String, Object> toWireMap(ObjectMapper mapper) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        putIfNonNull(body, "planName", planName);
        body.put("idempotencyKey", idempotencyKey);
        putIfNonNull(body, "purpose", purpose);
        putIfNonNull(body, "scenario", scenario);
        putIfNonNull(body, "decisionId", decisionId);
        putIfNonNull(body, "traceId", traceId);
        putIfNonNull(body, "riskLevel", riskLevel);
        putIfNonNull(body, "impactPreview", impactPreview);
        putIfNonNull(body, "shadowOnly", shadowOnly);
        putIfNonNull(body, "caseId", caseId);

        List<Map<String, Object>> wireActions = new ArrayList<Map<String, Object>>(actions.size());
        for (ActionStagePlanItem item : actions) {
            wireActions.add(item.toWireMap(mapper));
        }
        body.put("actions", wireActions);
        return body;
    }

    private static void putIfNonNull(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }

    public static final class Builder {
        private String planName;
        private String idempotencyKey;
        private String purpose;
        private String scenario;
        private String decisionId;
        private String traceId;
        private String riskLevel;
        private Map<String, Object> impactPreview;
        private Boolean shadowOnly;
        private String caseId;
        private final List<ActionStagePlanItem> actions = new ArrayList<ActionStagePlanItem>();

        public Builder planName(String planName) {
            this.planName = planName;
            return this;
        }

        public Builder idempotencyKey(String idempotencyKey) {
            this.idempotencyKey = idempotencyKey;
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

        public Builder impactPreview(Map<String, Object> impactPreview) {
            this.impactPreview = impactPreview == null ? null : new LinkedHashMap<String, Object>(impactPreview);
            return this;
        }

        public Builder shadowOnly(Boolean shadowOnly) {
            this.shadowOnly = shadowOnly;
            return this;
        }

        public Builder caseId(String caseId) {
            this.caseId = caseId;
            return this;
        }

        public Builder actions(Collection<ActionStagePlanItem> actions) {
            this.actions.clear();
            if (actions != null) {
                for (ActionStagePlanItem item : actions) {
                    if (item != null) {
                        this.actions.add(item);
                    }
                }
            }
            return this;
        }

        public Builder addAction(ActionStagePlanItem item) {
            if (item != null) {
                this.actions.add(item);
            }
            return this;
        }

        public ActionStagePlanRequest build() {
            return new ActionStagePlanRequest(this);
        }
    }
}
