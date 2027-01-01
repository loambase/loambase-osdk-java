package com.loambase.osdk.runtime.query;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable sort specification for ontology queries.
 */
public final class SortSpec {

    public enum Direction {
        ASC,
        DESC
    }

    private final String propertyApiName;
    private final Direction direction;

    public SortSpec(String propertyApiName, Direction direction) {
        if (propertyApiName == null || propertyApiName.trim().isEmpty()) {
            throw new IllegalArgumentException("propertyApiName must not be null or empty");
        }
        this.propertyApiName = propertyApiName;
        this.direction = direction == null ? Direction.ASC : direction;
    }

    public static SortSpec asc(String propertyApiName) {
        return new SortSpec(propertyApiName, Direction.ASC);
    }

    public static SortSpec desc(String propertyApiName) {
        return new SortSpec(propertyApiName, Direction.DESC);
    }

    public static SortSpec of(String propertyApiName, Direction direction) {
        return new SortSpec(propertyApiName, direction);
    }

    public String getPropertyApiName() {
        return propertyApiName;
    }

    public Direction getDirection() {
        return direction;
    }

    public Map<String, Object> toWireMap() {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("propertyApiName", propertyApiName);
        map.put("direction", direction.name());
        return map;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SortSpec)) {
            return false;
        }
        SortSpec sortSpec = (SortSpec) o;
        return Objects.equals(propertyApiName, sortSpec.propertyApiName)
                && direction == sortSpec.direction;
    }

    @Override
    public int hashCode() {
        return Objects.hash(propertyApiName, direction);
    }

    @Override
    public String toString() {
        return propertyApiName + " " + direction;
    }
}
