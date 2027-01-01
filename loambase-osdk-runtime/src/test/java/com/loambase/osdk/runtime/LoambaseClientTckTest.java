package com.loambase.osdk.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonValue;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.action.ActionRequest;
import com.loambase.osdk.runtime.action.ActionResult;
import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.function.FunctionResult;
import com.loambase.osdk.runtime.metric.MetricResult;
import com.loambase.osdk.runtime.query.AggregateSpec;
import com.loambase.osdk.runtime.query.FilterExpr;
import com.loambase.osdk.runtime.query.PageResult;
import com.loambase.osdk.runtime.query.SortSpec;
import com.loambase.osdk.runtime.timeseries.TimeSeriesQuery;
import com.loambase.osdk.runtime.timeseries.TimeSeriesResult;
import com.loambase.osdk.runtime.types.ValueTypeMeta;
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
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Offline cross-language TCK verification (TCK-01 through TCK-07) using JDK built-in {@link HttpServer}
 * backed by {@code osdk/tck/fixtures/*.json}.
 */
class LoambaseClientTckTest {

    private static final ObjectMapper MAPPER = LoambaseClient.createDefaultObjectMapper();

    private static HttpServer server;
    private static String baseUrl;
    private static JsonNode schemaFixture;
    private static JsonNode queryFixture;
    private static JsonNode actionFixture;
    private static JsonNode errorFixture;

    private static final AtomicReference<Map<String, String>> LAST_HEADERS = new AtomicReference<Map<String, String>>();
    private static final AtomicReference<JsonNode> LAST_BODY = new AtomicReference<JsonNode>();
    private static final AtomicInteger OAUTH_CALL_COUNT = new AtomicInteger(0);

    @BeforeAll
    static void startServer() throws IOException {
        Path fixturesDir = resolveFixturesDir();
        schemaFixture = readJson(fixturesDir.resolve("schema.json"));
        queryFixture = readJson(fixturesDir.resolve("query-cases.json"));
        actionFixture = readJson(fixturesDir.resolve("action-cases.json"));
        errorFixture = readJson(fixturesDir.resolve("error-and-masking-cases.json"));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new TckHandler());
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
    void resetCounters() {
        LAST_HEADERS.set(Collections.<String, String>emptyMap());
        LAST_BODY.set(null);
        OAUTH_CALL_COUNT.set(0);
    }

    private LoambaseClient newClient(String token) {
        return LoambaseClient.builder()
                .baseUrl(baseUrl)
                .token(token)
                .workspaceId("ws_tck_standard")
                .tenantId("tenant-1")
                .build();
    }

    // ---- TCK-01: Auth, Headers, 401/403, Service Principal OAuth2 ----

    @Test
    void tck01_authHeadersAndErrorParsing() {
        LoambaseClient client = newClient("valid-pat-token");
        Map<String, Object> schema = client.getSchema();
        assertEquals("ws_tck_standard", schema.get("workspaceId"));

        Map<String, String> captured = LAST_HEADERS.get();
        assertEquals("Bearer valid-pat-token", captured.get("Authorization"));
        assertEquals("ws_tck_standard", captured.get("X-workspace-id"));
        assertEquals("tenant-1", captured.get("X-tenant-id"));

        // 401 Unauthorized
        LoambaseClient invalidClient = newClient("invalid");
        LoambaseException ex401 = assertThrows(LoambaseException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                invalidClient.getSchema();
            }
        });
        assertTrue(ex401.isUnauthorized());
        assertEquals(401, ex401.getStatusCode());
        assertEquals("UNAUTHORIZED", ex401.getErrorCode());
        assertEquals("tr_tck_401", ex401.getTraceId());

        // 403 Cross-tenant Forbidden
        LoambaseClient crossTenant = newClient("tenant-b-token");
        LoambaseException ex403 = assertThrows(LoambaseException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                crossTenant.getSchema();
            }
        });
        assertTrue(ex403.isForbidden());
        assertEquals(403, ex403.getStatusCode());
        assertEquals("CROSS_TENANT_FORBIDDEN", ex403.getErrorCode());
        assertEquals("tr_tck_403", ex403.getTraceId());
    }

    @Test
    void tck01_servicePrincipalTokenCachingAndRefresh() {
        MutableClock clock = new MutableClock(1_700_000_000_000L);
        ServicePrincipalTokenProvider provider = ServicePrincipalTokenProvider.builder()
                .tokenEndpoint(baseUrl + "/oauth/token")
                .clientId("sp-client-1")
                .clientSecret("sp-secret-1")
                .scope("ontology:read ontology:write")
                .refreshMarginSeconds(60L)
                .clock(clock)
                .build();

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl(baseUrl)
                .tokenProvider(provider)
                .workspaceId("ws_tck_standard")
                .build();

        // First call fetches token
        assertEquals("sp-access-token-1", provider.getToken());
        assertEquals(1, OAUTH_CALL_COUNT.get());

        // Subsequent calls reuse cached token
        assertEquals("sp-access-token-1", provider.getToken());
        assertNotNull(client.listValueTypes());
        assertEquals(1, OAUTH_CALL_COUNT.get());
        assertEquals("Bearer sp-access-token-1", LAST_HEADERS.get().get("Authorization"));

        // Advance clock within refresh window (expires_in=3600, margin=60 -> refresh at +3540s)
        clock.advanceSeconds(3550L);
        assertEquals("sp-access-token-2", provider.getToken());
        assertEquals(2, OAUTH_CALL_COUNT.get());
    }

    // ---- TCK-02: 16 Physical Types + System ValueTypes + Enum Deserialization ----

    @Test
    void tck02_sixteenPhysicalTypesAndValueTypes() {
        LoambaseClient client = newClient("valid-pat-token");
        PageResult<EquipmentRecord> page = client.objectSet("tck_equipment", EquipmentRecord.class).fetchPage();
        assertEquals(2L, page.getTotal());
        assertEquals(2, page.getRecords().size());

        EquipmentRecord eq1 = page.getRecords().get(0);
        assertEquals("EQ-001", eq1.equipId);
        assertEquals("五轴龙门加工中心 A1", eq1.equipName);
        assertEquals("<p>主轴高精度校准完成</p>", eq1.notesRich);
        assertEquals(EquipmentStatus.RUNNING, eq1.status);
        assertEquals(Integer.valueOf(1), eq1.lineNo);
        assertEquals(Long.valueOf(900719925474001L), eq1.cycleCount);
        assertEquals(Double.valueOf(88.5), eq1.oeePct);
        assertEquals(new BigDecimal("1250000.75"), eq1.unitCostCny);
        assertEquals(Boolean.TRUE, eq1.isCritical);
        assertEquals(LocalDate.of(2024, 3, 15), eq1.commissionedDate);
        assertEquals(Instant.parse("2026-12-30T08:30:00Z"), eq1.lastHeartbeatAt);
        assertEquals(Arrays.<Object>asList("bottleneck", "cnc-5axis"), eq1.tags);
        assertEquals("Shenyang-CNC", eq1.specPayload.get("vendor"));
        assertEquals("Point", eq1.locationPoint.get("type"));
        assertEquals("Polygon", eq1.safetyZone.get("type"));
        assertEquals("media_doc_001", eq1.manualDoc);
        assertEquals(Arrays.<Object>asList("media_img_001", "media_img_002"), eq1.inspectionPhotos);
        assertEquals("13800138001", eq1.ownerPhone);

        List<ValueTypeMeta> valueTypes = client.listValueTypes();
        assertEquals(4, valueTypes.size());
        assertEquals("sys.currency_cny", valueTypes.get(0).getName());
        assertEquals("CNY", valueTypes.get(0).getUnit());
    }

    // ---- TCK-03: Filter AST Wire Equality, Sort, Pagination, Aggregate ----

    @Test
    void tck03_filterAstWireEqualitySortPaginationAndAggregate() {
        FilterExpr filter = FilterExpr.and(
                FilterExpr.eq("status", "RUNNING"),
                FilterExpr.gte("oee_pct", 80));

        JsonNode actualWire = MAPPER.valueToTree(filter.toRootWireMap());
        JsonNode expectedWire = queryFixture.get("expectedFilterWire");
        assertEquals(expectedWire, actualWire);

        // Chained where() calls produce identical AND wire representation
        LoambaseClient client = newClient("valid-pat-token");
        PageResult<EquipmentRecord> filtered = client.objectSet("tck_equipment", EquipmentRecord.class)
                .where(FilterExpr.eq("status", "RUNNING"))
                .where(FilterExpr.gte("oee_pct", 80))
                .orderBy(SortSpec.desc("oee_pct"))
                .select("equip_id", "equip_name", "status", "oee_pct")
                .limit(10)
                .fetchPage();

        assertEquals(expectedWire, LAST_BODY.get().get("filters"));
        assertEquals("DESC", LAST_BODY.get().get("sorts").get(0).get("direction").asText());
        assertEquals(1L, filtered.getTotal());
        assertEquals("EQ-001", filtered.getRecords().get(0).equipId);

        // Test all remaining filter operators wire format
        FilterExpr complex = FilterExpr.or(
                FilterExpr.not(FilterExpr.ne("status", "FAULT")),
                FilterExpr.and(
                        FilterExpr.gt("line_no", 0),
                        FilterExpr.lt("line_no", 10),
                        FilterExpr.lte("oee_pct", 100),
                        FilterExpr.in("status", "RUNNING", "IDLE"),
                        FilterExpr.nin("equip_id", "EQ-999"),
                        FilterExpr.contains("equip_name", "加工"),
                        FilterExpr.startsWith("equip_id", "EQ-"),
                        FilterExpr.endsWith("equip_id", "001"),
                        FilterExpr.isNotNull("owner_phone"),
                        FilterExpr.isNull("deleted_at")));
        JsonNode complexNode = MAPPER.valueToTree(complex.toRootWireMap());
        assertEquals("OR", complexNode.get("logicOperator").asText());
        assertEquals("NOT", complexNode.get("conditions").get(0).get("logicOperator").asText());
        assertEquals("IS_NULL", complexNode.get("conditions").get(1).get("conditions").get(9).get("operator").asText());
        assertFalse(complexNode.get("conditions").get(1).get("conditions").get(9).has("value"));

        // Pagination & count & fetchAll
        assertEquals(2L, client.objectSet("tck_equipment", EquipmentRecord.class).count());
        List<EquipmentRecord> all = client.objectSet("tck_equipment", EquipmentRecord.class)
                .orderBy(SortSpec.asc("line_no"))
                .fetchAll();
        assertEquals(2, all.size());
        assertEquals("EQ-001", all.get(0).equipId);
        assertEquals("EQ-002", all.get(1).equipId);

        // Aggregate
        PageResult<Map<String, Object>> agg = client.rawObjectSet("tck_equipment")
                .aggregate(
                        Arrays.asList(
                                AggregateSpec.sum("unit_cost_cny", "total_asset_value"),
                                AggregateSpec.count("equip_id", "equip_count")),
                        Collections.singletonList("status"));
        assertEquals(2, agg.getRecords().size());
        assertEquals("RUNNING", agg.getRecords().get(0).get("status"));
        assertEquals(1250000.75, ((Number) agg.getRecords().get(0).get("total_asset_value")).doubleValue(), 0.001);
    }

    // ---- TCK-04: Link Traverse, BASE & DERIVED Metrics, TimeSeries ----

    @Test
    void tck04_linkTraverseMetricsAndTimeSeries() {
        LoambaseClient client = newClient("valid-pat-token");

        // Link traversal
        PageResult<WorkOrderRecord> workOrders = client.objectSet("tck_equipment", EquipmentRecord.class)
                .primaryKey("EQ-001")
                .traverse("equipment_work_orders", WorkOrderRecord.class);
        assertEquals(1, workOrders.getRecords().size());
        assertEquals("WO-1001", workOrders.getRecords().get(0).woId);
        assertEquals(new BigDecimal("4800.50"), workOrders.getRecords().get(0).estimatedCost);

        // BASE metric
        MetricResult baseMetric = client.metrics().evaluateBase(
                "tck_equipment",
                "total_asset_value",
                null,
                Collections.singletonList("status"));
        assertEquals(2, baseMetric.getRows().size());
        assertEquals(new BigDecimal("1250000.75"), baseMetric.getDecimalValue());

        // DERIVED metric
        MetricResult derivedMetric = client.metrics().evaluateDerived(
                "tck_equipment",
                "avg_oee_pct",
                FilterExpr.eq("status", "RUNNING"),
                Collections.<String>emptyList());
        assertEquals(74.85, derivedMetric.getDoubleValue().doubleValue(), 0.0001);
        assertEquals(1, derivedMetric.getRows().size());

        // TimeSeries
        TimeSeriesResult ts = client.timeSeries().query(
                "tck_equipment",
                "spindle_temp_ts",
                TimeSeriesQuery.builder()
                        .primaryKeys("EQ-001")
                        .startTime(Instant.parse("2026-12-30T08:00:00Z"))
                        .endTime(Instant.parse("2026-12-30T08:30:00Z"))
                        .maxPoints(100)
                        .build());
        assertEquals("tck_equipment", ts.getObjectName());
        assertEquals("spindle_temp_ts", ts.getPropertyApiName());
        assertEquals(1, ts.getSeries().size());
        assertEquals("EQ-001", ts.getSeries().get(0).getPrimaryKey());
        assertEquals(3, ts.getSeries().get(0).getPoints().size());
        assertEquals(Instant.parse("2026-12-30T08:00:00Z"), ts.getSeries().get(0).getPoints().get(0).getTimestamp());
        assertEquals(53.1, ts.getSeries().get(0).getPoints().get(2).getNumericValue().doubleValue(), 0.001);
    }

    // ---- TCK-05: Action 2PC Lifecycle, Idempotency-Key, 409 Conflict ----

    @Test
    void tck05_actionLifecycleAndConflictHandling() {
        LoambaseClient client = newClient("valid-pat-token");

        ActionRequest req = ActionRequest.builder()
                .primaryKeyValue("EQ-002")
                .param("priority", "HIGH")
                .param("reason", "Spindle overheating")
                .build();
        assertNotNull(req.getIdempotencyKey());
        assertFalse(req.getIdempotencyKey().isEmpty());

        // Validate
        ActionResult val = client.actions().validate("tck_equipment", "dispatch_maintenance", req);
        assertTrue(val.isSuccess());
        assertEquals("run_val_001", val.getRunId());
        assertEquals("PENDING", val.getStatus());
        assertEquals("tr_tck_val_001", val.getTraceId());
        assertEquals(req.getIdempotencyKey(), LAST_HEADERS.get().get("Idempotency-key"));
        assertEquals(req.getIdempotencyKey(), LAST_BODY.get().get("idempotencyKey").asText());

        // Dry-run
        ActionResult dry = client.actions().dryRun("tck_equipment", "dispatch_maintenance", req);
        assertTrue(dry.isSuccess());
        assertTrue(dry.isDryRun());
        assertEquals("DRY_RUN", dry.getStatus());
        assertNotNull(dry.getDiffPreview());

        // Stage -> Commit
        ActionResult staged = client.actions().stage("tck_equipment", "dispatch_maintenance", req);
        assertTrue(staged.isStaged());
        assertEquals("run_stage_001", staged.getRunId());
        assertEquals("stg_tck_001", staged.getStageId());

        ActionResult committed = client.actions().commit(staged.getRunId());
        assertTrue(committed.isSuccess());
        assertEquals("COMMITTED", committed.getStatus());
        assertEquals("tr_tck_cmt_001", committed.getTraceId());

        // Rollback
        ActionResult rolledBack = client.actions().rollback(staged.getRunId());
        assertTrue(rolledBack.isSuccess());
        assertEquals("ROLLED_BACK", rolledBack.getStatus());

        // Multi-instance Execute
        ActionRequest batchReq = ActionRequest.builder()
                .primaryKeyValues(Arrays.asList("EQ-001", "EQ-002"))
                .param("target_status", "IDLE")
                .build();
        ActionResult executed = client.actions().execute("tck_equipment", "batch_mark_status", batchReq);
        assertTrue(executed.isSuccess());
        assertEquals("run_exec_001", executed.getRunId());
        assertEquals("SUCCESS", executed.getStatus());
        assertEquals(2, LAST_BODY.get().get("primaryKeyValues").size());

        // 409 Conflict
        ActionRequest conflictReq = ActionRequest.builder()
                .primaryKeyValue("EQ-002")
                .param("forceConflict", Boolean.TRUE)
                .build();
        LoambaseException ex409 = assertThrows(LoambaseException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                client.actions().execute("tck_equipment", "dispatch_maintenance", conflictReq);
            }
        });
        assertTrue(ex409.isConflict());
        assertEquals(409, ex409.getStatusCode());
        assertEquals("OBJECT_STATE_CONFLICT", ex409.getErrorCode());
        assertEquals("tr_tck_409", ex409.getTraceId());
        assertEquals("RUNNING", ex409.getDetails().get("expectedStatus"));
        assertEquals("FAULT", ex409.getDetails().get("actualStatus"));
    }

    // ---- TCK-06: CLS maskedProperties Safe Parsing & Formatting ----

    @Test
    void tck06_clsMaskedPropertiesAndSafeFormatting() {
        LoambaseClient memberClient = newClient("member-token");
        PageResult<EquipmentRecord> page = memberClient.objectSet("tck_equipment", EquipmentRecord.class).fetchPage();
        assertEquals(1, page.getRecords().size());
        assertTrue(page.isMasked("owner_phone"));
        assertEquals("MASK", page.getMaskPolicy("owner_phone"));
        assertEquals("***", page.getRecords().get(0).ownerPhone);

        assertEquals("***", PageResult.formatMaskedValue("***", "owner_phone", page.getMaskedProperties()));
        assertEquals("sha256:9f86d081884c", PageResult.formatMaskedValue("sha256:9f86d081884c", "HASH"));
        assertEquals("[REDACTED]", PageResult.formatMaskedValue(null, "REDACT"));
        assertEquals("***", PageResult.formatMaskedValue(Double.valueOf(Double.NaN), "MASK"));
        assertEquals("-", PageResult.formatMaskedValue(Double.valueOf(Double.NaN), null));

        // Ensure CLS-masked numeric/date fields ("***" or "sha256:...") do not crash typed POJO deserialization
        Map<String, Object> maskedNumericPayload = new LinkedHashMap<String, Object>();
        maskedNumericPayload.put("equip_id", "EQ-MASK");
        maskedNumericPayload.put("unit_cost_cny", "***");
        maskedNumericPayload.put("oee_pct", "sha256:deadbeef");
        maskedNumericPayload.put("commissioned_date", "***");
        maskedNumericPayload.put("owner_phone", "***");
        EquipmentRecord safeRec = memberClient.getObjectMapper().convertValue(maskedNumericPayload, EquipmentRecord.class);
        assertEquals("EQ-MASK", safeRec.equipId);
        assertNull(safeRec.unitCostCny);
        assertNull(safeRec.oeePct);
        assertNull(safeRec.commissionedDate);
        assertEquals("***", safeRec.ownerPhone);
    }

    // ---- TCK-07: Hosted Function Execution ----

    @Test
    void tck07_hostedFunctionExecution() {
        LoambaseClient client = newClient("valid-pat-token");
        Map<String, Object> input = new LinkedHashMap<String, Object>();
        input.put("equipId", "EQ-001");
        input.put("windowHours", Integer.valueOf(24));

        FunctionResult fnResult = client.functions().execute("calc_equipment_risk_score", input);
        assertTrue(fnResult.isSucceeded());
        assertEquals("fn_run_001", fnResult.getRunId());
        assertEquals("SUCCEEDED", fnResult.getStatus());
        assertEquals("tr_tck_fn_001", fnResult.getTraceId());

        RiskScoreOutput typed = fnResult.getOutputAs(RiskScoreOutput.class);
        assertNotNull(typed);
        assertEquals(0.87, typed.riskScore, 0.0001);
        assertEquals("HIGH", typed.level);
    }

    // ---- Test POJOs & Mock Server ----

    public enum EquipmentStatus {
        RUNNING("RUNNING"),
        IDLE("IDLE"),
        FAULT("FAULT");

        private final String key;

        EquipmentStatus(String key) {
            this.key = key;
        }

        @JsonValue
        public String getKey() {
            return key;
        }

        @JsonCreator
        public static EquipmentStatus fromKey(String key) {
            if (key == null) {
                return null;
            }
            for (EquipmentStatus v : values()) {
                if (v.key.equals(key)) {
                    return v;
                }
            }
            throw new IllegalArgumentException("Unknown EquipmentStatus: " + key);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EquipmentRecord {
        @JsonProperty("equip_id")
        public String equipId;
        @JsonProperty("equip_name")
        public String equipName;
        @JsonProperty("notes_rich")
        public String notesRich;
        @JsonProperty("status")
        public EquipmentStatus status;
        @JsonProperty("line_no")
        public Integer lineNo;
        @JsonProperty("cycle_count")
        public Long cycleCount;
        @JsonProperty("oee_pct")
        public Double oeePct;
        @JsonProperty("unit_cost_cny")
        public BigDecimal unitCostCny;
        @JsonProperty("is_critical")
        public Boolean isCritical;
        @JsonProperty("commissioned_date")
        public LocalDate commissionedDate;
        @JsonProperty("last_heartbeat_at")
        public Instant lastHeartbeatAt;
        @JsonProperty("tags")
        public List<Object> tags;
        @JsonProperty("spec_payload")
        public Map<String, Object> specPayload;
        @JsonProperty("location_point")
        public Map<String, Object> locationPoint;
        @JsonProperty("safety_zone")
        public Map<String, Object> safetyZone;
        @JsonProperty("manual_doc")
        public String manualDoc;
        @JsonProperty("inspection_photos")
        public List<Object> inspectionPhotos;
        @JsonProperty("owner_phone")
        public String ownerPhone;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class WorkOrderRecord {
        @JsonProperty("wo_id")
        public String woId;
        @JsonProperty("equip_id")
        public String equipId;
        @JsonProperty("severity")
        public String severity;
        @JsonProperty("estimated_cost")
        public BigDecimal estimatedCost;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RiskScoreOutput {
        @JsonProperty("riskScore")
        public double riskScore;
        @JsonProperty("level")
        public String level;
    }

    private static final class MutableClock extends Clock {
        private final AtomicLong epochMillis;

        MutableClock(long initialMillis) {
            this.epochMillis = new AtomicLong(initialMillis);
        }

        void advanceSeconds(long seconds) {
            epochMillis.addAndGet(seconds * 1000L);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(epochMillis.get());
        }
    }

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
        throw new IllegalStateException("Could not locate osdk/tck/fixtures from cwd=" + Paths.get("").toAbsolutePath());
    }

    private static JsonNode readJson(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        return MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));
    }

    private static final class TckHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            Map<String, String> flatHeaders = new LinkedHashMap<String, String>();
            for (Map.Entry<String, List<String>> e : exchange.getRequestHeaders().entrySet()) {
                if (!e.getValue().isEmpty()) {
                    flatHeaders.put(e.getKey(), e.getValue().get(0));
                }
            }
            LAST_HEADERS.set(flatHeaders);

            String rawBody = readAll(exchange.getRequestBody());
            String trimmedBody = rawBody.trim();
            JsonNode bodyNode = (trimmedBody.startsWith("{") || trimmedBody.startsWith("["))
                    ? MAPPER.readTree(trimmedBody)
                    : MAPPER.createObjectNode();
            LAST_BODY.set(bodyNode);

            // OAuth2 token endpoint does not require Bearer header
            if ("POST".equals(method) && "/oauth/token".equals(path)) {
                int seq = OAUTH_CALL_COUNT.incrementAndGet();
                Map<String, Object> tokenResp = new LinkedHashMap<String, Object>();
                tokenResp.put("access_token", "sp-access-token-" + seq);
                tokenResp.put("token_type", "Bearer");
                tokenResp.put("expires_in", Integer.valueOf(3600));
                sendJson(exchange, 200, tokenResp);
                return;
            }

            String auth = flatHeaders.get("Authorization");
            if (auth == null || !auth.startsWith("Bearer ") || "Bearer ".equals(auth) || "Bearer invalid".equals(auth)) {
                sendJsonNode(
                        exchange,
                        errorFixture.get("unauthorized").get("status").asInt(),
                        errorFixture.get("unauthorized").get("body"));
                return;
            }
            String token = auth.substring("Bearer ".length()).trim();
            if ("tenant-b-token".equals(token)) {
                sendJsonNode(
                        exchange,
                        errorFixture.get("forbiddenCrossTenant").get("status").asInt(),
                        errorFixture.get("forbiddenCrossTenant").get("body"));
                return;
            }

            if ("GET".equals(method)
                    && ("/api/v1/ontology/sdk/schema".equals(path) || "/api/v1/ontology/schema".equals(path))) {
                sendEnvelope(exchange, schemaFixture);
                return;
            }
            if ("GET".equals(method) && "/api/v1/ontology/value-types".equals(path)) {
                List<Map<String, Object>> vts = new ArrayList<Map<String, Object>>();
                vts.add(vt("sys.currency_cny", "CNY"));
                vts.add(vt("sys.percent_0_100", "%"));
                vts.add(vt("sys.temperature_c", "°C"));
                vts.add(vt("sys.phone_cn", ""));
                sendEnvelope(exchange, MAPPER.valueToTree(vts));
                return;
            }
            if ("POST".equals(method) && "/api/v1/ontology/query".equals(path)) {
                if ("member-token".equals(token)) {
                    sendJsonNode(exchange, 200, errorFixture.get("maskedMemberQueryResponse"));
                    return;
                }
                if ((bodyNode.has("aggregates") && bodyNode.get("aggregates").size() > 0)
                        || (bodyNode.has("aggregations") && bodyNode.get("aggregations").size() > 0)) {
                    sendEnvelope(exchange, queryFixture.get("aggregateResponse"));
                    return;
                }
                List<JsonNode> records = new ArrayList<JsonNode>();
                for (JsonNode r : queryFixture.get("records")) {
                    records.add(r);
                }
                if (bodyNode.has("primaryKeyValue") && !bodyNode.get("primaryKeyValue").isNull()) {
                    String pk = bodyNode.get("primaryKeyValue").asText();
                    List<JsonNode> filtered = new ArrayList<JsonNode>();
                    for (JsonNode r : records) {
                        if (pk.equals(r.get("equip_id").asText())) {
                            filtered.add(r);
                        }
                    }
                    records = filtered;
                }
                if (bodyNode.has("filters") && bodyNode.get("filters").isObject()) {
                    List<JsonNode> filtered = new ArrayList<JsonNode>();
                    for (JsonNode r : records) {
                        if (evalFilter(r, bodyNode.get("filters"))) {
                            filtered.add(r);
                        }
                    }
                    records = filtered;
                }
                int total = records.size();
                int size = bodyNode.has("page") && bodyNode.get("page").has("size")
                        ? bodyNode.get("page").get("size").asInt()
                        : 20;
                int current = bodyNode.has("page") && bodyNode.get("page").has("current")
                        ? bodyNode.get("page").get("current").asInt()
                        : 1;
                int from = Math.min((current - 1) * size, records.size());
                int to = Math.min(from + size, records.size());
                List<JsonNode> paged = size == 0 ? Collections.<JsonNode>emptyList() : records.subList(from, to);

                Map<String, Object> data = new LinkedHashMap<String, Object>();
                data.put("records", paged);
                Map<String, Object> page = new LinkedHashMap<String, Object>();
                page.put("total", Integer.valueOf(total));
                page.put("current", Integer.valueOf(current));
                page.put("size", Integer.valueOf(size));
                data.put("page", page);
                data.put("maskedProperties", Collections.emptyMap());
                sendEnvelope(exchange, MAPPER.valueToTree(data));
                return;
            }
            if ("POST".equals(method) && "/api/v1/view-runtime/dashboard/query".equals(path)) {
                sendEnvelope(exchange, queryFixture.get("derivedMetricResponse"));
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/ontology/objects/[^/]+/timeseries/[^/]+:query")) {
                sendEnvelope(exchange, queryFixture.get("timeSeriesResponse"));
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/actions/objects/[^/]+/actions/[^/]+/(validate|dry-run|stage|run)")) {
                if (bodyNode.has("input") && bodyNode.get("input").has("forceConflict")
                        && bodyNode.get("input").get("forceConflict").asBoolean(false)) {
                    sendJsonNode(
                            exchange,
                            errorFixture.get("conflict").get("status").asInt(),
                            errorFixture.get("conflict").get("body"));
                    return;
                }
                if (path.endsWith("/validate")) {
                    sendJsonNode(exchange, 200, actionFixture.get("validateResponse"));
                } else if (path.endsWith("/dry-run")) {
                    sendJsonNode(exchange, 200, actionFixture.get("dryRunResponse"));
                } else if (path.endsWith("/stage")) {
                    sendJsonNode(exchange, 200, actionFixture.get("stageResponse"));
                } else {
                    sendJsonNode(exchange, 200, actionFixture.get("executeResponse"));
                }
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/actions/runs/[^/]+/commit")) {
                sendJsonNode(exchange, 200, actionFixture.get("commitResponse"));
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/actions/runs/[^/]+/rollback")) {
                Map<String, Object> rb = new LinkedHashMap<String, Object>();
                rb.put("action_run_id", "run_stage_001");
                rb.put("status", "ROLLED_BACK");
                rb.put("trace_id", "tr_tck_rb_001");
                sendEnvelope(exchange, MAPPER.valueToTree(rb));
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/functions/[^/]+/execute")) {
                sendJsonNode(exchange, 200, actionFixture.get("functionResponse"));
                return;
            }

            Map<String, Object> notFound = new LinkedHashMap<String, Object>();
            notFound.put("code", "NOT_FOUND");
            notFound.put("message", "Unhandled route: " + method + " " + path);
            notFound.put("traceId", "tr_tck_404");
            sendJson(exchange, 404, notFound);
        }

        private static Map<String, Object> vt(String name, String unit) {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("name", name);
            m.put("unit", unit);
            return m;
        }

        private static boolean evalFilter(JsonNode rec, JsonNode cond) {
            if (cond.has("conditions") && cond.get("conditions").isArray()) {
                String logic = cond.has("logicOperator") ? cond.get("logicOperator").asText("AND") : "AND";
                if ("OR".equalsIgnoreCase(logic)) {
                    for (JsonNode c : cond.get("conditions")) {
                        if (evalFilter(rec, c)) {
                            return true;
                        }
                    }
                    return false;
                }
                if ("NOT".equalsIgnoreCase(logic)) {
                    boolean all = true;
                    for (JsonNode c : cond.get("conditions")) {
                        if (!evalFilter(rec, c)) {
                            all = false;
                            break;
                        }
                    }
                    return !all;
                }
                for (JsonNode c : cond.get("conditions")) {
                    if (!evalFilter(rec, c)) {
                        return false;
                    }
                }
                return true;
            }
            String field = cond.get("propertyApiName").asText();
            String op = cond.get("operator").asText("EQUALS");
            JsonNode actual = rec.get(field);
            JsonNode expected = cond.get("value");
            if ("EQUALS".equals(op)) {
                return actual != null && expected != null && actual.asText().equals(expected.asText());
            }
            if ("GREATER_OR_EQUALS".equals(op)) {
                return actual != null && expected != null && actual.asDouble() >= expected.asDouble();
            }
            return true;
        }

        private static void sendEnvelope(HttpExchange ex, JsonNode data) throws IOException {
            Map<String, Object> env = new LinkedHashMap<String, Object>();
            env.put("code", Integer.valueOf(200));
            env.put("data", data);
            sendJson(ex, 200, env);
        }

        private static void sendJsonNode(HttpExchange ex, int status, JsonNode node) throws IOException {
            sendBytes(ex, status, MAPPER.writeValueAsBytes(node));
        }

        private static void sendJson(HttpExchange ex, int status, Object obj) throws IOException {
            sendBytes(ex, status, MAPPER.writeValueAsBytes(obj));
        }

        private static void sendBytes(HttpExchange ex, int status, byte[] payload) throws IOException {
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(status, payload.length);
            OutputStream os = ex.getResponseBody();
            try {
                os.write(payload);
            } finally {
                os.close();
            }
        }

        private static String readAll(InputStream is) throws IOException {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
