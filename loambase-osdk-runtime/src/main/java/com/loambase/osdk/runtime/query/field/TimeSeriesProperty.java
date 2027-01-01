package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.Collection;
import java.util.Map;

/**
 * Strongly-typed property descriptor for {@code TIME_SERIES} properties.
 */
public final class TimeSeriesProperty extends PropertyField {

    public TimeSeriesProperty(String apiName) {
        super(apiName);
    }

    public static TimeSeriesProperty of(String apiName) {
        return new TimeSeriesProperty(apiName);
    }

    public FilterExpr tsHasData() {
        return FilterExpr.tsHasData(getApiName());
    }

    public FilterExpr tsHasData(Map<String, Object> window) {
        return FilterExpr.tsHasData(getApiName(), window);
    }

    public FilterExpr tsNoData() {
        return FilterExpr.tsNoData(getApiName());
    }

    public FilterExpr tsNoData(Map<String, Object> window) {
        return FilterExpr.tsNoData(getApiName(), window);
    }

    public FilterExpr tsAggCompare(String agg, String compareOp, double threshold) {
        return FilterExpr.tsAggCompare(getApiName(), agg, compareOp, threshold);
    }

    public FilterExpr tsAggCompare(String agg, String compareOp, double threshold, Map<String, Object> window) {
        return FilterExpr.tsAggCompare(getApiName(), agg, compareOp, threshold, window);
    }

    public FilterExpr tsLatestEq(Object value) {
        return FilterExpr.tsLatestEq(getApiName(), value);
    }

    public FilterExpr tsLatestEq(Object value, Map<String, Object> window) {
        return FilterExpr.tsLatestEq(getApiName(), value, window);
    }

    public FilterExpr tsAnyMatch(Collection<?> values) {
        return FilterExpr.tsAnyMatch(getApiName(), values);
    }

    public FilterExpr tsAnyMatch(Collection<?> values, Map<String, Object> window) {
        return FilterExpr.tsAnyMatch(getApiName(), values, window);
    }

    public FilterExpr tsMatchCount(Collection<?> values, long minCount) {
        return FilterExpr.tsMatchCount(getApiName(), values, minCount);
    }

    public FilterExpr tsMatchCount(Collection<?> values, long minCount, Map<String, Object> window) {
        return FilterExpr.tsMatchCount(getApiName(), values, minCount, window);
    }
}
