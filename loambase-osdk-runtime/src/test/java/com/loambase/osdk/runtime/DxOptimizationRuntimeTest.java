package com.loambase.osdk.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.auth.PatTokenProvider;
import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.function.FunctionResult;
import com.loambase.osdk.runtime.http.HttpResponse;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.query.FilterExpr;
import com.loambase.osdk.runtime.query.ObjectSet;
import com.loambase.osdk.runtime.query.PageResult;
import com.loambase.osdk.runtime.query.SortSpec;
import com.loambase.osdk.runtime.query.field.ArrayProperty;
import com.loambase.osdk.runtime.query.field.BooleanProperty;
import com.loambase.osdk.runtime.query.field.DateProperty;
import com.loambase.osdk.runtime.query.field.DecimalProperty;
import com.loambase.osdk.runtime.query.field.EnumProperty;
import com.loambase.osdk.runtime.query.field.GeoPointProperty;
import com.loambase.osdk.runtime.query.field.GeoShapeProperty;
import com.loambase.osdk.runtime.query.field.MediaProperty;
import com.loambase.osdk.runtime.query.field.NumberProperty;
import com.loambase.osdk.runtime.query.field.StringProperty;
import com.loambase.osdk.runtime.query.field.StructProperty;
import com.loambase.osdk.runtime.query.field.TimeSeriesProperty;
import com.loambase.osdk.runtime.remote.LoambaseFunction;
import com.loambase.osdk.runtime.remote.RemoteFunctionContext;
import com.loambase.osdk.runtime.remote.RemoteFunctionDispatcher;
import com.loambase.osdk.runtime.remote.RemoteFunctionVerifier;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Comprehensive JDK 8 unit tests covering all P0 + P1 + P2 Java OSDK runtime optimizations:
 * query/field typed descriptors, lazy iterate()/stream(), collection-level searchAround(),
 * object-scoped FunctionClient execution, safe auto-retry with Retry-After, RequestObserver &amp;
 * W3C traceparent, fromEnv(), verifySchema(), and Remote External Function HMAC verification &amp; dispatch.
 */
class DxOptimizationRuntimeTest {

    private static final ObjectMapper MAPPER = LoambaseClient.createDefaultObjectMapper();

    // ---- 1. QueryDSL-style Typed Property Descriptors (16 Types x 27 Ops) ----

    enum TestStatus {
        RUNNING("RUNNING"),
        IDLE("IDLE"),
        FAULT("FAULT");

        private final String key;

        TestStatus(String key) {
            this.key = key;
        }

        public String getKey() {
            return key;
        }
    }

    @Test
    void typedPropertyDescriptorsCoverAllSixteenTypesAndTwentySevenOperators() {
        StringProperty equipName = StringProperty.of("equip_name");
        EnumProperty<TestStatus> status = EnumProperty.of("status", new Function<TestStatus, String>() {
            @Override
            public String apply(TestStatus s) {
                return s.getKey();
            }
        });
        NumberProperty<Integer> lineNo = NumberProperty.of("line_no");
        NumberProperty<Long> cycleCount = NumberProperty.of("cycle_count");
        NumberProperty<Double> oeePct = NumberProperty.of("oee_pct");
        DecimalProperty unitCost = DecimalProperty.of("unit_cost_cny");
        BooleanProperty isCritical = BooleanProperty.of("is_critical");
        DateProperty<LocalDate> commissioned = DateProperty.of("commissioned_date");
        DateProperty<Instant> heartbeat = DateProperty.of("last_heartbeat_at");
        ArrayProperty tags = ArrayProperty.of("tags");
        StructProperty spec = StructProperty.of("spec_payload");
        GeoPointProperty location = GeoPointProperty.of("location_point");
        GeoShapeProperty safetyZone = GeoShapeProperty.of("safety_zone");
        MediaProperty photos = MediaProperty.of("inspection_photos");
        TimeSeriesProperty spindleTemp = TimeSeriesProperty.of("spindle_temp_ts");

        // Sort specs from PropertyField
        assertEquals(SortSpec.asc("oee_pct"), oeePct.asc());
        assertEquals(SortSpec.desc("oee_pct"), oeePct.desc());
        assertEquals("status", status.getApiName());

        // EnumProperty eliminates manual .getKey()
        FilterExpr eqEnum = status.eq(TestStatus.RUNNING);
        assertEquals("status", eqEnum.getPropertyApiName());
        assertEquals(FilterExpr.Operator.EQUALS, eqEnum.getOperator());
        assertEquals("RUNNING", eqEnum.getValue());
        assertEquals(
                Arrays.<Object>asList("RUNNING", "IDLE"),
                status.in(TestStatus.RUNNING, TestStatus.IDLE).getValue());
        assertEquals(
                Arrays.<Object>asList("FAULT"),
                status.notIn(Collections.singletonList(TestStatus.FAULT)).getValue());
        assertEquals("FAULT", status.ne(TestStatus.FAULT).getValue());

        // DecimalProperty supports both BigDecimal and String overloads
        assertEquals(new BigDecimal("1250000.75"), unitCost.gte(new BigDecimal("1250000.75")).getValue());
        assertEquals("999.99", unitCost.lt("999.99").getValue());
        assertEquals(Arrays.<Object>asList("10.00", "20.00"), unitCost.in("10.00", "20.00").getValue());

        // BooleanProperty convenience predicates
        assertEquals(Boolean.TRUE, isCritical.isTrue().getValue());
        assertEquals(Boolean.FALSE, isCritical.isFalse().getValue());
        assertEquals(Boolean.TRUE, isCritical.eq(true).getValue());
        assertEquals(Boolean.FALSE, isCritical.ne(false).getValue());

        // DateProperty formats LocalDate & Instant via toString()
        assertEquals("2024-03-15", commissioned.gte(LocalDate.of(2024, 3, 15)).getValue());
        assertEquals("2026-12-30T08:30:00Z", heartbeat.eq(Instant.parse("2026-12-30T08:30:00Z")).getValue());
        assertEquals(
                Arrays.<Object>asList("2024-01-01", "2024-12-31"),
                commissioned.in(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31)).getValue());

