package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;

/**
 * Strongly-typed property descriptor for numeric properties ({@code INTEGER}, {@code LONG}, {@code DOUBLE}).
 *
 * @param <N> boxed numeric type
 */
public final class NumberProperty<N extends Number> extends PropertyField {

    public NumberProperty(String apiName) {
        super(apiName);
    }

    public static <N extends Number> NumberProperty<N> of(String apiName) {
        return new NumberProperty<N>(apiName);
    }

    public FilterExpr eq(N value) {
        return FilterExpr.eq(getApiName(), value);
    }

    public FilterExpr ne(N value) {
        return FilterExpr.ne(getApiName(), value);
    }

    public FilterExpr gt(N value) {
        return FilterExpr.gt(getApiName(), value);
    }

    public FilterExpr gte(N value) {
        return FilterExpr.gte(getApiName(), value);
    }

    public FilterExpr lt(N value) {
        return FilterExpr.lt(getApiName(), value);
    }

    public FilterExpr lte(N value) {
        return FilterExpr.lte(getApiName(), value);
    }

    public FilterExpr in(Collection<N> values) {
        return FilterExpr.in(getApiName(), values);
    }

    @SafeVarargs
    public final FilterExpr in(N... values) {
        return FilterExpr.in(
                getApiName(),
                values == null ? Collections.<N>emptyList() : Arrays.asList(values));
    }

    public FilterExpr notIn(Collection<N> values) {
        return FilterExpr.nin(getApiName(), values);
    }

    @SafeVarargs
    public final FilterExpr notIn(N... values) {
        return FilterExpr.nin(
                getApiName(),
                values == null ? Collections.<N>emptyList() : Arrays.asList(values));
    }
}
