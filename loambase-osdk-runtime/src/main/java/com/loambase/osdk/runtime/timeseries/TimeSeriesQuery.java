package com.loambase.osdk.runtime.timeseries;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable request options for querying a Time-Series Property (TSP).
 */
public final class TimeSeriesQuery {

    private final List<String> primaryKeys;
    private final String startTime;
    private final String endTime;
    private final Map<String, Object> filters;
    private final Boolean includeExtraColumns;
    private final Integer maxPoints;

    private TimeSeriesQuery(Builder builder) {
        this.primaryKeys = builder.primaryKeys == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(builder.primaryKeys));
        this.startTime = builder.startTime;
        this.endTime = builder.endTime;
        this.filters = builder.filters == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(builder.filters));
        this.includeExtraColumns = builder.includeExtraColumns;
        this.maxPoints = builder.maxPoints;
    }

    public static Builder builder() {
        return new Builder();
    }

    public Builder toBuilder() {
        Builder b = new Builder()
                .primaryKeys(primaryKeys)
                .startTime(startTime)
                .endTime(endTime)
                .filters(filters);
        if (includeExtraColumns != null) {
            b.includeExtraColumns(includeExtraColumns.booleanValue());
        }
        if (maxPoints != null) {
            b.maxPoints(maxPoints.intValue());
        }
        return b;
    }

    public List<String> getPrimaryKeys() {
        return primaryKeys;
    }

    public String getStartTime() {
        return startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public Map<String, Object> getFilters() {
        return filters;
    }

    public Boolean getIncludeExtraColumns() {
        return includeExtraColumns;
    }

    public Integer getMaxPoints() {
        return maxPoints;
    }

    public Map<String, Object> toWireMap() {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        if (!primaryKeys.isEmpty()) {
            body.put("primaryKeys", primaryKeys);
        }
        if (startTime != null) {
            body.put("startTime", startTime);
        }
        if (endTime != null) {
            body.put("endTime", endTime);
        }
        if (!filters.isEmpty()) {
            body.put("filters", filters);
        }
        if (includeExtraColumns != null) {
            body.put("includeExtraColumns", includeExtraColumns);
        }
        if (maxPoints != null) {
            body.put("maxPoints", maxPoints);
        }
        return body;
    }

    public static final class Builder {
        private List<String> primaryKeys;
        private String startTime;
        private String endTime;
        private Map<String, Object> filters;
        private Boolean includeExtraColumns;
        private Integer maxPoints;

        public Builder primaryKeys(Collection<String> primaryKeys) {
            this.primaryKeys = primaryKeys == null ? null : new ArrayList<String>(primaryKeys);
            return this;
        }

        public Builder primaryKeys(String... primaryKeys) {
            return primaryKeys(primaryKeys == null ? null : Arrays.asList(primaryKeys));
        }

        public Builder startTime(String startTime) {
            this.startTime = startTime;
            return this;
        }

        public Builder startTime(Instant startTime) {
            this.startTime = startTime == null ? null : startTime.toString();
            return this;
        }

        public Builder endTime(String endTime) {
            this.endTime = endTime;
            return this;
        }

        public Builder endTime(Instant endTime) {
            this.endTime = endTime == null ? null : endTime.toString();
            return this;
        }

        public Builder filters(Map<String, Object> filters) {
            this.filters = filters == null ? null : new LinkedHashMap<String, Object>(filters);
            return this;
        }

        public Builder includeExtraColumns(boolean includeExtraColumns) {
            this.includeExtraColumns = Boolean.valueOf(includeExtraColumns);
            return this;
        }

        public Builder maxPoints(int maxPoints) {
            this.maxPoints = Integer.valueOf(maxPoints);
            return this;
        }

        public TimeSeriesQuery build() {
            return new TimeSeriesQuery(this);
        }
    }
}