        Map<String, Object> polygon = Collections.<String, Object>singletonMap("type", "Polygon");

        List<FilterExpr> all27 = Arrays.asList(
                status.eq(TestStatus.RUNNING),
                status.ne(TestStatus.FAULT),
                lineNo.gt(Integer.valueOf(1)),
                oeePct.gte(Double.valueOf(80.0)),
                cycleCount.lt(Long.valueOf(1000L)),
                unitCost.lte(new BigDecimal("5000.00")),
                equipName.in("CNC-1", "CNC-2"),
                equipName.notIn("OLD-1"),
                equipName.contains("龙门"),
                equipName.startsWith("CNC"),
                equipName.endsWith("A1"),
                equipName.isNull(),
                equipName.isNotNull(),
                spec.like("%Shenyang%"),
                spec.ilike("%cnc%"),
                tags.isEmpty(),
                photos.isNotEmpty(),
                location.geoWithinDistance(30.59, 114.30, 500.0),
                location.geoBbox(114.2, 30.5, 114.4, 30.7),
                safetyZone.geoContainsPoint(30.59, 114.30),
                safetyZone.geoIntersects(polygon),
                spindleTemp.tsAggCompare("AVG", "GT", 75.0),
                spindleTemp.tsLatestEq("AUTO"),
                spindleTemp.tsAnyMatch(Arrays.asList("OVERHEAT")),
                spindleTemp.tsMatchCount(Arrays.asList("OVERHEAT"), 2L),
                spindleTemp.tsHasData(),
                spindleTemp.tsNoData());

