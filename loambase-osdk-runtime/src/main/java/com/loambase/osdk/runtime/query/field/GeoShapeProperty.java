package com.loambase.osdk.runtime.query.field;

import com.loambase.osdk.runtime.query.FilterExpr;
import java.util.Map;

/**
 * Strongly-typed property descriptor for {@code GEOSHAPE} properties.
 */
public final class GeoShapeProperty extends PropertyField {

    public GeoShapeProperty(String apiName) {
        super(apiName);
    }

    public static GeoShapeProperty of(String apiName) {
        return new GeoShapeProperty(apiName);
    }

    public FilterExpr geoBbox(double minLon, double minLat, double maxLon, double maxLat) {
        return FilterExpr.geoBbox(getApiName(), minLon, minLat, maxLon, maxLat);
    }

    public FilterExpr geoContainsPoint(double pointLat, double pointLon) {
        return FilterExpr.geoContainsPoint(getApiName(), pointLat, pointLon);
    }

    public FilterExpr geoIntersects(Map<String, Object> geometry) {
        return FilterExpr.geoIntersects(getApiName(), geometry);
    }
}
