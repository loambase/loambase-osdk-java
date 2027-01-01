package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;

/**
 * Strongly-typed property descriptor for {@code STRUCT} / JSON object properties.
 */
public final class StructProperty extends PropertyField {

    public StructProperty(String apiName) {
        super(apiName);
    }

    public static StructProperty of(String apiName) {
        return new StructProperty(apiName);
    }

    public FilterExpr contains(String value) {
        return FilterExpr.contains(getApiName(), value);
    }

    public FilterExpr like(String pattern) {
        return FilterExpr.like(getApiName(), pattern);
    }

    public FilterExpr ilike(String pattern) {
        return FilterExpr.ilike(getApiName(), pattern);
    }
}
