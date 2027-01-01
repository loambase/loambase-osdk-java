package com.loambase.osdk.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.action.ActionRequest;
import com.loambase.osdk.runtime.action.ActionResult;
import com.loambase.osdk.runtime.function.FunctionResult;
import com.loambase.osdk.runtime.metric.MetricResult;
import com.loambase.osdk.runtime.query.AggregateSpec;
import com.loambase.osdk.runtime.query.FilterExpr;
import com.loambase.osdk.runtime.query.PageResult;
import com.loambase.osdk.runtime.timeseries.TimeSeriesPoint;
import com.loambase.osdk.runtime.timeseries.TimeSeriesQuery;
import com.loambase.osdk.runtime.timeseries.TimeSeriesResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Unit and HTTP-mock integration tests for Phase 1 strongly-typed runtime APIs
 * while verifying 100% JDK 8 & backward compatibility.
 */
class StrongTypingRuntimeTest {

    private static final ObjectMapper MAPPER = LoambaseClient.createDefaultObjectMapper();

    private static HttpServer server;
    private static String baseUrl;
    private static JsonNode queryFixture;
    private static JsonNode actionFixture;
    private static JsonNode errorFixture;

    private static final AtomicReference<JsonNode> LAST_BODY = new AtomicReference<JsonNode>();
    private static final AtomicReference<String> LAST_PATH = new AtomicReference<String>();

    @BeforeAll
    static void startServer() throws IOException {
        Path fixturesDir = resolveFixturesDir();
        queryFixture = readJson(fixturesDir.resolve("query-cases.json"));
        actionFixture = readJson(fixturesDir.resolve("action-cases.json"));
        errorFixture = readJson(fixturesDir.resolve("error-and-masking-cases.json"));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new TypedMockHandler());
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @BeforeEach
    void reset() {
        LAST_BODY.set(null);
        LAST_PATH.set(null);
    }

    private LoambaseClient newClient(String token) {
        return LoambaseClient.builder()
                .baseUrl(baseUrl)
                .token(token)
                .workspaceId("ws_tck_standard")
                .build();
    }

    // ---- 1. ObjectSet.aggregate typed overloads ----

