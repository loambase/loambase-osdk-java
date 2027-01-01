package com.loambase.osdk.runtime.query;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.LoambaseClient;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Unit tests covering wire JSON serialization and dashboard filter flattening for all 27
 * {@link FilterExpr.Operator} values under JDK 8 compatibility.
 */
class FilterExprTest {

    private static final ObjectMapper MAPPER = LoambaseClient.createDefaultObjectMapper();

    @Test
    void allTwentySevenOperatorsSerializeToExpectedWireJson() throws Exception {
        assertEquals(27, FilterExpr.Operator.values().length);

        Map<String, Object> geoPolygon = new LinkedHashMap<String, Object>();
        geoPolygon.put("type", "Polygon");
        geoPolygon.put("coordinates", Collections.singletonList(Arrays.asList(
                Arrays.asList(Double.valueOf(114.30), Double.valueOf(30.59)),
                Arrays.asList(Double.valueOf(114.31), Double.valueOf(30.59)),
                Arrays.asList(Double.valueOf(114.31), Double.valueOf(30.60)),
                Arrays.asList(Double.valueOf(114.30), Double.valueOf(30.59)))));

        Map<String, Object> window = new LinkedHashMap<String, Object>();
        window.put("start", "2026-12-30T00:00:00Z");
        window.put("end", "2026-12-30T12:00:00Z");

        List<FilterExpr> allOperators = Arrays.asList(
                // 13 core operators
                FilterExpr.eq("status", "RUNNING"),
                FilterExpr.ne("status", "FAULT"),
                FilterExpr.gt("line_no", Integer.valueOf(1)),
                FilterExpr.gte("oee_pct", Integer.valueOf(80)),
                FilterExpr.lt("line_no", Integer.valueOf(10)),
                FilterExpr.lte("oee_pct", Double.valueOf(99.5)),
                FilterExpr.in("status", "RUNNING", "IDLE"),
                FilterExpr.nin("equip_id", "EQ-999"),
                FilterExpr.contains("equip_name", "CNC"),
                FilterExpr.startsWith("equip_id", "EQ-"),
                FilterExpr.endsWith("equip_id", "001"),
                FilterExpr.isNull("deleted_at"),
                FilterExpr.isNotNull("owner_phone"),
                // 4 extended text operators
                FilterExpr.like("equip_name", "%龙门%"),
                FilterExpr.ilike("equip_name", "%cnc%"),
                FilterExpr.isEmpty("notes_rich"),
                FilterExpr.isNotEmpty("notes_rich"),
                // 4 geo pre-filter operators
                FilterExpr.geoWithinDistance("location_point", 30.5928, 114.3055, 500.0),
                FilterExpr.geoBbox("location_point", 114.20, 30.50, 114.40, 30.70),
                FilterExpr.geoContainsPoint("safety_zone", 30.5950, 114.3050),
                FilterExpr.geoIntersects("safety_zone", geoPolygon),
                // 6 time-series pre-filter operators
                FilterExpr.tsAggCompare("spindle_temp_ts", "AVG", "GT", 75.5),
                FilterExpr.tsLatestEq("spindle_mode_ts", "AUTO"),
                FilterExpr.tsAnyMatch("spindle_alarm_ts", Arrays.asList("OVERHEAT", "VIBRATION")),
                FilterExpr.tsMatchCount("spindle_alarm_ts", Arrays.asList("OVERHEAT"), 3L),
                FilterExpr.tsHasData("spindle_temp_ts"),
                FilterExpr.tsNoData("spindle_temp_ts"));

        assertEquals(27, allOperators.size());

        Set<FilterExpr.Operator> covered = EnumSet.noneOf(FilterExpr.Operator.class);
        for (FilterExpr expr : allOperators) {
            covered.add(expr.getOperator());
        }
        assertEquals(EnumSet.allOf(FilterExpr.Operator.class), covered);

        // Serialize entire AND group via Jackson @JsonValue and verify every condition
        FilterExpr group = FilterExpr.and(allOperators);
        String json = MAPPER.writeValueAsString(group);
        JsonNode root = MAPPER.readTree(json);
        assertEquals("AND", root.get("logicOperator").asText());
        JsonNode conditions = root.get("conditions");
        assertEquals(27, conditions.size());

        // Core operators spot checks
        assertLeaf(conditions.get(0), "status", "EQUALS");
        assertEquals("RUNNING", conditions.get(0).get("value").asText());
        assertLeaf(conditions.get(1), "status", "NOT_EQUALS");
        assertLeaf(conditions.get(2), "line_no", "GREATER_THAN");
        assertLeaf(conditions.get(3), "oee_pct", "GREATER_OR_EQUALS");
        assertLeaf(conditions.get(4), "line_no", "LESS_THAN");
        assertLeaf(conditions.get(5), "oee_pct", "LESS_OR_EQUALS");
        assertLeaf(conditions.get(6), "status", "IN");
        assertEquals(2, conditions.get(6).get("value").size());
        assertLeaf(conditions.get(7), "equip_id", "NOT_IN");
        assertLeaf(conditions.get(8), "equip_name", "CONTAINS");
        assertLeaf(conditions.get(9), "equip_id", "STARTS_WITH");
        assertLeaf(conditions.get(10), "equip_id", "ENDS_WITH");
        assertValuelessLeaf(conditions.get(11), "deleted_at", "IS_NULL");
        assertValuelessLeaf(conditions.get(12), "owner_phone", "IS_NOT_NULL");

        // Extended text operators
        assertLeaf(conditions.get(13), "equip_name", "LIKE");
        assertEquals("%龙门%", conditions.get(13).get("value").asText());
        assertLeaf(conditions.get(14), "equip_name", "ILIKE");
        assertEquals("%cnc%", conditions.get(14).get("value").asText());
        assertValuelessLeaf(conditions.get(15), "notes_rich", "IS_EMPTY");
        assertValuelessLeaf(conditions.get(16), "notes_rich", "IS_NOT_EMPTY");

        // Geo pre-filter operators
        JsonNode withinDist = conditions.get(17);
        assertLeaf(withinDist, "location_point", "GEO_WITHIN_DISTANCE");
        assertEquals(30.5928, withinDist.get("value").get("centerLat").asDouble(), 0.00001);
        assertEquals(114.3055, withinDist.get("value").get("centerLon").asDouble(), 0.00001);
        assertEquals(500.0, withinDist.get("value").get("radiusMeters").asDouble(), 0.00001);

        JsonNode bbox = conditions.get(18);
        assertLeaf(bbox, "location_point", "GEO_BBOX");
        assertTrue(bbox.get("value").isArray());
        assertEquals(4, bbox.get("value").size());
        assertEquals(114.20, bbox.get("value").get(0).asDouble(), 0.00001);
        assertEquals(30.50, bbox.get("value").get(1).asDouble(), 0.00001);
        assertEquals(114.40, bbox.get("value").get(2).asDouble(), 0.00001);
        assertEquals(30.70, bbox.get("value").get(3).asDouble(), 0.00001);

        JsonNode containsPoint = conditions.get(19);
        assertLeaf(containsPoint, "safety_zone", "GEO_CONTAINS_POINT");
        assertEquals(30.5950, containsPoint.get("value").get("pointLat").asDouble(), 0.00001);
        assertEquals(114.3050, containsPoint.get("value").get("pointLon").asDouble(), 0.00001);

        JsonNode intersects = conditions.get(20);
        assertLeaf(intersects, "safety_zone", "GEO_INTERSECTS");
        assertEquals("Polygon", intersects.get("value").get("type").asText());
        assertEquals(1, intersects.get("value").get("coordinates").size());

        // Time-series pre-filter operators (without window)
        JsonNode tsAgg = conditions.get(21);
        assertLeaf(tsAgg, "spindle_temp_ts", "TS_AGG_COMPARE");
        assertEquals("AVG", tsAgg.get("value").get("agg").asText());
        assertEquals("GT", tsAgg.get("value").get("op").asText());
        assertEquals(75.5, tsAgg.get("value").get("threshold").asDouble(), 0.00001);
        assertFalse(tsAgg.get("value").has("window"));

        JsonNode tsLatest = conditions.get(22);
        assertLeaf(tsLatest, "spindle_mode_ts", "TS_LATEST_EQ");
        assertEquals("AUTO", tsLatest.get("value").get("value").asText());
        assertFalse(tsLatest.get("value").has("window"));

        JsonNode tsAny = conditions.get(23);
        assertLeaf(tsAny, "spindle_alarm_ts", "TS_ANY_MATCH");
        assertEquals(2, tsAny.get("value").get("values").size());
        assertEquals("OVERHEAT", tsAny.get("value").get("values").get(0).asText());
        assertFalse(tsAny.get("value").has("window"));

        JsonNode tsCount = conditions.get(24);
        assertLeaf(tsCount, "spindle_alarm_ts", "TS_MATCH_COUNT");
        assertEquals(1, tsCount.get("value").get("values").size());
        assertEquals(3L, tsCount.get("value").get("minCount").asLong());
        assertFalse(tsCount.get("value").has("window"));

        assertValuelessLeaf(conditions.get(25), "spindle_temp_ts", "TS_HAS_DATA");
        assertValuelessLeaf(conditions.get(26), "spindle_temp_ts", "TS_NO_DATA");

        // Dashboard filter flattening also omits "value" on valueless operators
        List<Map<String, Object>> dashboardFilters = group.toDashboardFilters();
        assertEquals(27, dashboardFilters.size());
        assertFalse(dashboardFilters.get(11).containsKey("value")); // IS_NULL
        assertFalse(dashboardFilters.get(12).containsKey("value")); // IS_NOT_NULL
        assertFalse(dashboardFilters.get(15).containsKey("value")); // IS_EMPTY
        assertFalse(dashboardFilters.get(16).containsKey("value")); // IS_NOT_EMPTY
        assertFalse(dashboardFilters.get(25).containsKey("value")); // TS_HAS_DATA (no window)
        assertFalse(dashboardFilters.get(26).containsKey("value")); // TS_NO_DATA (no window)
        assertTrue(dashboardFilters.get(13).containsKey("value")); // LIKE
        assertTrue(dashboardFilters.get(17).containsKey("value")); // GEO_WITHIN_DISTANCE

        // Time-series overloads WITH window parameter
        JsonNode aggWin = MAPPER.valueToTree(
                FilterExpr.tsAggCompare("spindle_temp_ts", "MAX", "GTE", 80.0, window).toWireMap());
        assertEquals("2026-12-30T00:00:00Z", aggWin.get("value").get("window").get("start").asText());
        assertEquals("GTE", aggWin.get("value").get("op").asText());

        JsonNode latestWin = MAPPER.valueToTree(
                FilterExpr.tsLatestEq("spindle_mode_ts", "MANUAL", window).toWireMap());
        assertEquals("MANUAL", latestWin.get("value").get("value").asText());
        assertEquals("2026-12-30T12:00:00Z", latestWin.get("value").get("window").get("end").asText());

        JsonNode anyWin = MAPPER.valueToTree(
                FilterExpr.tsAnyMatch("spindle_alarm_ts", Collections.singletonList("FAULT"), window).toWireMap());
        assertEquals("FAULT", anyWin.get("value").get("values").get(0).asText());
        assertEquals("2026-12-30T00:00:00Z", anyWin.get("value").get("window").get("start").asText());

        JsonNode countWin = MAPPER.valueToTree(
                FilterExpr.tsMatchCount("spindle_alarm_ts", Arrays.asList("WARN", "ERR"), 2L, window).toWireMap());
        assertEquals(2L, countWin.get("value").get("minCount").asLong());
        assertEquals("2026-12-30T00:00:00Z", countWin.get("value").get("window").get("start").asText());

        FilterExpr hasDataWinExpr = FilterExpr.tsHasData("spindle_temp_ts", window);
        JsonNode hasDataWin = MAPPER.valueToTree(hasDataWinExpr.toWireMap());
        assertTrue(hasDataWin.has("value"));
        assertEquals("2026-12-30T00:00:00Z", hasDataWin.get("value").get("window").get("start").asText());
        assertTrue(hasDataWinExpr.toDashboardFilters().get(0).containsKey("value"));

        FilterExpr noDataWinExpr = FilterExpr.tsNoData("spindle_temp_ts", window);
        JsonNode noDataWin = MAPPER.valueToTree(noDataWinExpr.toWireMap());
        assertTrue(noDataWin.has("value"));
        assertEquals("2026-12-30T12:00:00Z", noDataWin.get("value").get("window").get("end").asText());
        assertTrue(noDataWinExpr.toDashboardFilters().get(0).containsKey("value"));
    }

    @Test
    void validationGuardsRejectInvalidInputs() {
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                FilterExpr.geoIntersects("safety_zone", null);
            }
        });
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                FilterExpr.tsAggCompare("spindle_temp_ts", "", "GT", 10.0);
            }
        });
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                FilterExpr.tsAggCompare("spindle_temp_ts", "AVG", " ", 10.0);
            }
        });
    }

    private static void assertLeaf(JsonNode node, String expectedField, String expectedOp) {
        assertEquals(expectedField, node.get("propertyApiName").asText());
        assertEquals(expectedOp, node.get("operator").asText());
        assertTrue(node.has("value"), "Expected value for operator " + expectedOp);
    }

    private static void assertValuelessLeaf(JsonNode node, String expectedField, String expectedOp) {
        assertEquals(expectedField, node.get("propertyApiName").asText());
        assertEquals(expectedOp, node.get("operator").asText());
        assertFalse(node.has("value"), "Expected no value for valueless operator " + expectedOp);
    }
}
