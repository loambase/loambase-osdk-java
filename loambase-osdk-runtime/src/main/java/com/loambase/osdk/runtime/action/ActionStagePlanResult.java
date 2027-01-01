package com.loambase.osdk.runtime.action;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable result returned by composite ActionPlan operations
 * ({@code stagePlan}, {@code commitPlan}, and {@code rollbackPlan}).
 */
public final class ActionStagePlanResult {

    private final String stageId;
    private final String planName;
    private final String status;
    private final int actionCount;
    private final List<String> runIds;
    private final List<ActionResult> runs;
    private final List<Map<String, Object>> combinedDiffPreview;
    private final Map<String, Object> impactPreview;
    private final List<String> warnings;
    private final Map<String, Object> raw;

    public ActionStagePlanResult(
            String stageId,
            String planName,
            String status,
            int actionCount,
            List<String> runIds,
            List<ActionResult> runs,
            List<Map<String, Object>> combinedDiffPreview,
            Map<String, Object> impactPreview,
            List<String> warnings,
            Map<String, Object> raw) {
        this.stageId = stageId;
        this.planName = planName;
        this.status = status;
        this.actionCount = actionCount;
        this.runIds = runIds == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(runIds));
        this.runs = runs == null
                ? Collections.<ActionResult>emptyList()
                : Collections.unmodifiableList(new ArrayList<ActionResult>(runs));
        this.combinedDiffPreview = combinedDiffPreview == null
                ? Collections.<Map<String, Object>>emptyList()
                : Collections.unmodifiableList(new ArrayList<Map<String, Object>>(combinedDiffPreview));
        this.impactPreview = impactPreview == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(impactPreview));
        this.warnings = warnings == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(warnings));
        this.raw = raw == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(raw));
    }

    public String getStageId() {
        return stageId;
    }

    public String getPlanName() {
        return planName;
    }

    public String getStatus() {
        return status;
    }

    public int getActionCount() {
        return actionCount;
    }

    public List<String> getRunIds() {
        return runIds;
    }

    public List<ActionResult> getRuns() {
        return runs;
    }

    public List<Map<String, Object>> getCombinedDiffPreview() {
        return combinedDiffPreview;
    }

    public Map<String, Object> getImpactPreview() {
        return impactPreview;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public Map<String, Object> getRaw() {
        return raw;
    }

    public boolean isStaged() {
        return "STAGED".equalsIgnoreCase(status);
    }

    public boolean isCommitted() {
        return "COMMITTED".equalsIgnoreCase(status);
    }

    public boolean isRolledBack() {
        return "ROLLED_BACK".equalsIgnoreCase(status);
    }

    @Override
    public String toString() {
        return "ActionStagePlanResult{stageId='" + stageId
                + "', planName='" + planName
                + "', status='" + status
                + "', actionCount=" + actionCount + "}";
    }
}
