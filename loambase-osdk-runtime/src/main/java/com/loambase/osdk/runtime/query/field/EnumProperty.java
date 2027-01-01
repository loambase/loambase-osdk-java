package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Strongly-typed property descriptor for controlled enum properties.
 *
 * <p>Automatically extracts wire string keys via {@code keyExtractor} so callers can write
 * {@code TckEquipment.STATUS.eq(TckEquipmentStatus.RUNNING)} without calling {@code .getKey()}.</p>
 *
 * @param <E> generated enum type
 */
public final class EnumProperty<E> extends PropertyField {

    private final Function<E, String> keyExtractor;

    public EnumProperty(String apiName, Function<E, String> keyExtractor) {
        super(apiName);
        if (keyExtractor == null) {
            throw new IllegalArgumentException("keyExtractor must not be null");
        }
        this.keyExtractor = keyExtractor;
    }

    public static <E> EnumProperty<E> of(String apiName, Function<E, String> keyExtractor) {
        return new EnumProperty<E>(apiName, keyExtractor);
    }

    public FilterExpr eq(E value) {
        return FilterExpr.eq(getApiName(), extractKey(value));
    }

    public FilterExpr ne(E value) {
        return FilterExpr.ne(getApiName(), extractKey(value));
    }

    public FilterExpr in(Collection<E> values) {
        return FilterExpr.in(getApiName(), extractKeys(values));
    }

    @SafeVarargs
    public final FilterExpr in(E... values) {
        return FilterExpr.in(
                getApiName(),
                values == null ? Collections.<String>emptyList() : extractKeys(Arrays.asList(values)));
    }

    public FilterExpr notIn(Collection<E> values) {
        return FilterExpr.nin(getApiName(), extractKeys(values));
    }

    @SafeVarargs
    public final FilterExpr notIn(E... values) {
        return FilterExpr.nin(
                getApiName(),
                values == null ? Collections.<String>emptyList() : extractKeys(Arrays.asList(values)));
    }

    private String extractKey(E value) {
        return value == null ? null : keyExtractor.apply(value);
    }

    private List<String> extractKeys(Collection<E> values) {
        if (values == null || values.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> keys = new ArrayList<String>(values.size());
        for (E item : values) {
            keys.add(extractKey(item));
        }
        return keys;
    }
}
