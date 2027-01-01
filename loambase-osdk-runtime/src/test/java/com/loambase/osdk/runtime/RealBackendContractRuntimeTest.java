package com.loambase.osdk.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.decision.DecisionVerdict;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.function.FunctionResult;
import com.loambase.osdk.runtime.http.HttpResponse;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.query.PageResult;
import com.loambase.osdk.runtime.types.ValueTypeMeta;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * JDK 8 unit tests validating exact wire-contract alignment with the real LoamBase Foundry Spring Boot backend:
 * ValueTypeSpecDTO, raw JsonNode sync function output, ApiErrorResponse with array details,
 * ServicePrincipalTokenProvider form-encoded + X-Tenant-Id, GET /api/v1/ontology/sdk/schema + 404 fallback,
 * DecisionVerdictDTO, and WorkflowClient.
 */
class RealBackendContractRuntimeTest {

    private static final ObjectMapper MAPPER = LoambaseClient.createDefaultObjectMapper();

    @JsonIgnoreProperties(ignoreUnknown = true)
    static final class RiskOutput {
        @JsonProperty("riskScore")
        public double riskScore;
        @JsonProperty("level")
        public String level;
    }

    @Test
    void valueTypeMetaParsesRealValueTypeSpecDtoAndLegacyFormat() {
        String realBackendResponse = "{\"code\":200,\"data\":["
                + "{"
                + "  \"apiName\":\"sys.currency_cny\","
                + "  \"name\":null,"
                + "  \"displayName\":\"人民币\","
                + "  \"description\":\"Chinese Yuan\","
                + "  \"baseType\":\"DECIMAL\","
                + "  \"unit\":{\"symbol\":\"¥\",\"dimension\":\"CURRENCY\",\"code\":\"CNY\",\"canonicalFactor\":1.0,\"toSiFactor\":1.0},"
                + "  \"validation\":{\"min\":0.0,\"max\":99999999.99},"
                + "  \"semantics\":{\"polarity\":\"HIGHER_IS_BETTER\",\"semanticType\":\"CURRENCY\"}"
                + "},"
                + "{"
                + "  \"name\":\"legacy.temp\","
                + "  \"unit\":\"°C\","
                + "  \"dimension\":\"TEMPERATURE\","
                + "  \"polarity\":\"TARGET_BAND\","
                + "  \"minVal\":-40.0,"
                + "  \"maxVal\":150.0,"
                + "  \"description\":\"Legacy flat descriptor\""
                + "}"
                + "]}";

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(staticJsonTransport(200, realBackendResponse))
                .build();

        List<ValueTypeMeta> vts = client.listValueTypes();
        assertEquals(2, vts.size());

        ValueTypeMeta real = vts.get(0);
        assertEquals("sys.currency_cny", real.getName());
        assertEquals("sys.currency_cny", real.getApiName());
        assertEquals("人民币", real.getDisplayName());
        assertEquals("DECIMAL", real.getBaseType());
        assertEquals("¥", real.getUnit());
        assertEquals("CURRENCY", real.getDimension());
        assertEquals("HIGHER_IS_BETTER", real.getPolarity());
        assertEquals(Double.valueOf(0.0), real.getMinVal());
        assertEquals(Double.valueOf(99999999.99), real.getMaxVal());
        assertEquals("Chinese Yuan", real.getDescription());

        ValueTypeMeta legacy = vts.get(1);
        assertEquals("legacy.temp", legacy.getName());
        assertEquals("°C", legacy.getUnit());
        assertEquals("TEMPERATURE", legacy.getDimension());
        assertEquals("TARGET_BAND", legacy.getPolarity());
        assertEquals(Double.valueOf(-40.0), legacy.getMinVal());
        assertEquals(Double.valueOf(150.0), legacy.getMaxVal());
    }

