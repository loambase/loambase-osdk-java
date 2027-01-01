package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import com.loambase.osdk.runtime.query.SortSpec;
import java.util.Objects;

/**
 * Base class for QueryDSL-style strongly-typed Ontology property descriptors.
 *
 * <p>Provides universal nullability predicates ({@link #isNull()}, {@link #isNotNull()}) and
 * sort specification factories ({@link #asc()}, {@link #desc()}).</p>
 */
public abstract class PropertyField {

    private final String apiName;

    protected PropertyField(String apiName) {
        if (apiName == null || apiName.trim().isEmpty()) {
            throw new IllegalArgumentException("apiName must not be null or empty");
        }
        this.apiName = apiName.trim();
    }

    /**
     * Returns the Ontology property API name (e.g. {@code "status"}, {@code "oee_pct"}).
     */
    public String getApiName() {
        return apiName;
    }

    public FilterExpr isNull() {
        return FilterExpr.isNull(apiName);
    }

    public FilterExpr isNotNull() {
        return FilterExpr.isNotNull(apiName);
    }

    public SortSpec asc() {
        return SortSpec.asc(apiName);
    }

    public SortSpec desc() {
        return SortSpec.desc(apiName);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        PropertyField that = (PropertyField) o;
        return Objects.equals(apiName, that.apiName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(getClass(), apiName);
    }

    @Override
    public String toString() {
        return apiName;
    }
}
