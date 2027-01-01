package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;

/**
 * Strongly-typed property descriptor for {@code ARRAY} properties.
 */
public final class ArrayProperty extends PropertyField {

    public ArrayProperty(String apiName) {
        super(apiName);
    }

    public static ArrayProperty of(String apiName) {
        return new ArrayProperty(apiName);
    }

    public FilterExpr contains(String value) {
        return FilterExpr.contains(getApiName(), value);
    }

    public FilterExpr isEmpty() {
        return FilterExpr.isEmpty(getApiName());
    }

    public FilterExpr isNotEmpty() {
        return FilterExpr.isNotEmpty(getApiName());
    }
}