        Set<FilterExpr.Operator> covered = EnumSet.noneOf(FilterExpr.Operator.class);
        for (FilterExpr expr : all27) {
            covered.add(expr.getOperator());
        }
        assertEquals(EnumSet.allOf(FilterExpr.Operator.class), covered);
        assertEquals(FilterExpr.Operator.CONTAINS, tags.contains("cnc-5axis").getOperator());
        assertEquals(FilterExpr.Operator.CONTAINS, spec.contains("vendor").getOperator());
        assertEquals(FilterExpr.Operator.IS_EMPTY, photos.isEmpty().getOperator());
        assertEquals(FilterExpr.Operator.GEO_BBOX, safetyZone.geoBbox(1, 2, 3, 4).getOperator());
        assertEquals(FilterExpr.Operator.GEO_INTERSECTS, location.geoIntersects(polygon).getOperator());
    }

    // ---- 2. Lazy iterate() / stream() Pagination ----

    @Test
    void objectSetIterateAndStreamFetchPagesLazilyOnDemand() {
        final AtomicInteger queryCalls = new AtomicInteger(0);
        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                queryCalls.incrementAndGet();
                JsonNode req = MAPPER.readTree(body);
                int current = req.get("page").get("current").asInt();
                int size = req.get("page").get("size").asInt();
                List<Map<String, Object>> all = new ArrayList<Map<String, Object>>();
                for (int i = 1; i <= 5; i++) {
                    all.add(Collections.<String, Object>singletonMap("equip_id", "EQ-00" + i));
                }
                int from = Math.min((current - 1) * size, all.size());
                int to = Math.min(from + size, all.size());
                Map<String, Object> page = new LinkedHashMap<String, Object>();
                page.put("total", Integer.valueOf(5));
                page.put("current", Integer.valueOf(current));
                page.put("size", Integer.valueOf(size));
                Map<String, Object> data = new LinkedHashMap<String, Object>();
                data.put("records", all.subList(from, to));
                data.put("page", page);
                return jsonOk(data);
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(stub)
                .build();

        // Creating Iterable/Iterator MUST NOT issue any HTTP call yet
        Iterable<SimpleEquip> iterable = client.objectSet("tck_equipment", SimpleEquip.class).iterate(2);
        Iterator<SimpleEquip> it = iterable.iterator();
        assertEquals(0, queryCalls.get());

        // Reading first 2 items fetches ONLY page 1
        assertTrue(it.hasNext());
        assertEquals("EQ-001", it.next().equipId);
        assertEquals("EQ-002", it.next().equipId);
        assertEquals(1, queryCalls.get());

        // Reading item #3 triggers page 2
        assertTrue(it.hasNext());
        assertEquals("EQ-003", it.next().equipId);
        assertEquals(2, queryCalls.get());

        // Draining remaining items triggers page 3 (last partial page -> no 4th request)
        assertEquals("EQ-004", it.next().equipId);
        assertEquals("EQ-005", it.next().equipId);
        assertFalse(it.hasNext());
        assertEquals(3, queryCalls.get());

        // Stream with short-circuit .limit(2) fetches ONLY page 1!
        queryCalls.set(0);
        List<String> firstTwo = client.objectSet("tck_equipment", SimpleEquip.class)
                .stream(2)
                .limit(2)
                .map(new Function<SimpleEquip, String>() {
                    @Override
                    public String apply(SimpleEquip e) {
                        return e.equipId;
                    }
                })
                .collect(Collectors.toList());
        assertEquals(Arrays.asList("EQ-001", "EQ-002"), firstTwo);
        assertEquals(1, queryCalls.get());

        // ObjectSet.limit(3) respected by stream()
        queryCalls.set(0);
        List<String> limitedThree = client.objectSet("tck_equipment", SimpleEquip.class)
                .limit(3)
                .stream(2)
                .map(new Function<SimpleEquip, String>() {
                    @Override
                    public String apply(SimpleEquip e) {
                        return e.equipId;
                    }
                })
                .collect(Collectors.toList());
        assertEquals(Arrays.asList("EQ-001", "EQ-002", "EQ-003"), limitedThree);
        assertEquals(2, queryCalls.get());
    }

    // ---- 3. Collection-level searchAround() (with and without matches) ----

    @Test
    void objectSetSearchAroundCollectsUniqueTargetPksAndShortCircuitsOnEmpty() {
        final List<JsonNode> requests = new ArrayList<JsonNode>();
        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                JsonNode req = MAPPER.readTree(body);
                requests.add(req);
                String obj = req.get("objectName").asText();
                if ("tck_equipment".equals(obj) && req.has("joins")) {
                    boolean emptyCase = req.has("filters")
                            && req.get("filters").toString().contains("NO_LINKS");
                    List<Map<String, Object>> recs = new ArrayList<Map<String, Object>>();
                    if (!emptyCase) {
                        Map<String, Object> eq1 = new LinkedHashMap<String, Object>();
                        eq1.put("equip_id", "EQ-001");
                        eq1.put("equipment_work_orders", Arrays.asList(
                                Collections.<String, Object>singletonMap("wo_id", "WO-1"),
                                Collections.<String, Object>singletonMap("wo_id", "WO-2")));
                        Map<String, Object> eq2 = new LinkedHashMap<String, Object>();
                        eq2.put("equip_id", "EQ-002");
                        eq2.put("equipment_work_orders", Arrays.asList(
                                Collections.<String, Object>singletonMap("wo_id", "WO-2"),
                                Collections.<String, Object>singletonMap("wo_id", "WO-3")));
                        recs.add(eq1);
                        recs.add(eq2);
                    }
                    return jsonPage(recs, recs.size(), 1, 200);
                }
                if ("tck_work_order".equals(obj)) {
                    List<Map<String, Object>> wos = Arrays.asList(
                            Collections.<String, Object>singletonMap("wo_id", "WO-1"),
                            Collections.<String, Object>singletonMap("wo_id", "WO-2"),
                            Collections.<String, Object>singletonMap("wo_id", "WO-3"));
                    return jsonPage(wos, wos.size(), 1, 20);
                }
                return jsonPage(Collections.<Map<String, Object>>emptyList(), 0, 1, 20);
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(stub)
                .build();

        ObjectSet<SimpleWorkOrder> linkedWorkOrders = client.objectSet("tck_equipment", SimpleEquip.class)
                .where(FilterExpr.eq("status", "RUNNING"))
                .searchAround("equipment_work_orders", "tck_work_order", "wo_id", SimpleWorkOrder.class);

        assertEquals(1, requests.size());
        assertEquals("equipment_work_orders", requests.get(0).get("joins").get(0).get("linkName").asText());

        PageResult<SimpleWorkOrder> page = linkedWorkOrders
                .where(FilterExpr.eq("severity", "HIGH"))
                .fetchPage();
        assertEquals(3, page.getRecords().size());
        assertEquals(2, requests.size());
        JsonNode secondFilters = requests.get(1).get("filters");
        assertEquals("AND", secondFilters.get("logicOperator").asText());
        JsonNode inCond = secondFilters.get("conditions").get(0);
        assertEquals("wo_id", inCond.get("propertyApiName").asText());
        assertEquals("IN", inCond.get("operator").asText());
        assertEquals(3, inCond.get("value").size());
        assertEquals("WO-1", inCond.get("value").get(0).asText());
        assertEquals("WO-2", inCond.get("value").get(1).asText());
        assertEquals("WO-3", inCond.get("value").get(2).asText());

        // 0 links matched -> short-circuited empty ObjectSet makes ZERO further HTTP calls!
        requests.clear();
        ObjectSet<SimpleWorkOrder> emptySet = client.objectSet("tck_equipment", SimpleEquip.class)
                .where(FilterExpr.eq("status", "NO_LINKS"))
                .searchAround("equipment_work_orders", "tck_work_order", "wo_id", SimpleWorkOrder.class);
        assertEquals(1, requests.size());
        assertTrue(emptySet.fetchAll().isEmpty());
        assertEquals(0L, emptySet.count());
        assertFalse(emptySet.first().isPresent());
        assertTrue(emptySet.fetchPage(1, 10).getRecords().isEmpty());
        assertFalse(emptySet.iterate().iterator().hasNext());
        assertEquals(0L, emptySet.stream().count());
        assertTrue(emptySet.searchAround("nested", "other", "id", SimpleEquip.class).fetchAll().isEmpty());
        assertEquals(1, requests.size());
    }

    // ---- 4. FunctionClient Object-Scoped Execution ----

    @Test
    void functionClientExecuteOnObjectAndAsyncUseCanonicalObjectPaths() {
        final List<String> paths = new ArrayList<String>();
        final List<JsonNode> bodies = new ArrayList<JsonNode>();
        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                paths.add(url.replace("https://api.example.com", ""));
                bodies.add(MAPPER.readTree(body));
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("runId", "run_obj_1");
                resp.put("status", url.endsWith(":execute-async") ? "RUNNING" : "SUCCEEDED");
                Map<String, Object> out = new LinkedHashMap<String, Object>();
                out.put("riskScore", Double.valueOf(0.92));
                out.put("level", "CRITICAL");
                resp.put("resultJson", out);
                return jsonOk(resp);
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(stub)
                .build();

        RiskParams params = new RiskParams(Integer.valueOf(48));
        FunctionResult rawRes = client.functions()
                .executeOnObject("tck_equipment", "EQ-001", "calc_equipment_risk_score", params);
        assertTrue(rawRes.isSucceeded());
        assertEquals(
                "/api/v1/ontology/objects/tck_equipment/instances/EQ-001/functions/calc_equipment_risk_score:execute",
                paths.get(0));
        assertEquals(48, bodies.get(0).get("windowHours").asInt());

        RiskOut typedOut = client.functions()
                .executeOnObject("tck_equipment", "EQ-001", "calc_equipment_risk_score", params, RiskOut.class);
        assertEquals(0.92, typedOut.riskScore, 0.0001);
        assertEquals("CRITICAL", typedOut.level);

        FunctionResult asyncRes = client.functions()
                .executeOnObjectAsync("tck_equipment", "EQ-001", "calc_equipment_risk_score", null);
        assertEquals("RUNNING", asyncRes.getStatus());
        assertEquals(
                "/api/v1/ontology/objects/tck_equipment/instances/EQ-001/functions/calc_equipment_risk_score:execute-async",
                paths.get(2));
        assertEquals(0, bodies.get(2).size());
    }

    // ---- 5. Safe Auto-Retry (429 Retry-After, 503, IOException) + Unsafe POST No-Retry ----

    @Test
    void safeAutoRetryHonorsRetryAfterAndNeverRetriesUnsafePosts() {
        final AtomicInteger attempts = new AtomicInteger(0);
        HttpTransport flakyTransport = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                int n = attempts.incrementAndGet();
                if (url.endsWith("/api/v1/ontology/sdk/schema") || url.endsWith("/api/v1/ontology/schema")) {
                    if (n == 1) {
                        Map<String, List<String>> hdrs = Collections.singletonMap(
                                "Retry-After", Collections.singletonList("0"));
                        return new HttpResponse(429, hdrs, "{\"code\":\"RATE_LIMITED\",\"message\":\"slow down\"}");
                    }
                    if (n == 2) {
                        throw new IOException("transient socket reset");
                    }
                    return jsonOk(Collections.<String, Object>singletonMap("workspaceId", "ws_retry_ok"));
                }
                if (url.endsWith("/api/v1/ontology/query")) {
                    if (n == 1) {
                        return new HttpResponse(503, Collections.<String, List<String>>emptyMap(), "{\"message\":\"unavailable\"}");
                    }
                    return jsonPage(Collections.<Map<String, Object>>emptyList(), 0, 1, 20);
                }
                if (url.endsWith("/api/v1/ontology/objects/tck_equipment")) {
                    if (n == 1) {
                        return new HttpResponse(503, Collections.<String, List<String>>emptyMap(), "{\"code\":\"UNAVAILABLE\",\"message\":\"upstream down\"}");
                    }
                    return jsonOk(Collections.<String, Object>singletonMap("affectedRows", Integer.valueOf(1)));
                }
                return jsonOk(Collections.<String, Object>emptyMap());
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(flakyTransport)
                .retryConfig(RetryConfig.builder()
                        .maxRetries(2)
                        .baseDelayMs(1L)
                        .maxDelayMs(10L)
                        .jitter(false)
                        .build())
                .build();

        // 1) GET retries on 429 (Retry-After) + IOException and succeeds on 3rd attempt
        attempts.set(0);
        Map<String, Object> schema = client.getSchema();
        assertEquals("ws_retry_ok", schema.get("workspaceId"));
        assertEquals(3, attempts.get());

        // 2) Read-only POST /api/v1/ontology/query retries on 503 and succeeds on 2nd attempt
        attempts.set(0);
        assertEquals(0L, client.objectSet("tck_equipment", SimpleEquip.class).count());
        assertEquals(2, attempts.get());

        // 3) Unsafe POST without Idempotency-Key MUST NOT retry on 503 (exactly 1 attempt!)
        attempts.set(0);
        LoambaseException ex = assertThrows(LoambaseException.class, new Executable() {
            @Override
            public void execute() {
                client.objectSet("tck_equipment", SimpleEquip.class)
                        .create(Collections.<String, Object>singletonMap("equip_id", "EQ-X"));
            }
        });
        assertEquals(503, ex.getStatusCode());
        assertEquals(1, attempts.get());

        // 4) Mutating POST WITH Idempotency-Key IS safe to retry and succeeds on 2nd attempt!
        attempts.set(0);
        assertEquals(
                1,
                client.objectSet("tck_equipment", SimpleEquip.class)
                        .create(Collections.<String, Object>singletonMap("equip_id", "EQ-X"), "idem-safe-1")
                        .getAffectedRows());
        assertEquals(2, attempts.get());

        // 5) RetryConfig.disabled() never retries even on GET
        LoambaseClient noRetryClient = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(flakyTransport)
                .retryConfig(RetryConfig.disabled())
                .build();
        attempts.set(0);
        LoambaseException exDisabled = assertThrows(LoambaseException.class, new Executable() {
            @Override
            public void execute() {
                noRetryClient.getSchema();
            }
        });
        assertEquals(429, exDisabled.getStatusCode());
        assertEquals(1, attempts.get());

        // 6) Verify Retry-After parser & backoff calculation
        assertEquals(Long.valueOf(2000L), RetryConfig.parseRetryAfterMs("2"));
        assertEquals(Long.valueOf(2000L), RetryConfig.defaults().computeDelayMs(1, Long.valueOf(2000L)));
        assertTrue(LoambaseClient.isSafeToRetry("POST", "/api/v1/ontology/objects/x/timeseries/y:query", null));
        assertTrue(LoambaseClient.isSafeToRetry("POST", "/api/v1/ontology/decision-models/m:evaluate", null));
        assertTrue(LoambaseClient.isSafeToRetry("POST", "/api/v1/ontology/query/explain", null));
        assertTrue(LoambaseClient.isSafeToRetry("POST", "/api/v1/view-runtime/dashboard/query", null));
        assertTrue(LoambaseClient.isSafeToRetry("POST", "/api/v1/ontology/query/slices", null));
        assertFalse(LoambaseClient.isSafeToRetry("POST", "/api/v1/functions/risk/execute", null));
    }

    // ---- 6. RequestObserver + W3C traceparent ----

    @Test
    void requestObserverAndW3cTraceparentHookObserveSuccessAndFailure() {
        final List<String> events = new ArrayList<String>();
        final AtomicReference<String> capturedTraceparent = new AtomicReference<String>();

        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                capturedTraceparent.set(headers.get("traceparent"));
                if (url.endsWith("/fail")) {
                    return new HttpResponse(
                            500,
                            Collections.singletonMap("X-Trace-Id", Collections.singletonList("tr_err_500")),
                            "{\"code\":\"INTERNAL_ERROR\",\"message\":\"boom\"}");
                }
                return new HttpResponse(
                        200,
                        Collections.singletonMap("X-Trace-Id", Collections.singletonList("tr_ok_200")),
                        "{\"code\":200,\"data\":{\"ok\":true}}");
            }
        };

        RequestObserver observer = new RequestObserver() {
            @Override
            public void onRequest(String method, String path, Map<String, String> headers) {
                events.add("REQ:" + method + ":" + path + ":" + headers.get("traceparent"));
            }

            @Override
            public void onResponse(String method, String path, int statusCode, long durationMs, String traceId) {
                events.add("RESP:" + statusCode + ":" + traceId);
            }

            @Override
            public void onError(String method, String path, Throwable error, long durationMs) {
                events.add("ERR:" + error.getClass().getSimpleName());
            }
        };

        final String traceparent = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(stub)
                .retryConfig(RetryConfig.disabled())
                .requestObserver(observer)
                .traceparentProvider(new Supplier<String>() {
                    @Override
                    public String get() {
                        return traceparent;
                    }
                })
                .build();

        assertTrue(client.getJson("/ok").get("ok").asBoolean());
        assertEquals(traceparent, capturedTraceparent.get());

        assertThrows(LoambaseException.class, new Executable() {
            @Override
            public void execute() {
                client.getJson("/fail");
            }
        });

        assertEquals(
                Arrays.asList(
                        "REQ:GET:/ok:" + traceparent,
                        "RESP:200:tr_ok_200",
                        "REQ:GET:/fail:" + traceparent,
                        "RESP:500:tr_err_500",
                        "ERR:LoambaseException"),
                events);
    }

    // ---- 7. LoambaseClient.fromEnv() ----

    @Test
    void fromEnvSupportsPatAndPrefersServicePrincipalOAuth() {
        Map<String, String> patEnv = new LinkedHashMap<String, String>();
        patEnv.put("LOAMBASE_BASE_URL", "https://api.loambase.test/");
        patEnv.put("LOAMBASE_WORKSPACE_ID", "ws_env");
        patEnv.put("LOAMBASE_TENANT_ID", "tenant_env");
        patEnv.put("LOAMBASE_TOKEN", "pat_secret_123");

        LoambaseClient patClient = LoambaseClient.fromEnv(patEnv);
        assertEquals("https://api.loambase.test", patClient.getBaseUrl());
        assertEquals("ws_env", patClient.getWorkspaceId());
        assertEquals("tenant_env", patClient.getTenantId());
        assertInstanceOf(PatTokenProvider.class, patClient.getTokenProvider());
        assertEquals("pat_secret_123", patClient.getTokenProvider().getToken());

        // Prefers CLIENT_ID + CLIENT_SECRET over LOAMBASE_TOKEN
        Map<String, String> spEnv = new LinkedHashMap<String, String>(patEnv);
        spEnv.put("LOAMBASE_CLIENT_ID", "sp_id");
        spEnv.put("LOAMBASE_CLIENT_SECRET", "sp_secret");
        LoambaseClient spClient = LoambaseClient.fromEnv(spEnv);
        assertInstanceOf(ServicePrincipalTokenProvider.class, spClient.getTokenProvider());
        ServicePrincipalTokenProvider spProvider = (ServicePrincipalTokenProvider) spClient.getTokenProvider();
        assertEquals("https://api.loambase.test/api/v1/iam/oauth/token", spProvider.getTokenEndpoint());
        assertEquals("tenant_env", spProvider.getTenantId());
        assertTrue(spProvider.isFormEncoded());

        // Missing LOAMBASE_BASE_URL throws IllegalArgumentException
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                LoambaseClient.fromEnv(Collections.<String, String>emptyMap());
            }
        });
    }

    // ---- 8. computeSchemaFingerprint() & verifySchema() ----

    @Test
    void schemaFingerprintIsDeterministicAndVerifySchemaDetectsDrift() throws Exception {
        Path tckSchemaPath = resolveTckSchemaPath();
        JsonNode tckSchema = MAPPER.readTree(new String(Files.readAllBytes(tckSchemaPath), StandardCharsets.UTF_8));
        String fp = LoambaseClient.computeSchemaFingerprint(tckSchema);
        assertNotNull(fp);
        assertEquals(12, fp.length());
        assertTrue(fp.matches("^[0-9a-f]{12}$"));

        // Reordering objectTypes/properties/functions produces the EXACT same fingerprint
        String jsonA = "{\"objectTypes\":["
                + "{\"name\":\"b_obj\",\"primaryKeyProperty\":\"id\",\"properties\":[{\"propertyApiName\":\"z\",\"dataType\":\"STRING\"},{\"propertyApiName\":\"a\",\"dataType\":\"INTEGER\"}]},"
                + "{\"name\":\"a_obj\",\"primaryKeyProperty\":\"id\",\"properties\":[{\"propertyApiName\":\"id\",\"dataType\":\"STRING\",\"writable\":false}]}"
                + "],\"functions\":[{\"apiName\":\"fn_b\",\"scopeType\":\"OBJECT\",\"targetObjectName\":\"a_obj\"},{\"apiName\":\"fn_a\"}]}";
        String jsonB = "{\"objectTypes\":["
                + "{\"name\":\"a_obj\",\"primaryKeyProperty\":\"id\",\"properties\":[{\"propertyApiName\":\"id\",\"dataType\":\"STRING\",\"propertyKind\":\"DERIVED\"}]},"
                + "{\"name\":\"b_obj\",\"primaryKeyProperty\":\"id\",\"properties\":[{\"propertyApiName\":\"a\",\"dataType\":\"INTEGER\"},{\"propertyApiName\":\"z\",\"dataType\":\"STRING\"}]}"
                + "],\"functions\":[{\"apiName\":\"fn_a\",\"scopeType\":\"GLOBAL\"},{\"apiName\":\"fn_b\",\"scopeType\":\"OBJECT\",\"targetObjectName\":\"a_obj\"}]}";
        assertEquals(
                LoambaseClient.computeSchemaFingerprint(MAPPER.readTree(jsonA)),
                LoambaseClient.computeSchemaFingerprint(MAPPER.readTree(jsonB)));

        // verifySchema matched & drifted
        HttpTransport schemaTransport = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                return new HttpResponse(
                        200,
                        Collections.<String, List<String>>emptyMap(),
                        "{\"code\":200,\"data\":" + MAPPER.writeValueAsString(tckSchema) + "}");
            }
        };
        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("https://api.example.com")
                .transport(schemaTransport)
                .build();

        SchemaVerificationResult ok = client.verifySchema(fp);
        assertTrue(ok.isMatched());
        assertEquals(fp, ok.getExpectedFingerprint());
        assertEquals(fp, ok.getActualFingerprint());

        SchemaVerificationResult drifted = client.verifySchema("000000000000");
        assertFalse(drifted.isMatched());
        assertEquals("000000000000", drifted.getExpectedFingerprint());
        assertEquals(fp, drifted.getActualFingerprint());
        assertTrue(drifted.getMessage().contains("drift"));
    }

    // ---- 9. Remote External Function HMAC Verifier & Dispatcher ----

    static final class SampleRemoteBean {
        @LoambaseFunction(apiName = "calc_equipment_risk_score")
        RiskOut calcRisk(RiskParams input, RemoteFunctionContext ctx) {
            double score = (input != null && input.windowHours != null ? input.windowHours.intValue() : 12) * 0.01;
            return new RiskOut(score, ctx.getObjectName() + ":" + ctx.getPrimaryKey() + ":" + ctx.getTraceId());
        }

        @LoambaseFunction(apiName = "ping_ctx")
        Map<String, Object> ping(RemoteFunctionContext ctx) {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            map.put("apiName", ctx.getApiName());
            map.put("traceparent", ctx.getTraceparent());
            return map;
        }
    }

    @Test
    void remoteFunctionVerifierAndDispatcherValidateHmacAndInvokeAnnotatedBeans() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC);
        RemoteFunctionVerifier verifier = new RemoteFunctionVerifier("super-secret-key", 300L, fixedClock);

        String body = "{\"input\":{\"windowHours\":24},\"objectName\":\"tck_equipment\",\"primaryKey\":\"EQ-001\",\"traceId\":\"tr_rem_1\"}";
        String ts = "1700000000";
        String validSig = verifier.sign(ts, body);
        assertTrue(validSig.startsWith("sha256="));
        assertTrue(verifier.verify(ts, validSig, body));
        assertFalse(verifier.verify(ts, validSig, body + " "));
        assertFalse(verifier.verify(ts, "sha256=deadbeef", body));
        assertFalse(verifier.verify("1699990000", verifier.sign("1699990000", body), body)); // outside 300s skew

        RemoteFunctionDispatcher dispatcher = RemoteFunctionDispatcher.builder()
                .verifier(verifier)
                .build()
                .registerBean(new SampleRemoteBean())
                .register("double_window", RiskParams.class, new Function<RiskParams, Integer>() {
                    @Override
                    public Integer apply(RiskParams p) {
                        return Integer.valueOf(p.windowHours.intValue() * 2);
                    }
                });

        assertTrue(dispatcher.hasHandler("calc_equipment_risk_score"));
        assertTrue(dispatcher.hasHandler("ping_ctx"));
        assertTrue(dispatcher.hasHandler("double_window"));

        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("x-loambase-timestamp", ts);
        headers.put("x-loambase-signature", validSig);
        headers.put("traceparent", "00-11111111111111111111111111111111-2222222222222222-01");

        String responseJson = dispatcher.dispatch("calc_equipment_risk_score", headers, body);
        JsonNode respNode = MAPPER.readTree(responseJson);
        assertTrue(respNode.get("success").asBoolean());
        assertEquals(0.24, respNode.get("resultJson").get("riskScore").asDouble(), 0.0001);
        assertEquals("tck_equipment:EQ-001:tr_rem_1", respNode.get("resultJson").get("level").asText());

        // Context-only annotated handler
        String pingJson = dispatcher.dispatch("ping_ctx", headers, body);
        JsonNode pingNode = MAPPER.readTree(pingJson);
        assertTrue(pingNode.get("success").asBoolean());
        assertEquals("ping_ctx", pingNode.get("resultJson").get("apiName").asText());
        assertEquals(
                "00-11111111111111111111111111111111-2222222222222222-01",
                pingNode.get("resultJson").get("traceparent").asText());

        // Programmatic handler
        String dblJson = dispatcher.dispatch("double_window", headers, body);
        JsonNode dblNode = MAPPER.readTree(dblJson);
        assertTrue(dblNode.get("success").asBoolean());
        assertEquals(48, dblNode.get("resultJson").asInt());

        // Bad signature -> 401 INVALID_SIGNATURE
        Map<String, String> badHeaders = new LinkedHashMap<String, String>(headers);
        badHeaders.put("x-loambase-signature", "sha256=0000");
        LoambaseException sigEx = assertThrows(LoambaseException.class, new Executable() {
            @Override
            public void execute() {
                dispatcher.dispatch("calc_equipment_risk_score", badHeaders, body);
            }
        });
        assertEquals(401, sigEx.getStatusCode());
        assertEquals("INVALID_SIGNATURE", sigEx.getErrorCode());

        // Unknown function -> 404 FUNCTION_NOT_FOUND
        LoambaseException notFoundEx = assertThrows(LoambaseException.class, new Executable() {
            @Override
            public void execute() {
                dispatcher.dispatch("missing_fn", headers, body);
            }
        });
        assertEquals(404, notFoundEx.getStatusCode());
        assertEquals("FUNCTION_NOT_FOUND", notFoundEx.getErrorCode());
    }

    // ---- Test DTOs & Helpers ----

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class SimpleEquip {
        @JsonProperty("equip_id")
        public String equipId;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class SimpleWorkOrder {
        @JsonProperty("wo_id")
        public String woId;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class RiskParams {
        private final Integer windowHours;

        @JsonCreator
        RiskParams(@JsonProperty("windowHours") Integer windowHours) {
            this.windowHours = windowHours;
        }

        @JsonProperty("windowHours")
        public Integer getWindowHours() {
            return windowHours;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class RiskOut {
        public final double riskScore;
        public final String level;

        @JsonCreator
        RiskOut(@JsonProperty("riskScore") double riskScore, @JsonProperty("level") String level) {
            this.riskScore = riskScore;
            this.level = level;
        }
    }

    private static HttpResponse jsonOk(Object data) throws IOException {
        Map<String, Object> env = new LinkedHashMap<String, Object>();
        env.put("code", Integer.valueOf(200));
        env.put("data", data);
        return new HttpResponse(200, Collections.<String, List<String>>emptyMap(), MAPPER.writeValueAsString(env));
    }

    private static HttpResponse jsonPage(List<Map<String, Object>> records, int total, int current, int size)
            throws IOException {
        Map<String, Object> page = new LinkedHashMap<String, Object>();
        page.put("total", Integer.valueOf(total));
        page.put("current", Integer.valueOf(current));
        page.put("size", Integer.valueOf(size));
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("records", records);
        data.put("page", page);
        return jsonOk(data);
    }

    private static Path resolveTckSchemaPath() {
        Path[] candidates = new Path[] {
                Paths.get("../../../tck/fixtures/schema.json"),
                Paths.get("../../tck/fixtures/schema.json"),
                Paths.get("../tck/fixtures/schema.json"),
                Paths.get("tck/fixtures/schema.json"),
                Paths.get("osdk/tck/fixtures/schema.json")
        };
        for (Path p : candidates) {
            Path resolved = p.toAbsolutePath().normalize();
            if (Files.exists(resolved)) {
                return resolved;
            }
        }
        throw new IllegalStateException("Could not locate osdk/tck/fixtures/schema.json");
    }
}