    @Test
    void functionClientUnwrapsRawJsonNodeOutputAndPollsAsyncRuns() {
        final AtomicInteger pollCount = new AtomicInteger(0);
        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                if (url.endsWith("/api/v1/functions/calc_risk/execute")) {
                    // Real backend returns raw JsonNode directly inside data (no runId/status/output wrapper)
                    return ok("{\"code\":200,\"data\":{\"riskScore\":0.87,\"level\":\"HIGH\"}}");
                }
                if (url.endsWith("/api/v1/ontology/objects/tck_equipment/instances/EQ-001/functions/calc_risk:execute")) {
                    return ok("{\"code\":200,\"data\":{\"riskScore\":0.91,\"level\":\"CRITICAL\"}}");
                }
                if (url.endsWith("/api/v1/functions/calc_risk:execute-async")) {
                    // Real backend returns FunctionRunVO with "id" (not "runId")
                    return ok("{\"code\":200,\"data\":{\"id\":\"fn_run_real_42\",\"status\":\"RUNNING\",\"resultJson\":null}}");
                }
                if (url.endsWith("/api/v1/ontology/functions/runs/fn_run_real_42")) {
                    int n = pollCount.incrementAndGet();
                    if (n < 2) {
                        return ok("{\"code\":200,\"data\":{\"id\":\"fn_run_real_42\",\"status\":\"RUNNING\",\"resultJson\":null}}");
                    }
                    return ok("{\"code\":200,\"data\":{\"id\":\"fn_run_real_42\",\"status\":\"SUCCEEDED\",\"resultJson\":{\"riskScore\":0.77,\"level\":\"MEDIUM\"}}}");
                }
                return new HttpResponse(404, Collections.<String, List<String>>emptyMap(), "{}");
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(stub)
                .build();

        FunctionResult syncRes = client.functions().execute("calc_risk", Collections.<String, Object>singletonMap("equipId", "EQ-001"));
        assertTrue(syncRes.isSucceeded());
        assertEquals("SUCCEEDED", syncRes.getStatus());
        RiskOutput out = syncRes.getOutputAs(RiskOutput.class);
        assertNotNull(out);
        assertEquals(0.87, out.riskScore, 0.0001);
        assertEquals("HIGH", out.level);

        RiskOutput objOut = client.functions().executeOnObject("tck_equipment", "EQ-001", "calc_risk", null, RiskOutput.class);
        assertEquals(0.91, objOut.riskScore, 0.0001);
        assertEquals("CRITICAL", objOut.level);

        FunctionResult asyncStart = client.functions().executeAsync("calc_risk", Collections.<String, Object>emptyMap());
        assertEquals("fn_run_real_42", asyncStart.getRunId());
        assertEquals("RUNNING", asyncStart.getStatus());
        assertFalse(asyncStart.isSucceeded());
        assertNull(asyncStart.getOutput());

        FunctionResult completed = client.functions().waitForRun("fn_run_real_42", 5000L, 5L);
        assertTrue(completed.isSucceeded());
        assertEquals("fn_run_real_42", completed.getRunId());
        assertEquals(2, pollCount.get());
        RiskOutput asyncOut = completed.getOutputAs(RiskOutput.class);
        assertEquals(0.77, asyncOut.riskScore, 0.0001);
        assertEquals("MEDIUM", asyncOut.level);
    }

    @Test
    void structuredApiErrorResponseParsesNestedCodeMessageAndArrayDetails() {
        String apiErrorJson = "{"
                + "\"code\":403,"
                + "\"message\":\"Top-level generic message\","
                + "\"error\":{"
                + "  \"code\":\"POLICY_DENIED\","
                + "  \"message\":\"Access denied by workspace RBAC policy\","
                + "  \"details\":[{\"field\":\"status\",\"code\":\"forbidden\",\"message\":\"Cannot mutate status\"}]"
                + "},"
                + "\"traceId\":\"tr_real_policy_403\""
                + "}";

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(staticJsonTransport(403, apiErrorJson))
                .retryConfig(RetryConfig.disabled())
                .build();

        LoambaseException ex = assertThrows(LoambaseException.class, new Executable() {
            @Override
            public void execute() {
                client.getJson("/api/v1/ontology/value-types");
            }
        });
        assertTrue(ex.isForbidden());
        assertEquals(403, ex.getStatusCode());
        assertEquals("POLICY_DENIED", ex.getErrorCode());
        assertEquals("tr_real_policy_403", ex.getTraceId());
        assertTrue(ex.getMessage().contains("Access denied by workspace RBAC policy"));
        assertEquals(1, ex.getDetailItems().size());
        assertTrue(ex.getDetails().containsKey("items"));
    }

