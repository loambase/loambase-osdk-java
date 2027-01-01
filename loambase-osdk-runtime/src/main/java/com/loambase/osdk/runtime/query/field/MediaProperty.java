package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;

/**
 * Strongly-typed property descriptor for {@code MEDIA_REF} and {@code MEDIA_LIST} properties.
 */
public final class MediaProperty extends PropertyField {

    public MediaProperty(String apiName) {
        super(apiName);
    }

    public static MediaProperty of(String apiName) {
        return new MediaProperty(apiName);
    }

    public FilterExpr isEmpty() {
        return FilterExpr.isEmpty(getApiName());
    }

    public FilterExpr isNotEmpty() {
        return FilterExpr.isNotEmpty(getApiName());
    }
}