    @Test
    void objectSetAggregateTypedWithGroupByAndVarargs() {
        LoambaseClient client = newClient("valid-pat-token");

        PageResult<StatusAssetAggRow> grouped = client.rawObjectSet("tck_equipment")
                .aggregate(
                        Arrays.asList(
                                AggregateSpec.sum("unit_cost_cny", "total_asset_value"),
                                AggregateSpec.count("equip_id", "equip_count")),
                        Collections.singletonList("status"),
                        StatusAssetAggRow.class);

        assertEquals(2L, grouped.getTotal());
        assertEquals(2, grouped.getRecords().size());
        StatusAssetAggRow first = grouped.getRecords().get(0);
        assertEquals("RUNNING", first.status);
        assertEquals(new BigDecimal("1250000.75"), first.totalAssetValue);
        assertEquals(Long.valueOf(1L), first.equipCount);

        StatusAssetAggRow second = grouped.getRecords().get(1);
        assertEquals("FAULT", second.status);
        assertEquals(new BigDecimal("860000.25"), second.totalAssetValue);

        // Varargs typed overload without groupBy
        PageResult<StatusAssetAggRow> varargsTyped = client.rawObjectSet("tck_equipment")
                .aggregate(
                        StatusAssetAggRow.class,
                        AggregateSpec.sum("unit_cost_cny", "total_asset_value"),
                        AggregateSpec.count("equip_id", "equip_count"));
        assertEquals(2, varargsTyped.getRecords().size());
        assertEquals("RUNNING", varargsTyped.getRecords().get(0).status);

        // Existing untyped overload delegates cleanly
        PageResult<Map<String, Object>> untyped = client.rawObjectSet("tck_equipment")
                .aggregate(AggregateSpec.sum("unit_cost_cny", "total_asset_value"));
        assertEquals(2, untyped.getRecords().size());
        assertEquals("RUNNING", untyped.getRecords().get(0).get("status"));

        // Validation guards
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                client.rawObjectSet("tck_equipment").aggregate(
                        Collections.singletonList(AggregateSpec.count("equip_id", "c")),
                        Collections.<String>emptyList(),
                        null);
            }
        });
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                client.rawObjectSet("tck_equipment").aggregate(StatusAssetAggRow.class);
            }
        });
    }

    // ---- 2. FunctionClient typed execute overloads ----

    @Test
    void functionClientTypedInputAndOutputOverloads() {
        LoambaseClient client = newClient("valid-pat-token");
        RiskScoreInput pojoInput = new RiskScoreInput("EQ-001", Integer.valueOf(24), new BigDecimal("0.75"));

        // execute(apiName, Object)
        FunctionResult res = client.functions().execute("calc_equipment_risk_score", pojoInput);
        assertTrue(res.isSucceeded());
        assertEquals("EQ-001", LAST_BODY.get().get("equipId").asText());
        assertEquals(24, LAST_BODY.get().get("windowHours").asInt());
        assertEquals(0, new BigDecimal("0.75").compareTo(LAST_BODY.get().get("threshold").decimalValue()));

        // execute(apiName, Object, Class<R>)
        RiskScoreOutput typedOut = client.functions().execute(
                "calc_equipment_risk_score",
                pojoInput,
                RiskScoreOutput.class);
        assertNotNull(typedOut);
        assertEquals(0.87, typedOut.riskScore, 0.0001);
        assertEquals("HIGH", typedOut.level);

        // execute(apiName, Object) with null Object -> empty JSON object
        Object nullInput = null;
        FunctionResult nullRes = client.functions().execute("calc_equipment_risk_score", nullInput);
        assertTrue(nullRes.isSucceeded());
        assertEquals(0, LAST_BODY.get().size());

        // execute(apiName, Object) with Map statically typed as Object
        Map<String, Object> mapInput = new LinkedHashMap<String, Object>();
        mapInput.put("equipId", "EQ-002");
        Object mapAsObject = mapInput;
        RiskScoreOutput fromMapObj = client.functions().execute(
                "calc_equipment_risk_score",
                mapAsObject,
                RiskScoreOutput.class);
        assertEquals("HIGH", fromMapObj.level);
        assertEquals("EQ-002", LAST_BODY.get().get("equipId").asText());

        // executeAsync(apiName, Object)
        FunctionResult asyncRes = client.functions().executeAsync("calc_equipment_risk_score", pojoInput);
        assertTrue(asyncRes.isSucceeded());
        assertEquals("/api/v1/functions/calc_equipment_risk_score:execute-async", LAST_PATH.get());
        assertEquals("EQ-001", LAST_BODY.get().get("equipId").asText());
    }

    // ---- 3. ActionRequest typed input & ActionResult typed conversion ----

    @Test
    void actionRequestTypedInputMergingAndActionResultTypedAccessors() {
        DispatchMaintenanceInput pojo = new DispatchMaintenanceInput(
                "MEDIUM",
                "Scheduled bearing check",
                new BigDecimal("1500.50"));

        ActionRequest reqWithOverride = ActionRequest.builder()
                .primaryKeyValue("EQ-002")
                .input(pojo)
                .param("priority", "HIGH")
                .param("extra_flag", Boolean.TRUE)
                .idempotencyKey("idem-typed-001")
                .build();

        assertSame(pojo, reqWithOverride.getTypedInput());

        // Verify toWireMap(boolean, ObjectMapper) merges explicit .param(...) on top of typedInput
        Map<String, Object> wire = reqWithOverride.toWireMap(false, MAPPER);
        @SuppressWarnings("unchecked")
        Map<String, Object> wireInput = (Map<String, Object>) wire.get("input");
        assertEquals("HIGH", wireInput.get("priority"));
        assertEquals("Scheduled bearing check", wireInput.get("reason"));
        assertEquals(0, new BigDecimal("1500.50").compareTo(new BigDecimal(String.valueOf(wireInput.get("budget_cny")))));
        assertEquals(Boolean.TRUE, wireInput.get("extra_flag"));

        // Existing 1-arg toWireMap(boolean) also works when typedInput is set
        Map<String, Object> wire1Arg = reqWithOverride.toWireMap(true);
        assertEquals(Boolean.TRUE, wire1Arg.get("dryRun"));
        @SuppressWarnings("unchecked")
        Map<String, Object> wire1ArgInput = (Map<String, Object>) wire1Arg.get("input");
        assertEquals("HIGH", wire1ArgInput.get("priority"));
        assertEquals("Scheduled bearing check", wire1ArgInput.get("reason"));

        // ActionRequest.of(Object)
        ActionRequest ofPojo = ActionRequest.of(pojo);
        assertSame(pojo, ofPojo.getTypedInput());

        // Replacing with Map clears typedInput
        ActionRequest replacedWithMap = ActionRequest.builder()
                .input(pojo)
                .input(Collections.<String, Object>singletonMap("priority", "LOW"))
                .build();
        assertNull(replacedWithMap.getTypedInput());
        assertEquals("LOW", replacedWithMap.getInput().get("priority"));

        // End-to-end ActionClient execute + getDataAs & dryRun + getDiffPreviewAs
        LoambaseClient client = newClient("valid-pat-token");
        ActionResult execResult = client.actions().execute("tck_equipment", "dispatch_maintenance", reqWithOverride);
        assertTrue(execResult.isSuccess());
        assertEquals("HIGH", LAST_BODY.get().get("input").get("priority").asText());
        assertEquals("Scheduled bearing check", LAST_BODY.get().get("input").get("reason").asText());
        assertEquals(0, new BigDecimal("1500.50").compareTo(LAST_BODY.get().get("input").get("budget_cny").decimalValue()));

        DispatchActionData typedData = execResult.getDataAs(DispatchActionData.class);
        assertNotNull(typedData);
        assertTrue(typedData.dispatched);
        assertEquals("WO-2026-010", typedData.workOrderId);

        ActionResult dryResult = client.actions().dryRun("tck_equipment", "dispatch_maintenance", reqWithOverride);
        assertTrue(dryResult.isDryRun());
        DryRunPreview preview = dryResult.getDiffPreviewAs(DryRunPreview.class);
        assertNotNull(preview);
        assertEquals("tck_equipment", preview.affectedObject);
        assertEquals("EQ-002", preview.primaryKey);
        assertEquals(1, preview.changes.size());
        assertEquals("status", preview.changes.get(0).field);
        assertEquals("FAULT", preview.changes.get(0).before);
        assertEquals("IDLE", preview.changes.get(0).after);

        // Legacy 12-arg ActionResult constructor compatibility + fallback ObjectMapper
        Map<String, Object> rawData = new LinkedHashMap<String, Object>();
        rawData.put("dispatched", Boolean.TRUE);
        rawData.put("workOrderId", "WO-LEGACY-1");
        ActionResult legacyResult = new ActionResult(
                true, false, false, "run_legacy", "SUCCESS", null,
                null, rawData, null, Collections.<String>emptyList(), "tr_legacy", rawData);
        DispatchActionData legacyTyped = legacyResult.getDataAs(DispatchActionData.class);
        assertEquals("WO-LEGACY-1", legacyTyped.workOrderId);
        assertNull(legacyResult.getDiffPreviewAs(DryRunPreview.class));
        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                legacyResult.getDataAs(null);
            }
        });
    }

    // ---- 4. MetricResult.getRowsAs ----

    @Test
    void metricResultGetRowsAsTypedAndLegacyConstructor() {
        LoambaseClient client = newClient("valid-pat-token");

        MetricResult base = client.metrics().evaluateBase(
                "tck_equipment",
                "total_asset_value",
                null,
                Collections.singletonList("status"));
        List<StatusAssetAggRow> baseRows = base.getRowsAs(StatusAssetAggRow.class);
        assertEquals(2, baseRows.size());
        assertEquals("RUNNING", baseRows.get(0).status);
        assertEquals(new BigDecimal("1250000.75"), baseRows.get(0).totalAssetValue);

        MetricResult derived = client.metrics().evaluateDerived(
                "tck_equipment",
                "avg_oee_pct",
                FilterExpr.eq("status", "RUNNING"),
                Collections.<String>emptyList());
        List<AvgOeeRow> derivedRows = derived.getRowsAs(AvgOeeRow.class);
        assertEquals(1, derivedRows.size());
        assertEquals(new BigDecimal("74.85"), derivedRows.get(0).avgOeePct);

        // Legacy 4-arg MetricResult constructor compatibility
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("avg_oee_pct", "91.25");
        MetricResult legacyMetric = new MetricResult(
                new BigDecimal("91.25"),
                Collections.singletonList(row),
                Collections.<String, String>emptyMap(),
                Collections.<String>emptyList());
        List<AvgOeeRow> legacyRows = legacyMetric.getRowsAs(AvgOeeRow.class);
        assertEquals(1, legacyRows.size());
        assertEquals(new BigDecimal("91.25"), legacyRows.get(0).avgOeePct);

        assertThrows(IllegalArgumentException.class, new Executable() {
            @Override
            public void execute() {
                legacyMetric.getRowsAs(null);
            }
        });
    }

    // ---- 5. TimeSeriesPoint.getDecimalValue & getDoubleValue ----

    @Test
    void timeSeriesPointDecimalAndDoubleValueAccessors() {
        TimeSeriesPoint bdPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", new BigDecimal("12345.6789"), null);
        assertEquals(new BigDecimal("12345.6789"), bdPoint.getDecimalValue());
        assertEquals(12345.6789, bdPoint.getDoubleValue().doubleValue(), 0.00001);

        TimeSeriesPoint intPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", Integer.valueOf(42), null);
        assertEquals(new BigDecimal("42"), intPoint.getDecimalValue());
        assertEquals(42.0, intPoint.getDoubleValue().doubleValue(), 0.0001);

        TimeSeriesPoint strPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", "  51.60  ", null);
        assertEquals(new BigDecimal("51.60"), strPoint.getDecimalValue());
        assertEquals(51.6, strPoint.getDoubleValue().doubleValue(), 0.0001);

        TimeSeriesPoint nullPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", null, null);
        assertNull(nullPoint.getDecimalValue());
        assertNull(nullPoint.getDoubleValue());

        TimeSeriesPoint nanPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", Double.valueOf(Double.NaN), null);
        assertNull(nanPoint.getDecimalValue());
        assertNull(nanPoint.getDoubleValue());

        TimeSeriesPoint infPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", Double.valueOf(Double.POSITIVE_INFINITY), null);
        assertNull(infPoint.getDecimalValue());
        assertNull(infPoint.getDoubleValue());

        TimeSeriesPoint textPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", "OFFLINE", null);
        assertNull(textPoint.getDecimalValue());
        assertNull(textPoint.getDoubleValue());

        TimeSeriesPoint blankPoint = new TimeSeriesPoint("2026-12-30T08:00:00Z", "   ", null);
        assertNull(blankPoint.getDecimalValue());
        assertNull(blankPoint.getDoubleValue());

        // End-to-end via TimeSeriesClient
        LoambaseClient client = newClient("valid-pat-token");
        TimeSeriesResult ts = client.timeSeries().query(
                "tck_equipment",
                "spindle_temp_ts",
                TimeSeriesQuery.builder()
                        .primaryKeys("EQ-001")
                        .startTime(Instant.parse("2026-12-30T08:00:00Z"))
                        .endTime(Instant.parse("2026-12-30T08:30:00Z"))
                        .build());
        TimeSeriesPoint p0 = ts.getSeries().get(0).getPoints().get(0);
        assertEquals(new BigDecimal("48.2"), p0.getDecimalValue());
        assertEquals(48.2, p0.getDoubleValue().doubleValue(), 0.0001);
        assertEquals(48.2, p0.getNumericValue().doubleValue(), 0.0001);
    }

    // ---- 6. PageResult.formatField ----

    @Test
    void pageResultFormatFieldInstanceHelper() {
        LoambaseClient memberClient = newClient("member-token");
        PageResult<Map<String, Object>> page = memberClient.rawObjectSet("tck_equipment").fetchPage();

        assertEquals("***", page.formatField(page.getRecords().get(0).get("owner_phone"), "owner_phone"));
        assertEquals("***", page.formatField(null, "owner_phone"));
        assertEquals("***", page.formatField(Double.valueOf(Double.NaN), "owner_phone"));
        assertEquals("EQ-001", page.formatField("EQ-001", "equip_id"));
        assertEquals("", page.formatField(null, "equip_id"));
        assertEquals("-", page.formatField(Double.valueOf(Double.NaN), "equip_id"));

        Map<String, String> policies = new LinkedHashMap<String, String>();
        policies.put("secret_note", "REDACT");
        policies.put("phone_hash", "HASH");
        PageResult<String> synthetic = new PageResult<String>(
                Collections.singletonList("row1"), 1L, 1, 10, policies, Collections.<String>emptyList());
        assertEquals("[REDACTED]", synthetic.formatField(null, "secret_note"));
        assertEquals("sha256:abcd1234", synthetic.formatField("sha256:abcd1234", "phone_hash"));
    }

    // ---- Test DTOs ----

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class StatusAssetAggRow {
        @JsonProperty("status")
        public String status;
        @JsonProperty("total_asset_value")
        public BigDecimal totalAssetValue;
        @JsonProperty("equip_count")
        public Long equipCount;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AvgOeeRow {
        @JsonProperty("avg_oee_pct")
        public BigDecimal avgOeePct;
    }

    public static class RiskScoreInput {
        @JsonProperty("equipId")
        public final String equipId;
        @JsonProperty("windowHours")
        public final Integer windowHours;
        @JsonProperty("threshold")
        public final BigDecimal threshold;

        public RiskScoreInput(String equipId, Integer windowHours, BigDecimal threshold) {
            this.equipId = equipId;
            this.windowHours = windowHours;
            this.threshold = threshold;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RiskScoreOutput {
        @JsonProperty("riskScore")
        public double riskScore;
        @JsonProperty("level")
        public String level;
    }

    public static class DispatchMaintenanceInput {
        @JsonProperty("priority")
        public final String priority;
        @JsonProperty("reason")
        public final String reason;
        @JsonProperty("budget_cny")
        public final BigDecimal budgetCny;

        public DispatchMaintenanceInput(String priority, String reason, BigDecimal budgetCny) {
            this.priority = priority;
            this.reason = reason;
            this.budgetCny = budgetCny;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DispatchActionData {
        @JsonProperty("dispatched")
        public boolean dispatched;
        @JsonProperty("workOrderId")
        public String workOrderId;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DryRunChange {
        @JsonProperty("field")
        public String field;
        @JsonProperty("before")
        public String before;
        @JsonProperty("after")
        public String after;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class DryRunPreview {
        @JsonProperty("affectedObject")
        public String affectedObject;
        @JsonProperty("primaryKey")
        public String primaryKey;
        @JsonProperty("changes")
        public List<DryRunChange> changes;
    }

    // ---- Mock Server Helpers ----

    private static Path resolveFixturesDir() {
        Path[] candidates = new Path[] {
                Paths.get("../../../tck/fixtures"),
                Paths.get("../../tck/fixtures"),
                Paths.get("../tck/fixtures"),
                Paths.get("tck/fixtures"),
                Paths.get("osdk/tck/fixtures")
        };
        for (Path p : candidates) {
            Path resolved = p.toAbsolutePath().normalize();
            if (Files.isDirectory(resolved) && Files.exists(resolved.resolve("schema.json"))) {
                return resolved;
            }
        }
        throw new IllegalStateException("Could not locate osdk/tck/fixtures");
    }

    private static JsonNode readJson(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        return MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));
    }

    private static final class TypedMockHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            LAST_PATH.set(path);
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            String token = auth != null && auth.startsWith("Bearer ") ? auth.substring(7).trim() : "";

            String rawBody = readAll(exchange.getRequestBody());
            JsonNode bodyNode = rawBody.trim().isEmpty() ? MAPPER.createObjectNode() : MAPPER.readTree(rawBody);
            LAST_BODY.set(bodyNode);

            if ("/api/v1/ontology/query".equals(path)) {
                if ("member-token".equals(token)) {
                    sendJsonNode(exchange, 200, errorFixture.get("maskedMemberQueryResponse"));
                    return;
                }
                if ((bodyNode.has("aggregates") && bodyNode.get("aggregates").size() > 0)
                        || (bodyNode.has("aggregations") && bodyNode.get("aggregations").size() > 0)) {
                    sendEnvelope(exchange, queryFixture.get("aggregateResponse"));
                    return;
                }
            }
            if ("/api/v1/view-runtime/dashboard/query".equals(path)) {
                sendEnvelope(exchange, queryFixture.get("derivedMetricResponse"));
                return;
            }
            if (path.matches("/api/v1/ontology/objects/[^/]+/timeseries/[^/]+:query")) {
                sendEnvelope(exchange, queryFixture.get("timeSeriesResponse"));
                return;
            }
            if (path.matches("/api/v1/actions/objects/[^/]+/actions/[^/]+/(validate|dry-run|stage|run)")) {
                if (path.endsWith("/dry-run")) {
                    sendJsonNode(exchange, 200, actionFixture.get("dryRunResponse"));
                } else if (path.endsWith("/validate")) {
                    sendJsonNode(exchange, 200, actionFixture.get("validateResponse"));
                } else if (path.endsWith("/stage")) {
                    sendJsonNode(exchange, 200, actionFixture.get("stageResponse"));
                } else {
                    sendJsonNode(exchange, 200, actionFixture.get("executeResponse"));
                }
                return;
            }
            if (path.matches("/api/v1/functions/[^/]+(/execute|:execute-async)")) {
                sendJsonNode(exchange, 200, actionFixture.get("functionResponse"));
                return;
            }
            sendJsonNode(exchange, 404, MAPPER.createObjectNode().put("code", "NOT_FOUND"));
        }

        private static String readAll(InputStream is) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }

        private static void sendEnvelope(HttpExchange exchange, JsonNode data) throws IOException {
            Map<String, Object> env = new LinkedHashMap<String, Object>();
            env.put("code", Integer.valueOf(200));
            env.put("data", data);
            sendJsonNode(exchange, 200, MAPPER.valueToTree(env));
        }

        private static void sendJsonNode(HttpExchange exchange, int status, JsonNode node) throws IOException {
            byte[] bytes = MAPPER.writeValueAsBytes(node);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            exchange.sendResponseHeaders(status, bytes.length);
            OutputStream os = exchange.getResponseBody();
            try {
                os.write(bytes);
            } finally {
                os.close();
            }
        }
    }
}
