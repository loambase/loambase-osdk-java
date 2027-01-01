package com.loambase.osdk.runtime.types;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

/**
 * Metadata descriptor for a workspace or system semantic ValueType (e.g. {@code sys.currency_cny}).
 *
 * <p>Supports deserialization from both the real backend {@code ValueTypeSpecDTO} (where {@code unit}
 * is a JSON object {@code { "symbol": "¥", "dimension": "CURRENCY", ... }} and {@code polarity} is
 * nested under {@code semantics}) as well as flat legacy descriptors.</p>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class ValueTypeMeta {

    private final String name;
    private final String apiName;
    private final String displayName;
    private final String baseType;
    private final String unit;
    private final String dimension;
    private final String polarity;
    private final Double minVal;
    private final Double maxVal;
    private final String description;

    public ValueTypeMeta(
            String name,
            String unit,
            String dimension,
            String polarity,
            Double minVal,
            Double maxVal,
            String description) {
        this(name, name, null, null, unit, dimension, polarity, minVal, maxVal, description);
    }

    public ValueTypeMeta(String name, String unit) {
        this(name, name, null, null, unit, null, null, null, null, null);
    }

    public ValueTypeMeta(
            String name,
            String apiName,
            String displayName,
            String baseType,
            String unit,
            String dimension,
            String polarity,
            Double minVal,
            Double maxVal,
            String description) {
        String effectiveApi = trimToNull(apiName);
        String effectiveName = trimToNull(name);
        if (effectiveName == null) {
            effectiveName = effectiveApi;
        }
        if (effectiveApi == null) {
            effectiveApi = effectiveName;
        }
        this.name = effectiveName;
        this.apiName = effectiveApi;
        this.displayName = displayName;
        this.baseType = baseType;
        this.unit = unit;
        this.dimension = dimension;
        this.polarity = polarity;
        this.minVal = minVal;
        this.maxVal = maxVal;
        this.description = description;
    }

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static ValueTypeMeta fromJson(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            return new ValueTypeMeta(null, null);
        }

        String apiName = firstNonBlankText(node, "apiName", "api_name");
        String rawName = firstNonBlankText(node, "name");
        String effectiveName = apiName != null ? apiName : rawName;
        if (apiName == null) {
            apiName = rawName;
        }

        String displayName = firstNonBlankText(node, "displayName", "display_name");
        String baseType = firstNonBlankText(node, "baseType", "base_type");
        String description = firstNonBlankText(node, "description");

        String unit = null;
        String unitDimension = null;
        JsonNode unitNode = node.get("unit");
        if (unitNode != null && !unitNode.isNull()) {
            if (unitNode.isTextual()) {
                unit = unitNode.asText();
            } else if (unitNode.isObject()) {
                unit = firstNonBlankText(unitNode, "symbol", "code", "name");
                unitDimension = firstNonBlankText(unitNode, "dimension");
            }
        }

        String dimension = firstNonBlankText(node, "dimension");
        if (dimension == null) {
            dimension = unitDimension;
        }

        String polarity = firstNonBlankText(node, "polarity");
        if (polarity == null) {
            JsonNode semanticsNode = node.get("semantics");
            if (semanticsNode != null && semanticsNode.isObject()) {
                polarity = firstNonBlankText(semanticsNode, "polarity");
            }
        }

        Double minVal = firstDouble(node, "minVal", "min_val");
        Double maxVal = firstDouble(node, "maxVal", "max_val");
        JsonNode validationNode = node.get("validation");
        if (validationNode != null && validationNode.isObject()) {
            if (minVal == null) {
                minVal = firstDouble(validationNode, "min");
            }
            if (maxVal == null) {
                maxVal = firstDouble(validationNode, "max");
            }
        }

        return new ValueTypeMeta(
                effectiveName,
                apiName,
                displayName,
                baseType,
                unit,
                dimension,
                polarity,
                minVal,
                maxVal,
                description);
    }

    public String getName() {
        return name;
    }

    public String getApiName() {
        return apiName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getBaseType() {
        return baseType;
    }

    public String getUnit() {
        return unit;
    }

    public String getDimension() {
        return dimension;
    }

    public String getPolarity() {
        return polarity;
    }

    public Double getMinVal() {
        return minVal;
    }

    public Double getMaxVal() {
        return maxVal;
    }

    public String getDescription() {
        return description;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String firstNonBlankText(JsonNode node, String... fields) {
        if (node == null || !node.isObject()) {
            return null;
        }
        for (String field : fields) {
            JsonNode v = node.get(field);
            if (v != null && !v.isNull() && v.isValueNode()) {
                String text = trimToNull(v.asText());
                if (text != null) {
                    return text;
                }
            }
        }
        return null;
    }

    private static Double firstDouble(JsonNode node, String... fields) {
        if (node == null || !node.isObject()) {
            return null;
        }
        for (String field : fields) {
            JsonNode v = node.get(field);
            if (v != null && !v.isNull()) {
                if (v.isNumber()) {
                    return Double.valueOf(v.asDouble());
                }
                if (v.isTextual()) {
                    String s = v.asText().trim();
                    if (!s.isEmpty()) {
                        try {
                            return Double.valueOf(Double.parseDouble(s));
                        } catch (NumberFormatException ignored) {
                            // fall through
                        }
                    }
                }
            }
        }
        return null;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ValueTypeMeta)) {
            return false;
        }
        ValueTypeMeta that = (ValueTypeMeta) o;
        return Objects.equals(name, that.name)
                && Objects.equals(apiName, that.apiName)
                && Objects.equals(displayName, that.displayName)
                && Objects.equals(baseType, that.baseType)
                && Objects.equals(unit, that.unit)
                && Objects.equals(dimension, that.dimension)
                && Objects.equals(polarity, that.polarity)
                && Objects.equals(minVal, that.minVal)
                && Objects.equals(maxVal, that.maxVal)
                && Objects.equals(description, that.description);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, apiName, displayName, baseType, unit, dimension, polarity, minVal, maxVal, description);
    }

    @Override
    public String toString() {
        return "ValueTypeMeta{name='" + name + "', unit='" + unit + "'}";
    }
}
