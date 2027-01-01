package com.loambase.osdk.runtime.decision;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Typed representation of the real backend {@code DecisionVerdictDTO} with backward-compatible
 * {@link #getVerdict()} normalization.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class DecisionVerdict {

    private static final ObjectMapper DEFAULT_MAPPER = LoambaseClient.createDefaultObjectMapper();

    private final String modelApiName;
    private final Long modelVersion;
    private final String mode;
    private final String targetObject;
    private final String objectId;
    private final String status;
    private final boolean gateTriggeredFlag;
    private final Map<String, Object> gateTriggered;
    private final Map<String, Object> primary;
    private final List<Map<String, Object>> hits;
    private final Double totalScore;
    private final String grade;
    private final String gradeLabel;
    private final String explicitVerdict;
    private final Map<String, Object> raw;

    public DecisionVerdict(
            String modelApiName,
            Long modelVersion,
            String mode,
            String targetObject,
            String objectId,
            String status,
            boolean gateTriggeredFlag,
            Map<String, Object> gateTriggered,
            Map<String, Object> primary,
            List<Map<String, Object>> hits,
            Double totalScore,
            String grade,
            String gradeLabel,
            String explicitVerdict,
            Map<String, Object> raw) {
        this.modelApiName = modelApiName;
        this.modelVersion = modelVersion;
        this.mode = mode;
        this.targetObject = targetObject;
        this.objectId = objectId;
        this.status = status;
        this.gateTriggeredFlag = gateTriggeredFlag;
        this.gateTriggered = gateTriggered == null
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(gateTriggered));
        this.primary = primary == null
                ? null
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(primary));
        this.hits = hits == null
                ? Collections.<Map<String, Object>>emptyList()
                : Collections.unmodifiableList(new ArrayList<Map<String, Object>>(hits));
        this.totalScore = totalScore;
        this.grade = grade;
        this.gradeLabel = gradeLabel;
        this.explicitVerdict = explicitVerdict;
        this.raw = raw == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(raw));
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static DecisionVerdict fromJson(JsonNode node) {
        return fromJson(node, DEFAULT_MAPPER);
    }

    public static DecisionVerdict fromJson(JsonNode node, ObjectMapper mapper) {
        ObjectMapper effectiveMapper = mapper != null ? mapper : DEFAULT_MAPPER;
        if (node == null || node.isNull() || !node.isObject()) {
            return new DecisionVerdict(
                    null, null, null, null, null, null, false,
                    null, null, Collections.<Map<String, Object>>emptyList(),
                    null, null, null, null, Collections.<String, Object>emptyMap());
        }

        Map<String, Object> rawMap = effectiveMapper.convertValue(
                node,
                new TypeReference<Map<String, Object>>() {});
        String modelApiName = textOrNull(node, "modelApiName");
        Long modelVersion = (node.has("modelVersion") && node.get("modelVersion").isNumber())
                ? Long.valueOf(node.get("modelVersion").asLong())
                : null;
        String mode = textOrNull(node, "mode");
        String targetObject = textOrNull(node, "targetObject");
        String objectId = textOrNull(node, "objectId");
        String status = textOrNull(node, "status");
        String explicitVerdict = textOrNull(node, "verdict");
        if (explicitVerdict == null) {
            explicitVerdict = textOrNull(node, "decision");
        }

        boolean gateFlag = false;
        Map<String, Object> gateMap = null;
        JsonNode gateNode = node.get("gateTriggered");
        if (gateNode != null && !gateNode.isNull()) {
            if (gateNode.isObject()) {
                gateFlag = true;
                gateMap = effectiveMapper.convertValue(gateNode, new TypeReference<Map<String, Object>>() {});
            } else if (gateNode.isBoolean()) {
                gateFlag = gateNode.asBoolean();
            }
        }
        if ("GATE_SHORT_CIRCUIT".equalsIgnoreCase(status)) {
            gateFlag = true;
        }

        Map<String, Object> primaryMap = null;
        JsonNode primaryNode = node.get("primary");
        if (primaryNode != null && primaryNode.isObject()) {
            primaryMap = effectiveMapper.convertValue(primaryNode, new TypeReference<Map<String, Object>>() {});
        }

        List<Map<String, Object>> hitsList = new ArrayList<Map<String, Object>>();
        JsonNode hitsNode = node.get("hits");
        if (hitsNode != null && hitsNode.isArray()) {
            for (JsonNode hit : hitsNode) {
                if (hit != null && hit.isObject()) {
                    hitsList.add(effectiveMapper.convertValue(hit, new TypeReference<Map<String, Object>>() {}));
                }
            }
        }

        Double totalScore = (node.has("totalScore") && node.get("totalScore").isNumber())
                ? Double.valueOf(node.get("totalScore").asDouble())
                : null;
        String grade = textOrNull(node, "grade");
        String gradeLabel = textOrNull(node, "gradeLabel");

        return new DecisionVerdict(
                modelApiName,
                modelVersion,
                mode,
                targetObject,
                objectId,
                status,
                gateFlag,
                gateMap,
                primaryMap,
                hitsList,
                totalScore,
                grade,
                gradeLabel,
                explicitVerdict,
                rawMap);
    }

    public String getModelApiName() {
        return modelApiName;
    }

    public Long getModelVersion() {
        return modelVersion;
    }

    public String getMode() {
        return mode;
    }

    public String getTargetObject() {
        return targetObject;
    }

    public String getObjectId() {
        return objectId;
    }

    public String getStatus() {
        return status;
    }

    public boolean isGateTriggered() {
        return gateTriggeredFlag;
    }

    public Map<String, Object> getGateTriggered() {
        return gateTriggered;
    }

    public Map<String, Object> getPrimary() {
        return primary;
    }

    public List<Map<String, Object>> getHits() {
        return hits;
    }

    public Double getTotalScore() {
        return totalScore;
    }

    public String getGrade() {
        return grade;
    }

    public String getGradeLabel() {
        return gradeLabel;
    }

    /**
     * Returns a backward-compatible verdict string: explicit {@code verdict}/{@code decision} if present,
     * else {@code "BLOCK"} when a gate triggered or {@code status == "GATE_SHORT_CIRCUIT"}, else
     * {@code "PASS"} for {@code DECIDED}/{@code NO_MATCH}/{@code PASS}/{@code PASSED}, or {@code status}.
     */
    public String getVerdict() {
        return resolveVerdict(explicitVerdict, gateTriggeredFlag, status);
    }

    public Map<String, Object> getRaw() {
        return raw;
    }

    static String resolveVerdict(String explicitVerdict, boolean gateTriggered, String status) {
        if (explicitVerdict != null && !explicitVerdict.trim().isEmpty()) {
            return explicitVerdict.trim();
        }
        if (gateTriggered || "GATE_SHORT_CIRCUIT".equalsIgnoreCase(status)) {
            return "BLOCK";
        }
        if (status != null && !status.trim().isEmpty()) {
            String trimmed = status.trim();
            if ("DECIDED".equalsIgnoreCase(trimmed)
                    || "NO_MATCH".equalsIgnoreCase(trimmed)
                    || "PASS".equalsIgnoreCase(trimmed)
                    || "PASSED".equalsIgnoreCase(trimmed)) {
                return "PASS";
            }
            return trimmed;
        }
        return null;
    }

    private static String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText();
        return (text == null || text.trim().isEmpty()) ? null : text.trim();
    }

    @Override
    public String toString() {
        return "DecisionVerdict{modelApiName='" + modelApiName
                + "', status='" + status
                + "', gateTriggered=" + gateTriggeredFlag
                + ", verdict='" + getVerdict() + "'}";
    }
}
