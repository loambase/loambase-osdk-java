package com.loambase.osdk.runtime.types;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Objects;

/**
 * Immutable result returned by {@code POST /api/v1/ontology/value-types:convert-unit}.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class UnitConversionResult {

    private final String fromValueType;
    private final String toValueType;
    private final String dimension;
    private final Double sourceValue;
    private final String sourceSymbol;
    private final Double convertedValue;
    private final String targetSymbol;

    @JsonCreator
    public UnitConversionResult(
            @JsonProperty("fromValueType") @JsonAlias("from_value_type") String fromValueType,
            @JsonProperty("toValueType") @JsonAlias("to_value_type") String toValueType,
            @JsonProperty("dimension") String dimension,
            @JsonProperty("sourceValue") @JsonAlias({"inputValue", "source_value", "input_value"}) Double sourceValue,
            @JsonProperty("sourceSymbol") @JsonAlias("source_symbol") String sourceSymbol,
            @JsonProperty("convertedValue") @JsonAlias("converted_value") Double convertedValue,
            @JsonProperty("targetSymbol") @JsonAlias("target_symbol") String targetSymbol) {
        this.fromValueType = fromValueType;
        this.toValueType = toValueType;
        this.dimension = dimension;
        this.sourceValue = sourceValue;
        this.sourceSymbol = sourceSymbol;
        this.convertedValue = convertedValue;
        this.targetSymbol = targetSymbol;
    }

    public String getFromValueType() {
        return fromValueType;
    }

    public String getToValueType() {
        return toValueType;
    }

    public String getDimension() {
        return dimension;
    }

    public Double getSourceValue() {
        return sourceValue;
    }

    public String getSourceSymbol() {
        return sourceSymbol;
    }

    public Double getConvertedValue() {
        return convertedValue;
    }

    public String getTargetSymbol() {
        return targetSymbol;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof UnitConversionResult)) {
            return false;
        }
        UnitConversionResult that = (UnitConversionResult) o;
        return Objects.equals(fromValueType, that.fromValueType)
                && Objects.equals(toValueType, that.toValueType)
                && Objects.equals(dimension, that.dimension)
                && Objects.equals(sourceValue, that.sourceValue)
                && Objects.equals(sourceSymbol, that.sourceSymbol)
                && Objects.equals(convertedValue, that.convertedValue)
                && Objects.equals(targetSymbol, that.targetSymbol);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                fromValueType, toValueType, dimension, sourceValue, sourceSymbol, convertedValue, targetSymbol);
    }

    @Override
    public String toString() {
        return "UnitConversionResult{fromValueType='" + fromValueType
                + "', toValueType='" + toValueType
                + "', dimension='" + dimension
                + "', sourceValue=" + sourceValue
                + ", convertedValue=" + convertedValue + "}";
    }
}
