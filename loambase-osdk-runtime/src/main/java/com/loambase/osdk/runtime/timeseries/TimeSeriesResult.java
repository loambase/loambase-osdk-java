package com.loambase.osdk.runtime.timeseries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable result returned by {@link TimeSeriesClient#query}.
 */
public final class TimeSeriesResult {

    private final String objectName;
    private final String propertyApiName;
    private final List<TimeSeriesSeries> series;
    private final long totalPoints;
    private final boolean truncated;
    private final Map<String, Object> raw;

    public TimeSeriesResult(
            String objectName,
            String propertyApiName,
            List<TimeSeriesSeries> series,
            long totalPoints,
            boolean truncated,
            Map<String, Object> raw) {
        this.objectName = objectName;
        this.propertyApiName = propertyApiName;
        this.series = series == null
                ? Collections.<TimeSeriesSeries>emptyList()
                : Collections.unmodifiableList(new ArrayList<TimeSeriesSeries>(series));
        this.totalPoints = totalPoints;
        this.truncated = truncated;
        this.raw = raw == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(raw));
    }

    public String getObjectName() {
        return objectName;
    }

    public String getPropertyApiName() {
        return propertyApiName;
    }

    public List<TimeSeriesSeries> getSeries() {
        return series;
    }

    public long getTotalPoints() {
        return totalPoints;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public Map<String, Object> getRaw() {
        return raw;
    }
}
