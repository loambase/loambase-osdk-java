package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.Map;

/**
 * Strongly-typed property descriptor for {@code GEOPOINT} properties.
 */
public final class GeoPointProperty extends PropertyField {

    public GeoPointProperty(String apiName) {
        super(apiName);
    }

    public static GeoPointProperty of(String apiName) {
        return new GeoPointProperty(apiName);
    }

    public FilterExpr geoBbox(double minLon, double minLat, double maxLon, double maxLat) {
        return FilterExpr.geoBbox(getApiName(), minLon, minLat, maxLon, maxLat);
    }

    public FilterExpr geoWithinDistance(double centerLat, double centerLon, double radiusMeters) {
        return FilterExpr.geoWithinDistance(getApiName(), centerLat, centerLon, radiusMeters);
    }

    public FilterExpr geoIntersects(Map<String, Object> geometry) {
        return FilterExpr.geoIntersects(getApiName(), geometry);
    }
}
