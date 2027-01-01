package com.loambase.osdk.runtime.mutation;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single item in a {@link BatchWriteRequest}.
 */
public final class BatchWriteItem {

    private final String primaryKeyValue;
    private final Object properties;

    private BatchWriteItem(String primaryKeyValue, Object properties) {
        this.primaryKeyValue = (primaryKeyValue == null || primaryKeyValue.trim().isEmpty())
                ? null
                : primaryKeyValue;
        this.properties = properties;
    }

    public static BatchWriteItem ofProperties(Object properties) {
        if (properties == null) {
            throw new IllegalArgumentException("properties must not be null");
        }
        return new BatchWriteItem(null, properties);
    }

    public static BatchWriteItem ofPrimaryKeyAndProperties(String primaryKeyValue, Object properties) {
        if (primaryKeyValue == null || primaryKeyValue.trim().isEmpty()) {
            throw new IllegalArgumentException("primaryKeyValue must not be null or empty");
        }
        if (properties == null) {
            throw new IllegalArgumentException("properties must not be null");
        }
        return new BatchWriteItem(primaryKeyValue, properties);
    }

    public static BatchWriteItem ofPrimaryKey(String primaryKeyValue) {
        if (primaryKeyValue == null || primaryKeyValue.trim().isEmpty()) {
            throw new IllegalArgumentException("primaryKeyValue must not be null or empty");
        }
        return new BatchWriteItem(primaryKeyValue, null);
    }

    public String getPrimaryKeyValue() {
        return primaryKeyValue;
    }

    public Object getProperties() {
        return properties;
    }

    /**
     * Serializes this batch item into the wire payload map expected by {@code :batch-write}.
     */
    public Map<String, Object> toWireMap(ObjectMapper mapper) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (primaryKeyValue != null) {
            map.put("primaryKeyValue", primaryKeyValue);
        }
        if (properties != null) {
            map.put("propertiesByPropertyApiName", MutationSnapshotHelper.toPropertyMap(properties, mapper));
        }
        return map;
    }
}
