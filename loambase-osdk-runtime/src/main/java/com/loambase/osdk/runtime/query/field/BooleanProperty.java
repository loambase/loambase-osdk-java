package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;

/**
 * Strongly-typed property descriptor for {@code BOOLEAN} properties.
 */
public final class BooleanProperty extends PropertyField {

    public BooleanProperty(String apiName) {
        super(apiName);
    }

    public static BooleanProperty of(String apiName) {
        return new BooleanProperty(apiName);
    }

    public FilterExpr eq(boolean value) {
        return FilterExpr.eq(getApiName(), Boolean.valueOf(value));
    }

    public FilterExpr eq(Boolean value) {
        return FilterExpr.eq(getApiName(), value);
    }

    public FilterExpr ne(boolean value) {
        return FilterExpr.ne(getApiName(), Boolean.valueOf(value));
    }

    public FilterExpr ne(Boolean value) {
        return FilterExpr.ne(getApiName(), value);
    }

    public FilterExpr isTrue() {
        return FilterExpr.eq(getApiName(), Boolean.TRUE);
    }

    public FilterExpr isFalse() {
        return FilterExpr.eq(getApiName(), Boolean.FALSE);
    }
}
