package com.loambase.osdk.runtime.metric;

import com.loambase.osdk.runtime.query.AggregateSpec;
import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable request descriptor for evaluating a BASE or DERIVED ontology metric.
 */
public final class MetricQuery {

    private final String objectName;
    private final String metricApiName;
    private final String metricType;
    private final String propertyApiName;
    private final AggregateSpec.Operator operator;
    private final String alias;
    private final FilterExpr filter;
    private final List<String> groupBy;
    private final Map<String, Object> timeRange;

    private MetricQuery(Builder builder) {
        if (builder.objectName == null || builder.objectName.trim().isEmpty()) {
            throw new IllegalArgumentException("objectName must not be null or empty");
        }
        if ((builder.metricApiName == null || builder.metricApiName.trim().isEmpty())
                && (builder.propertyApiName == null || builder.propertyApiName.trim().isEmpty())) {
            throw new IllegalArgumentException("Either metricApiName or propertyApiName must be provided");
        }
        this.objectName = builder.objectName;
        this.metricApiName = builder.metricApiName;
        this.metricType = builder.metricType;
        this.propertyApiName = builder.propertyApiName;
        this.operator = builder.operator;
        this.alias = builder.alias != null ? builder.alias : builder.metricApiName;
        this.filter = builder.filter;
        this.groupBy = builder.groupBy == null
                ? Collections.<String>emptyList()
                : Collections.unmodifiableList(new ArrayList<String>(builder.groupBy));
        this.timeRange = builder.timeRange == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(builder.timeRange));
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getObjectName() {
        return objectName;
    }

    public String getMetricApiName() {
        return metricApiName;
    }

    public String getMetricType() {
        return metricType;
    }

    public String getPropertyApiName() {
        return propertyApiName;
    }

    public AggregateSpec.Operator getOperator() {
        return operator;
    }

    public String getAlias() {
        return alias;
    }

    public FilterExpr getFilter() {
        return filter;
    }

    public List<String> getGroupBy() {
        return groupBy;
    }

    public Map<String, Object> getTimeRange() {
        return timeRange;
    }

    public static final class Builder {
        private String objectName;
        private String metricApiName;
        private String metricType;
        private String propertyApiName;
        private AggregateSpec.Operator operator;
        private String alias;
        private FilterExpr filter;
        private List<String> groupBy;
        private Map<String, Object> timeRange;

        public Builder objectName(String objectName) {
            this.objectName = objectName;
            return this;
        }

        public Builder metricApiName(String metricApiName) {
            this.metricApiName = metricApiName;
            return this;
        }

        public Builder metricType(String metricType) {
            this.metricType = metricType;
            return this;
        }

        public Builder propertyApiName(String propertyApiName) {
            this.propertyApiName = propertyApiName;
            return this;
        }

        public Builder operator(AggregateSpec.Operator operator) {
            this.operator = operator;
            return this;
        }

        public Builder alias(String alias) {
            this.alias = alias;
            return this;
        }

        public Builder filter(FilterExpr filter) {
            this.filter = filter;
            return this;
        }

        public Builder groupBy(Collection<String> groupBy) {
            this.groupBy = groupBy == null ? null : new ArrayList<String>(groupBy);
            return this;
        }

        public Builder timeRange(Map<String, Object> timeRange) {
            this.timeRange = timeRange == null ? null : new LinkedHashMap<String, Object>(timeRange);
            return this;
        }

        public MetricQuery build() {
            return new MetricQuery(this);
        }
    }
}
