package com.loambase.osdk.runtime.timeseries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Time-series bucket for a single entity instance (keyed by {@code primaryKey} / {@code seriesKey}).
 */
public final class TimeSeriesSeries {

    private final String primaryKey;
    private final List<TimeSeriesPoint> points;
    private final Map<String, Object> summary;

    public TimeSeriesSeries(String primaryKey, List<TimeSeriesPoint> points, Map<String, Object> summary) {
        this.primaryKey = primaryKey;
        this.points = points == null
                ? Collections.<TimeSeriesPoint>emptyList()
                : Collections.unmodifiableList(new ArrayList<TimeSeriesPoint>(points));
        this.summary = summary == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(summary));
    }

    public String getPrimaryKey() {
        return primaryKey;
    }

    public List<TimeSeriesPoint> getPoints() {
        return points;
    }

    public Map<String, Object> getSummary() {
        return summary;
    }
}