    @Test
    void servicePrincipalDefaultsToFormEncodedAndSendsTenantHeader() {
        final AtomicReference<Map<String, String>> capturedHeaders = new AtomicReference<Map<String, String>>();
        final AtomicReference<String> capturedBody = new AtomicReference<String>();
        final AtomicReference<String> capturedUrl = new AtomicReference<String>();

        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                capturedUrl.set(url);
                capturedHeaders.set(headers);
                capturedBody.set(body);
                return ok("{\"access_token\":\"jwt_real_1\",\"token_type\":\"Bearer\",\"expires_in\":3600}");
            }
        };

        ServicePrincipalTokenProvider provider = ServicePrincipalTokenProvider.builder()
                .tokenEndpoint("http://127.0.0.1:8080/api/v1/iam/oauth/token")
                .clientId("sp_real")
                .clientSecret("sec_real")
                .scope("ontology.read")
                .tenantId("tenant-alpha")
                .transport(stub)
                .build();

        assertTrue(provider.isFormEncoded());
        assertEquals("jwt_real_1", provider.getToken());
        assertEquals("http://127.0.0.1:8080/api/v1/iam/oauth/token", capturedUrl.get());
        assertEquals("application/x-www-form-urlencoded", capturedHeaders.get().get("Content-Type"));
        assertEquals("tenant-alpha", capturedHeaders.get().get("X-Tenant-Id"));
        assertTrue(capturedBody.get().contains("grant_type=client_credentials"));
        assertTrue(capturedBody.get().contains("client_id=sp_real"));
        assertTrue(capturedBody.get().contains("client_secret=sec_real"));
        assertTrue(capturedBody.get().contains("scope=ontology.read"));
    }

    @Test
    void verifySchemaCallsSdkSchemaPrimaryAndFallsBackOn404() throws Exception {
        final String objectTypesJson = "["
                + "{"
                + "  \"name\":\"tck_equipment\","
                + "  \"primaryKeyProperty\":\"equip_id\","
                + "  \"properties\":[{\"propertyApiName\":\"equip_id\",\"dataType\":\"STRING\"}],"
                + "  \"actions\":[{\"apiName\":\"dispatch_maintenance\",\"bindingType\":\"SINGLE_INSTANCE\"}]"
                + "}"
                + "]";
        final String functionsJson = "["
                + "{\"apiName\":\"calc_risk\",\"scopeType\":\"OBJECT\",\"targetObjectName\":\"tck_equipment\",\"status\":\"PUBLISHED\"},"
                + "{\"apiName\":\"old_disabled\",\"scopeType\":\"GLOBAL\",\"status\":\"DISABLED\"}"
                + "]";

        final String sdkSchemaJson = "{\"workspaceId\":\"ws_real\",\"objectTypes\":" + objectTypesJson
                + ",\"functions\":[{\"apiName\":\"calc_risk\",\"scopeType\":\"OBJECT\",\"targetObjectName\":\"tck_equipment\"}]}";
        final String expectedFp = LoambaseClient.computeSchemaFingerprint(MAPPER.readTree(sdkSchemaJson));

        // 1. Primary path: GET /api/v1/ontology/sdk/schema
        final List<String> primaryCalls = new ArrayList<String>();
        LoambaseClient primaryClient = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(new HttpTransport() {
                    @Override
                    public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                        primaryCalls.add(url.replace("http://127.0.0.1:8080", ""));
                        return ok("{\"code\":200,\"data\":" + sdkSchemaJson + "}");
                    }
                })
                .build();

        SchemaVerificationResult primaryRes = primaryClient.verifySchema(expectedFp);
        assertTrue(primaryRes.isMatched());
        assertEquals(Collections.singletonList("/api/v1/ontology/sdk/schema"), primaryCalls);

        // 2. Fallback path: 404 on /sdk/schema -> /object-types/schemas?includeComputed=true&includeActions=true + /functions
        final List<String> fallbackCalls = new ArrayList<String>();
        LoambaseClient fallbackClient = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(new HttpTransport() {
                    @Override
                    public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                        String rel = url.replace("http://127.0.0.1:8080", "");
                        fallbackCalls.add(rel);
                        if (rel.equals("/api/v1/ontology/sdk/schema")) {
                            return new HttpResponse(404, Collections.<String, List<String>>emptyMap(),
                                    "{\"code\":404,\"error\":{\"code\":\"NOT_FOUND\",\"message\":\"not found\"}}");
                        }
                        if (rel.startsWith("/api/v1/ontology/object-types/schemas")) {
                            return ok("{\"code\":200,\"data\":" + objectTypesJson + "}");
                        }
                        if (rel.startsWith("/api/v1/ontology/functions")) {
                            return ok("{\"code\":200,\"data\":{\"records\":" + functionsJson + "}}");
                        }
                        return new HttpResponse(404, Collections.<String, List<String>>emptyMap(), "{}");
                    }
                })
                .build();

        SchemaVerificationResult fallbackRes = fallbackClient.verifySchema(expectedFp);
        assertTrue(fallbackRes.isMatched());
        assertEquals(expectedFp, fallbackRes.getActualFingerprint());
        assertEquals(3, fallbackCalls.size());
        assertEquals("/api/v1/ontology/sdk/schema", fallbackCalls.get(0));
        assertEquals("/api/v1/ontology/object-types/schemas?includeComputed=true&includeActions=true", fallbackCalls.get(1));
        assertTrue(fallbackCalls.get(2).startsWith("/api/v1/ontology/functions"));
    }

    @Test
    void decisionClientSupportsRealDtoAndBackwardCompatibleVerdict() {
        final AtomicReference<JsonNode> lastReqBody = new AtomicReference<JsonNode>();
        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                lastReqBody.set(MAPPER.readTree(body));
                if (url.contains("overheat_guard:evaluate")) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"modelApiName\":\"overheat_guard\","
                            + "\"modelVersion\":2,"
                            + "\"mode\":\"FIRST_MATCH\","
                            + "\"status\":\"GATE_SHORT_CIRCUIT\","
                            + "\"gateTriggered\":{\"id\":\"gate_1\",\"label\":\"Overheat\",\"whenExpression\":\"spindleTempC >= 80\",\"output\":{\"action\":\"STOP\"}},"
                            + "\"hits\":[]"
                            + "}}");
                }
                return ok("{\"code\":200,\"data\":{"
                        + "\"modelApiName\":\"health_scorecard\","
                        + "\"mode\":\"SCORECARD\","
                        + "\"status\":\"DECIDED\","
                        + "\"primary\":{\"ruleId\":\"r1\",\"label\":\"Healthy\"},"
                        + "\"hits\":[{\"ruleId\":\"r1\",\"score\":92.5}],"
                        + "\"totalScore\":92.5,"
                        + "\"grade\":\"A\""
                        + "}}");
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(stub)
                .build();

        Map<String, Object> req = new LinkedHashMap<String, Object>();
        req.put("input", Collections.<String, Object>singletonMap("spindleTempC", Double.valueOf(85.0)));

        // Typed DecisionVerdict + input -> evidenceOverrides auto-copy
        DecisionVerdict gateVerdict = client.decision().evaluateVerdict("overheat_guard", req);
        assertEquals(85.0, lastReqBody.get().get("evidenceOverrides").get("spindleTempC").asDouble(), 0.001);
        assertEquals("GATE_SHORT_CIRCUIT", gateVerdict.getStatus());
        assertTrue(gateVerdict.isGateTriggered());
        assertNotNull(gateVerdict.getGateTriggered());
        assertEquals("BLOCK", gateVerdict.getVerdict());

        // Map evaluate() also enriches backward-compatible verdict="BLOCK"
        Map<String, Object> gateMap = client.decision().evaluate("overheat_guard", req);
        assertEquals("BLOCK", gateMap.get("verdict"));
        assertEquals("GATE_SHORT_CIRCUIT", gateMap.get("status"));

        // Decided scorecard verdict -> PASS + totalScore + grade
        DecisionVerdict scoreVerdict = client.decision().evaluateVerdict(
                "health_scorecard",
                Collections.<String, Object>singletonMap("objectId", "EQ-001"));
        assertFalse(scoreVerdict.isGateTriggered());
        assertEquals("DECIDED", scoreVerdict.getStatus());
        assertEquals("PASS", scoreVerdict.getVerdict());
        assertEquals(Double.valueOf(92.5), scoreVerdict.getTotalScore());
        assertEquals("A", scoreVerdict.getGrade());
        assertEquals(1, scoreVerdict.getHits().size());
    }

    @Test
    void workflowClientHandlesRealDtoResponses() {
        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                if ("POST".equals(method) && url.endsWith("/api/v1/workflows/instances")) {
                    return ok("{\"code\":200,\"data\":\"wf_inst_real_99\"}");
                }
                if ("GET".equals(method) && url.contains("/api/v1/workflows/tasks")) {
                    return ok("{\"code\":200,\"data\":{\"records\":[{\"id\":\"task_real_1\",\"title\":\"Approve\",\"status\":\"TODO\"}],\"total\":1,\"current\":1,\"size\":10}}");
                }
                if ("POST".equals(method) && url.endsWith("/api/v1/workflows/tasks/task_real_1/complete")) {
                    return ok("{\"code\":200,\"data\":true}");
                }
                return new HttpResponse(404, Collections.<String, List<String>>emptyMap(), "{}");
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(stub)
                .build();

        Map<String, Object> started = client.workflow().start(
                "equipment_overhaul_approval",
                Collections.<String, Object>singletonMap("equipId", "EQ-001"));
        assertEquals("wf_inst_real_99", started.get("instanceId"));

        PageResult<Map<String, Object>> tasks = client.workflow().listTasks(
                Collections.<String, Object>singletonMap("status", "TODO"));
        assertEquals(1, tasks.getRecords().size());
        assertEquals("task_real_1", tasks.getRecords().get(0).get("id"));
        assertEquals("task_real_1", tasks.getRecords().get(0).get("taskId"));

        Map<String, Object> completed = client.workflow().completeTask(
                "task_real_1",
                Collections.<String, Object>singletonMap("approved", Boolean.TRUE));
        assertEquals(Boolean.TRUE, completed.get("completed"));
        assertEquals("task_real_1", completed.get("taskId"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void planAAndPlanBPaginationMetadataAndLazyIteration() throws Exception {
        final AtomicReference<String> mode = new AtomicReference<String>("exact");
        final List<Integer> requestedPages = new ArrayList<Integer>();

        HttpTransport stub = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body)
                    throws IOException {
                String currentMode = mode.get();
                if ("exact".equals(currentMode)) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"records\":[{\"equip_id\":\"EQ-1\"},{\"equip_id\":\"EQ-2\"}],"
                            + "\"page\":{\"total\":5,\"current\":1,\"size\":2,\"nextCursor\":null,\"hasMore\":true,\"hasExactTotal\":true}"
                            + "}}");
                }
                if ("pk_hit".equals(currentMode)) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"records\":[{\"equip_id\":\"EQ-1\"}],"
                            + "\"page\":{\"total\":1,\"current\":1,\"size\":1,\"nextCursor\":null,\"hasMore\":false,\"hasExactTotal\":true}"
                            + "}}");
                }
                if ("pk_miss".equals(currentMode)) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"records\":[],"
                            + "\"page\":{\"total\":0,\"current\":1,\"size\":1,\"nextCursor\":null,\"hasMore\":false,\"hasExactTotal\":true}"
                            + "}}");
                }
                if ("cursor_unknown".equals(currentMode)) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"records\":[{\"equip_id\":\"EQ-1\"},{\"equip_id\":\"EQ-2\"}],"
                            + "\"page\":{\"total\":null,\"current\":1,\"size\":2,\"nextCursor\":\"cur_2\",\"hasMore\":true,\"hasExactTotal\":false}"
                            + "}}");
                }
                if ("legacy_neg1".equals(currentMode)) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"records\":[{\"equip_id\":\"EQ-1\"}],"
                            + "\"page\":{\"total\":-1,\"current\":1,\"size\":1}"
                            + "}}");
                }
                JsonNode req = MAPPER.readTree(body);
                int cur = req.has("page") && req.get("page").has("current") ? req.get("page").get("current").asInt() : 1;
                requestedPages.add(Integer.valueOf(cur));
                if (cur == 1) {
                    return ok("{\"code\":200,\"data\":{"
                            + "\"records\":[{\"equip_id\":\"EQ-1\"},{\"equip_id\":\"EQ-2\"}],"
                            + "\"page\":{\"total\":null,\"current\":1,\"size\":2,\"nextCursor\":\"cur_2\",\"hasMore\":true,\"hasExactTotal\":false}"
                            + "}}");
                }
                return ok("{\"code\":200,\"data\":{"
                        + "\"records\":[{\"equip_id\":\"EQ-3\"},{\"equip_id\":\"EQ-4\"}],"
                        + "\"page\":{\"total\":null,\"current\":2,\"size\":2,\"nextCursor\":null,\"hasMore\":false,\"hasExactTotal\":false}"
                        + "}}");
            }
        };

        LoambaseClient client = LoambaseClient.builder()
                .baseUrl("http://127.0.0.1:8080")
                .transport(stub)
                .build();

        Class<Map<String, Object>> mapType = (Class<Map<String, Object>>) (Class<?>) Map.class;

        // 1. Exact total
        mode.set("exact");
        PageResult<Map<String, Object>> exactPage = client.objectSet("tck_equipment", mapType).fetchPage(1, 2);
        assertEquals(5L, exactPage.getTotal());
        assertEquals(Long.valueOf(5L), exactPage.getExactTotal());
        assertTrue(exactPage.hasExactTotal());
        assertTrue(exactPage.isTotalKnown());
        assertEquals(Boolean.TRUE, exactPage.getHasMore());
        assertTrue(exactPage.hasNextPage());
        assertNull(exactPage.getNextCursor());

        // 2. Single PK hit (1) & miss (0)
        mode.set("pk_hit");
        PageResult<Map<String, Object>> pkHit = client.objectSet("tck_equipment", mapType).primaryKey("EQ-1").fetchPage(1, 1);
        assertEquals(1L, pkHit.getTotal());
        assertEquals(Long.valueOf(1L), pkHit.getExactTotal());
        assertTrue(pkHit.hasExactTotal());
        assertEquals(Boolean.FALSE, pkHit.getHasMore());
        assertFalse(pkHit.hasNextPage());

        mode.set("pk_miss");
        PageResult<Map<String, Object>> pkMiss = client.objectSet("tck_equipment", mapType).primaryKey("EQ-404").fetchPage(1, 1);
        assertEquals(0L, pkMiss.getTotal());
        assertEquals(Long.valueOf(0L), pkMiss.getExactTotal());
        assertTrue(pkMiss.hasExactTotal());
        assertEquals(Boolean.FALSE, pkMiss.getHasMore());
        assertFalse(pkMiss.hasNextPage());

        // 3. Unknown total with cursor metadata (getTotal() falls back to records.size(), never -1)
        mode.set("cursor_unknown");
        PageResult<Map<String, Object>> cursorPage = client.objectSet("tck_equipment", mapType).fetchPage(1, 2);
        assertEquals(2L, cursorPage.getTotal());
        assertNull(cursorPage.getExactTotal());
        assertFalse(cursorPage.hasExactTotal());
        assertFalse(cursorPage.isTotalKnown());
        assertEquals(Boolean.TRUE, cursorPage.getHasMore());
        assertTrue(cursorPage.hasNextPage());
        assertEquals("cur_2", cursorPage.getNextCursor());

        // 4. Legacy -1 sentinel never leaks from getTotal()
        mode.set("legacy_neg1");
        PageResult<Map<String, Object>> negPage = client.objectSet("tck_equipment", mapType).fetchPage(1, 1);
        assertEquals(1L, negPage.getTotal());
        assertNull(negPage.getExactTotal());
        assertFalse(negPage.hasExactTotal());

        // 5. iterate() does not stop early when hasExactTotal=false and stops cleanly on hasMore=false
        mode.set("iterate_unknown");
        List<String> ids = new ArrayList<String>();
        for (Map<String, Object> rec : client.objectSet("tck_equipment", mapType).iterate(2)) {
            ids.add(String.valueOf(rec.get("equip_id")));
        }
        assertEquals(4, ids.size());
        assertEquals("EQ-1", ids.get(0));
        assertEquals("EQ-4", ids.get(3));
        assertEquals(2, requestedPages.size());
        assertEquals(Integer.valueOf(1), requestedPages.get(0));
        assertEquals(Integer.valueOf(2), requestedPages.get(1));
    }

    private static HttpTransport staticJsonTransport(final int status, final String body) {
        return new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String reqBody) {
                return new HttpResponse(status, Collections.<String, List<String>>emptyMap(), body);
            }
        };
    }

    private static HttpResponse ok(String body) {
        return new HttpResponse(200, Collections.<String, List<String>>emptyMap(), body);
    }
}
