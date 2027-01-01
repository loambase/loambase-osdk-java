package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.Collection;

/**
 * Strongly-typed property descriptor for {@code STRING} and {@code RICH_TEXT} properties.
 */
public final class StringProperty extends PropertyField {

    public StringProperty(String apiName) {
        super(apiName);
    }

    public static StringProperty of(String apiName) {
        return new StringProperty(apiName);
    }

    public FilterExpr eq(String value) {
        return FilterExpr.eq(getApiName(), value);
    }

    public FilterExpr ne(String value) {
        return FilterExpr.ne(getApiName(), value);
    }

    public FilterExpr in(Collection<String> values) {
        return FilterExpr.in(getApiName(), values);
    }

    public FilterExpr in(String... values) {
        return FilterExpr.in(getApiName(), (Object[]) values);
    }

    public FilterExpr notIn(Collection<String> values) {
        return FilterExpr.nin(getApiName(), values);
    }

    public FilterExpr notIn(String... values) {
        return FilterExpr.nin(getApiName(), (Object[]) values);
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

    public FilterExpr startsWith(String prefix) {
        return FilterExpr.startsWith(getApiName(), prefix);
    }

    public FilterExpr endsWith(String suffix) {
        return FilterExpr.endsWith(getApiName(), suffix);
    }

    public FilterExpr isEmpty() {
        return FilterExpr.isEmpty(getApiName());
    }

    public FilterExpr isNotEmpty() {
        return FilterExpr.isNotEmpty(getApiName());
    }
}
