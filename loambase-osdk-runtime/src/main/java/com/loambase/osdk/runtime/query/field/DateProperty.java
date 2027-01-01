package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * Strongly-typed property descriptor for {@code DATE} ({@link java.time.LocalDate}) and
 * {@code TIMESTAMP} ({@link java.time.Instant}) properties, converting values to ISO-8601 strings
 * via {@link Object#toString()}.
 *
 * @param <D> temporal type (e.g. {@link java.time.LocalDate}, {@link java.time.Instant}, or ISO {@link String})
 */
public final class DateProperty<D> extends PropertyField {

    public DateProperty(String apiName) {
        super(apiName);
    }

    public static <D> DateProperty<D> of(String apiName) {
        return new DateProperty<D>(apiName);
    }

    public FilterExpr eq(D value) {
        return FilterExpr.eq(getApiName(), formatTemporal(value));
    }

    public FilterExpr ne(D value) {
        return FilterExpr.ne(getApiName(), formatTemporal(value));
    }

    public FilterExpr gt(D value) {
        return FilterExpr.gt(getApiName(), formatTemporal(value));
    }

    public FilterExpr gte(D value) {
        return FilterExpr.gte(getApiName(), formatTemporal(value));
    }

    public FilterExpr lt(D value) {
        return FilterExpr.lt(getApiName(), formatTemporal(value));
    }

    public FilterExpr lte(D value) {
        return FilterExpr.lte(getApiName(), formatTemporal(value));
    }

    public FilterExpr in(Collection<D> values) {
        return FilterExpr.in(getApiName(), formatTemporals(values));
    }

    @SafeVarargs
    public final FilterExpr in(D... values) {
        return FilterExpr.in(
                getApiName(),
                values == null ? Collections.<String>emptyList() : formatTemporals(Arrays.asList(values)));
    }

    public FilterExpr notIn(Collection<D> values) {
        return FilterExpr.nin(getApiName(), formatTemporals(values));
    }

    @SafeVarargs
    public final FilterExpr notIn(D... values) {
        return FilterExpr.nin(
                getApiName(),
                values == null ? Collections.<String>emptyList() : formatTemporals(Arrays.asList(values)));
    }

    private String formatTemporal(D value) {
        return value == null ? null : value.toString();
    }

    private List<String> formatTemporals(Collection<D> values) {
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> formatted = new ArrayList<String>(values.size());
        for (D item : values) {
            formatted.add(formatTemporal(item));
        }
        return formatted;
    }
}
