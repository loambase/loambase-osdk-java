package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.math.BigDecimal;
import java.util.Collection;

/**
 * Strongly-typed property descriptor for {@code DECIMAL} properties with lossless {@link BigDecimal}
 * and decimal {@link String} overloads.
 */
public final class DecimalProperty extends PropertyField {

    public DecimalProperty(String apiName) {
        super(apiName);
    }

    public static DecimalProperty of(String apiName) {
        return new DecimalProperty(apiName);
    }

    public FilterExpr eq(BigDecimal value) {
        return FilterExpr.eq(getApiName(), value);
    }

    public FilterExpr eq(String value) {
        return FilterExpr.eq(getApiName(), value);
    }

    public FilterExpr ne(BigDecimal value) {
        return FilterExpr.ne(getApiName(), value);
    }

    public FilterExpr ne(String value) {
        return FilterExpr.ne(getApiName(), value);
    }

    public FilterExpr gt(BigDecimal value) {
        return FilterExpr.gt(getApiName(), value);
    }

    public FilterExpr gt(String value) {
        return FilterExpr.gt(getApiName(), value);
    }

    public FilterExpr gte(BigDecimal value) {
        return FilterExpr.gte(getApiName(), value);
    }

    public FilterExpr gte(String value) {
        return FilterExpr.gte(getApiName(), value);
    }

    public FilterExpr lt(BigDecimal value) {
        return FilterExpr.lt(getApiName(), value);
    }

    public FilterExpr lt(String value) {
        return FilterExpr.lt(getApiName(), value);
    }

    public FilterExpr lte(BigDecimal value) {
        return FilterExpr.lte(getApiName(), value);
    }

    public FilterExpr lte(String value) {
        return FilterExpr.lte(getApiName(), value);
    }

    public FilterExpr in(Collection<?> values) {
        return FilterExpr.in(getApiName(), values);
    }

    public FilterExpr in(BigDecimal... values) {
        return FilterExpr.in(getApiName(), (Object[]) values);
    }

    public FilterExpr in(String... values) {
        return FilterExpr.in(getApiName(), (Object[]) values);
    }

    public FilterExpr notIn(Collection<?> values) {
        return FilterExpr.nin(getApiName(), values);
    }

    public FilterExpr notIn(BigDecimal... values) {
        return FilterExpr.nin(getApiName(), (Object[]) values);
    }

    public FilterExpr notIn(String... values) {
        return FilterExpr.nin(getApiName(), (Object[]) values);
    }
}
