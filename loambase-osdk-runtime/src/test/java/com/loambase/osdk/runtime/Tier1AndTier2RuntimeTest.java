package com.loambase.osdk.runtime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.loambase.osdk.runtime.action.ActionResult;
import com.loambase.osdk.runtime.action.ActionStagePlanItem;
import com.loambase.osdk.runtime.action.ActionStagePlanRequest;
import com.loambase.osdk.runtime.action.ActionStagePlanResult;
import com.loambase.osdk.runtime.http.HttpResponse;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.media.MediaClient;
import com.loambase.osdk.runtime.mutation.BatchWriteItem;
import com.loambase.osdk.runtime.mutation.BatchWriteMode;
import com.loambase.osdk.runtime.mutation.BatchWriteRequest;
import com.loambase.osdk.runtime.mutation.BatchWriteResult;
import com.loambase.osdk.runtime.mutation.DeleteOptions;
import com.loambase.osdk.runtime.mutation.MutationPatch;
import com.loambase.osdk.runtime.mutation.MutationResult;
import com.loambase.osdk.runtime.query.PageResult;
import com.loambase.osdk.runtime.types.UnitConversionResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Comprehensive HTTP-integration JUnit tests covering Tier 1 + Tier 2 runtime parity:
 * direct CRUD, smart snapshot unwrapping, BatchWrite (atomic &amp; partial-success),
 * Link/Unlink, ActionClient (getRunStatus, listRuns, ActionPlan stage/commit/rollback),
 * convertUnit/batchQuery/facets/explain, and Decision/Workflow/Media/Permissions clients.
 */
class Tier1AndTier2RuntimeTest {

    private static final ObjectMapper MAPPER = LoambaseClient.createDefaultObjectMapper();

    private static HttpServer server;
    private static String baseUrl;

    private static final AtomicReference<String> LAST_METHOD = new AtomicReference<String>();
    private static final AtomicReference<String> LAST_PATH = new AtomicReference<String>();
    private static final AtomicReference<String> LAST_QUERY = new AtomicReference<String>();
    private static final AtomicReference<Map<String, String>> LAST_HEADERS = new AtomicReference<Map<String, String>>();
    private static final AtomicReference<JsonNode> LAST_BODY = new AtomicReference<JsonNode>();
    private static final AtomicReference<byte[]> LAST_UPLOAD_BYTES = new AtomicReference<byte[]>();
    private static final AtomicReference<Map<String, String>> LAST_UPLOAD_HEADERS = new AtomicReference<Map<String, String>>();
    private static final AtomicInteger UPLOAD_PUT_COUNT = new AtomicInteger(0);
    private static final AtomicInteger COMMIT_COUNT = new AtomicInteger(0);
    private static final AtomicInteger PERMISSIONS_FETCH_COUNT = new AtomicInteger(0);
    private static final AtomicBoolean PERMISSIONS_ADMIN_MODE = new AtomicBoolean(false);
    private static final AtomicBoolean WORKFLOW_RETURN_OBJECT = new AtomicBoolean(false);

    @BeforeAll
    static void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new TierMockHandler());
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
    void resetState() {
        LAST_METHOD.set(null);
        LAST_PATH.set(null);
        LAST_QUERY.set(null);
        LAST_HEADERS.set(Collections.<String, String>emptyMap());
        LAST_BODY.set(null);
        LAST_UPLOAD_BYTES.set(null);
        LAST_UPLOAD_HEADERS.set(Collections.<String, String>emptyMap());
        UPLOAD_PUT_COUNT.set(0);
        COMMIT_COUNT.set(0);
        PERMISSIONS_FETCH_COUNT.set(0);
        PERMISSIONS_ADMIN_MODE.set(false);
        WORKFLOW_RETURN_OBJECT.set(false);
    }

    private LoambaseClient newClient() {
        return LoambaseClient.builder()
                .baseUrl(baseUrl)
                .token("valid-pat-token")
                .workspaceId("ws_tck_standard")
                .tenantId("tenant-1")
                .build();
    }

    // ---- 1. Direct CRUD & Smart Snapshot Unwrapping ----

    @Test
    void directCrudCreateUpdateUpsertDeleteAndSnapshotUnwrapping() {
        LoambaseClient client = newClient();

        // Create with typed @JsonInclude(NON_NULL) input + Idempotency-Key + flat snapshot + ruleDecision
        EquipmentCreatePayload createInput = new EquipmentCreatePayload("EQ-100", "CNC Mill 100", "RUNNING", null);
        MutationResult<EquipmentModel> created = client.objectSet("tck_equipment", EquipmentModel.class)
                .create(createInput, "idem-create-100");
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment", LAST_PATH.get());
        assertEquals("idem-create-100", LAST_HEADERS.get().get("Idempotency-key"));
        assertEquals("tck_equipment", LAST_BODY.get().get("objectName").asText());
        assertEquals("EQ-100", LAST_BODY.get().get("propertiesByPropertyApiName").get("equip_id").asText());
        assertFalse(LAST_BODY.get().get("propertiesByPropertyApiName").has("oee_pct"));

        assertEquals(1, created.getAffectedRows());
        assertNotNull(created.getSnapshot());
        assertEquals("EQ-100", created.getSnapshot().equipId);
        assertEquals("RUNNING", created.getSnapshot().status);
        assertEquals("EQ-100", created.getRawSnapshot().get("equip_id"));
        assertNotNull(created.getRuleDecision());
        assertEquals("WARN", created.getRuleDecision().get("action"));

        // Update with MutationPatch -> ONLY set fields transmitted, nested { objectName: {...} } snapshot unwrapped
        SparseEquipmentPatch patch = new SparseEquipmentPatch().status("IDLE");
        MutationResult<EquipmentModel> updated = client.objectSet("tck_equipment", EquipmentModel.class)
                .update("EQ-100", patch, "idem-upd-100");
        assertEquals("PUT", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/EQ-100", LAST_PATH.get());
        assertEquals("idem-upd-100", LAST_HEADERS.get().get("Idempotency-key"));
        JsonNode updatesNode = LAST_BODY.get().get("updatesByPropertyApiName");
        assertEquals(1, updatesNode.size());
        assertEquals("IDLE", updatesNode.get("status").asText());
        assertFalse(updatesNode.has("oee_pct"));
        assertFalse(updatesNode.has("equip_name"));

        assertEquals(1, updated.getAffectedRows());
        assertNotNull(updated.getSnapshot());
        assertEquals("EQ-100", updated.getSnapshot().equipId);
        assertEquals("IDLE", updated.getSnapshot().status);
        assertEquals(Double.valueOf(89.5), updated.getSnapshot().oeePct);

        // Upsert -> nested { "default": {...} } snapshot unwrapped
        EquipmentCreatePayload upsertInput = new EquipmentCreatePayload("EQ-101", "CNC Mill 101", "RUNNING", Double.valueOf(92.0));
        MutationResult<EquipmentModel> upserted = client.objectSet("tck_equipment", EquipmentModel.class)
                .upsert("EQ-101", upsertInput, "idem-ups-101");
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/upsert", LAST_PATH.get());
        assertEquals("EQ-101", LAST_BODY.get().get("primaryKeyValue").asText());
        assertEquals("idem-ups-101", LAST_HEADERS.get().get("Idempotency-key"));
        assertEquals(1, upserted.getAffectedRows());
        assertNotNull(upserted.getSnapshot());
        assertEquals("EQ-101", upserted.getSnapshot().equipId);
        assertEquals(Double.valueOf(92.0), upserted.getSnapshot().oeePct);

        // Soft Delete
        MutationResult<EquipmentModel> softDel = client.objectSet("tck_equipment", EquipmentModel.class)
                .delete("EQ-100", DeleteOptions.soft());
        assertEquals("DELETE", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/EQ-100", LAST_PATH.get());
        assertFalse(LAST_BODY.get().get("hardDelete").asBoolean());
        assertEquals(1, softDel.getAffectedRows());

        // Hard Delete with Idempotency-Key
        DeleteOptions hardOpts = DeleteOptions.builder()
                .hardDelete(true)
                .idempotencyKey("idem-del-101")
                .build();
        assertTrue(hardOpts.isHardDelete());
        MutationResult<EquipmentModel> hardDel = client.objectSet("tck_equipment", EquipmentModel.class)
                .delete("EQ-101", hardOpts);
        assertEquals("DELETE", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/EQ-101", LAST_PATH.get());
        assertTrue(LAST_BODY.get().get("hardDelete").asBoolean());
        assertEquals("idem-del-101", LAST_HEADERS.get().get("Idempotency-key"));
        assertEquals(1, hardDel.getAffectedRows());
        assertNull(hardDel.getSnapshot());
    }

    // ---- 2. BatchWrite (Atomic & Non-Atomic Partial Success) ----

    @Test
    void batchWriteAtomicAndPartialSuccess() {
        LoambaseClient client = newClient();

        // Atomic batchUpsert
        List<EquipmentCreatePayload> upsertItems = Arrays.asList(
                new EquipmentCreatePayload("EQ-201", "Lathe 1", "RUNNING", Double.valueOf(90.0)),
                new EquipmentCreatePayload("EQ-202", "Lathe 2", "IDLE", Double.valueOf(85.0)));
        BatchWriteResult<EquipmentModel> upsertRes = client.objectSet("tck_equipment", EquipmentModel.class)
                .batchUpsert(upsertItems, true);

        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment:batch-write", LAST_PATH.get());
        assertEquals("tck_equipment", LAST_BODY.get().get("objectName").asText());
        assertEquals("UPSERT", LAST_BODY.get().get("mode").asText());
        assertTrue(LAST_BODY.get().get("atomic").asBoolean());
        assertEquals(2, LAST_BODY.get().get("items").size());
        assertEquals("EQ-201", LAST_BODY.get().get("items").get(0).get("propertiesByPropertyApiName").get("equip_id").asText());

        assertTrue(upsertRes.isAllSucceeded());
        assertTrue(upsertRes.isAtomic());
        assertEquals("UPSERT", upsertRes.getMode());
        assertEquals(2, upsertRes.getTotalCount());
        assertEquals(2, upsertRes.getSucceededCount());
        assertEquals(0, upsertRes.getFailedCount());
        assertEquals("EQ-201", upsertRes.getResults().get(0).getSnapshot().equipId);
        assertEquals("EQ-202", upsertRes.getResults().get(1).getSnapshot().equipId);

        // Non-atomic partial-success batchUpdate with MutationPatch
        List<BatchWriteItem> updateItems = Arrays.asList(
                BatchWriteItem.ofPrimaryKeyAndProperties("EQ-201", new SparseEquipmentPatch().status("IDLE")),
                BatchWriteItem.ofPrimaryKeyAndProperties("EQ-MISSING", new SparseEquipmentPatch().status("FAULT")));
        BatchWriteResult<EquipmentModel> partialRes = client.objectSet("tck_equipment", EquipmentModel.class)
                .batchUpdate(updateItems, false);

        assertEquals("UPDATE", LAST_BODY.get().get("mode").asText());
        assertFalse(LAST_BODY.get().get("atomic").asBoolean());
        assertEquals(1, LAST_BODY.get().get("items").get(0).get("propertiesByPropertyApiName").size());
        assertFalse(partialRes.isAllSucceeded());
        assertEquals(2, partialRes.getTotalCount());
        assertEquals(1, partialRes.getSucceededCount());
        assertEquals(1, partialRes.getFailedCount());
        assertTrue(partialRes.getResults().get(0).isOk());
        assertEquals("EQ-201", partialRes.getResults().get(0).getPrimaryKey());
        assertFalse(partialRes.getResults().get(1).isOk());
        assertEquals("NOT_FOUND", partialRes.getResults().get(1).getErrorCode());
        assertEquals("Instance not found: EQ-MISSING", partialRes.getResults().get(1).getErrorMessage());

        // batchWrite explicit request with DELETE + hardDelete + idempotencyKey
        BatchWriteRequest deleteReq = BatchWriteRequest.builder()
                .mode(BatchWriteMode.DELETE)
                .atomic(true)
                .hardDelete(true)
                .idempotencyKey("idem-batch-del")
                .addItem(BatchWriteItem.ofPrimaryKey("EQ-201"))
                .build();
        BatchWriteResult<EquipmentModel> delRes = client.objectSet("tck_equipment", EquipmentModel.class)
                .batchWrite(deleteReq);
        assertEquals("idem-batch-del", LAST_HEADERS.get().get("Idempotency-key"));
        assertTrue(LAST_BODY.get().get("hardDelete").asBoolean());
        assertTrue(delRes.isAllSucceeded());
        assertEquals(1, delRes.getSucceededCount());
    }

    // ---- 3. Link & Unlink ----

    @Test
    void linkAndUnlinkMutations() {
        LoambaseClient client = newClient();

        MutationResult<Map<String, Object>> linked = client.objectSet("tck_equipment", EquipmentModel.class)
                .link("EQ-001", "equipment_work_orders", "WO-1001");
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/EQ-001/links/equipment_work_orders", LAST_PATH.get());
        assertEquals("WO-1001", LAST_BODY.get().get("targetPrimaryKey").asText());
        assertEquals(1, linked.getAffectedRows());
        assertEquals("WO-1001", linked.getSnapshot().get("targetPrimaryKey"));

        MutationResult<Map<String, Object>> unlinked = client.objectSet("tck_equipment", EquipmentModel.class)
                .unlink("EQ-001", "equipment_work_orders", "WO-1001");
        assertEquals("DELETE", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/EQ-001/links/equipment_work_orders", LAST_PATH.get());
        assertEquals("WO-1001", LAST_BODY.get().get("targetPrimaryKey").asText());
        assertEquals(1, unlinked.getAffectedRows());
    }

    // ---- 4. ActionClient: getRunStatus, listRuns, stagePlan / commitPlan / rollbackPlan ----

    @Test
    void actionClientRunStatusListRunsAndStagePlanLifecycle() {
        LoambaseClient client = newClient();

        // getRunStatus
        ActionResult status = client.actions().getRunStatus("run_status_001");
        assertEquals("GET", LAST_METHOD.get());
        assertEquals("/api/v1/actions/runs/run_status_001", LAST_PATH.get());
        assertTrue(status.isSuccess());
        assertEquals("COMPLETED", status.getStatus());
        assertEquals("run_status_001", status.getRunId());
        assertEquals("tr_status_001", status.getTraceId());

        // listRuns
        Map<String, Object> filters = new LinkedHashMap<String, Object>();
        filters.put("objectName", "tck_equipment");
        filters.put("status", "SUCCESS");
        filters.put("current", Integer.valueOf(1));
        filters.put("size", Integer.valueOf(10));
        PageResult<Map<String, Object>> runsPage = client.actions().listRuns(filters);
        assertEquals("GET", LAST_METHOD.get());
        assertEquals("/api/v1/actions/runs", LAST_PATH.get());
        assertTrue(LAST_QUERY.get().contains("objectName=tck_equipment"));
        assertTrue(LAST_QUERY.get().contains("status=SUCCESS"));
        assertEquals(2L, runsPage.getTotal());
        assertEquals(2, runsPage.getRecords().size());
        assertEquals("run_001", runsPage.getRecords().get(0).get("actionRunId"));

        // stagePlan
        ActionStagePlanRequest planReq = ActionStagePlanRequest.builder()
                .planName("Overheat Mitigation Plan")
                .idempotencyKey("idem-plan-001")
                .purpose("Mitigate spindle overheating on Line 1")
                .riskLevel("HIGH")
                .impactPreview(Collections.<String, Object>singletonMap("oeeDeltaPct", Double.valueOf(-1.2)))
                .addAction(ActionStagePlanItem.builder()
                        .objectName("tck_equipment")
                        .actionName("dispatch_maintenance")
                        .primaryKeyValue("EQ-002")
                        .param("priority", "HIGH")
                        .build())
                .addAction(ActionStagePlanItem.builder()
                        .objectName("tck_equipment")
                        .actionName("batch_mark_status")
                        .primaryKeyValues(Arrays.asList("EQ-002", "EQ-003"))
                        .param("target_status", "IDLE")
                        .build())
                .build();

        ActionStagePlanResult stagedPlan = client.actions().stagePlan(planReq);
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/actions/stage-plan", LAST_PATH.get());
        assertEquals("idem-plan-001", LAST_HEADERS.get().get("Idempotency-key"));
        assertEquals(2, LAST_BODY.get().get("actions").size());
        assertTrue(stagedPlan.isStaged());
        assertEquals("plan:abc123", stagedPlan.getStageId());
        assertEquals("Overheat Mitigation Plan", stagedPlan.getPlanName());
        assertEquals(2, stagedPlan.getActionCount());
        assertEquals(Arrays.asList("run_p1", "run_p2"), stagedPlan.getRunIds());
        assertEquals(1, stagedPlan.getCombinedDiffPreview().size());
        assertEquals(Double.valueOf(-1.2), stagedPlan.getImpactPreview().get("oeeDeltaPct"));

        // commitPlan
        ActionStagePlanResult committedPlan = client.actions().commitPlan("plan:abc123");
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/actions/stage-plan/plan%3Aabc123/commit", LAST_PATH.get());
        assertTrue(committedPlan.isCommitted());
        assertEquals("COMMITTED", committedPlan.getStatus());

        // rollbackPlan with reason
        ActionStagePlanResult rolledBackPlan = client.actions().rollbackPlan("plan:abc123", "Operator cancelled");
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/actions/stage-plan/plan%3Aabc123/rollback", LAST_PATH.get());
        assertTrue(LAST_QUERY.get().contains("reason=Operator+cancelled"));
        assertTrue(rolledBackPlan.isRolledBack());
        assertEquals("ROLLED_BACK", rolledBackPlan.getStatus());
    }

    // ---- 5. LoambaseClient: convertUnit, batchQuery, facets, explain ----

    @Test
    void unitConversionBatchQueryFacetsAndExplain() {
        LoambaseClient client = newClient();

        // convertUnit
        UnitConversionResult converted = client.convertUnit("sys.duration_min", "sys.duration_sec", 2.5);
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/value-types:convert-unit", LAST_PATH.get());
        assertEquals("sys.duration_min", LAST_BODY.get().get("fromValueType").asText());
        assertEquals("sys.duration_sec", LAST_BODY.get().get("toValueType").asText());
        assertEquals(2.5, LAST_BODY.get().get("value").asDouble(), 0.0001);
        assertEquals(150.0, converted.getConvertedValue().doubleValue(), 0.0001);
        assertEquals("TIME_DURATION", converted.getDimension());
        assertEquals("min", converted.getSourceSymbol());
        assertEquals("s", converted.getTargetSymbol());

        // batchQuery
        Map<String, Map<String, Object>> queries = new LinkedHashMap<String, Map<String, Object>>();
        queries.put("active", Collections.<String, Object>singletonMap("objectName", "tck_equipment"));
        queries.put("orders", Collections.<String, Object>singletonMap("objectName", "tck_work_order"));
        Map<String, Object> batchResp = client.batchQuery(queries, true);
        assertEquals("/api/v1/ontology/query:batch", LAST_PATH.get());
        assertTrue(LAST_BODY.get().get("failFast").asBoolean());
        assertNotNull(batchResp.get("results"));

        // facets
        Map<String, Object> facetReq = new LinkedHashMap<String, Object>();
        facetReq.put("facets", Collections.singletonList(
                Collections.<String, Object>singletonMap("propertyApiName", "status")));
        Map<String, Object> facetsResp = client.facets("tck_equipment", facetReq);
        assertEquals("/api/v1/ontology/query:facets", LAST_PATH.get());
        assertEquals("tck_equipment", LAST_BODY.get().get("objectName").asText());
        assertNotNull(facetsResp.get("facets"));

        // explain
        Map<String, Object> explainResp = client.explain(
                Collections.<String, Object>singletonMap("objectName", "tck_equipment"));
        assertEquals("/api/v1/ontology/query/explain", LAST_PATH.get());
        assertEquals("DUCKDB_SCAN", explainResp.get("engine"));
    }

    // ---- 6. Tier 2: DecisionClient ----

    @Test
    void decisionClientEvaluateAndEvaluateBatch() {
        LoambaseClient client = newClient();

        Map<String, Object> evalReq = new LinkedHashMap<String, Object>();
        evalReq.put("objectId", "EQ-001");
        Map<String, Object> verdict = client.decision().evaluate("equip_overheat_guard", evalReq);
        assertEquals("/api/v1/ontology/decision-models/equip_overheat_guard:evaluate", LAST_PATH.get());
        assertEquals("EQ-001", LAST_BODY.get().get("objectId").asText());
        assertEquals("ALLOW", verdict.get("decision"));

        Map<String, Object> batchReq = Collections.<String, Object>singletonMap(
                "items", Collections.singletonList(Collections.<String, Object>singletonMap("objectId", "EQ-002")));
        Map<String, Object> batchVerdict = client.decision().evaluateBatch("equip_overheat_guard", batchReq);
        assertEquals("/api/v1/ontology/decision-models/equip_overheat_guard:evaluate-batch", LAST_PATH.get());
        assertEquals(Integer.valueOf(1), batchVerdict.get("total"));
    }

    // ---- 7. Tier 2: WorkflowClient ----

    @Test
    void workflowClientStartGetInstanceListTasksAndCompleteTask() {
        LoambaseClient client = newClient();

        // start returning bare String instanceId
        Map<String, Object> startRes = client.workflow().start(
                "maint_approval_wf",
                Collections.<String, Object>singletonMap("equipId", "EQ-002"));
        assertEquals("/api/v1/workflows/instances", LAST_PATH.get());
        assertEquals("maint_approval_wf", LAST_BODY.get().get("definitionId").asText());
        assertEquals("EQ-002", LAST_BODY.get().get("context").get("equipId").asText());
        assertEquals("wf_inst_001", startRes.get("instanceId"));

        // start returning object response
        WORKFLOW_RETURN_OBJECT.set(true);
        Map<String, Object> startObjRes = client.workflow().start("maint_approval_wf", null);
        assertEquals("wf_inst_obj_002", startObjRes.get("instanceId"));
        assertEquals("RUNNING", startObjRes.get("status"));

        // getInstance
        Map<String, Object> inst = client.workflow().getInstance("wf_inst_001");
        assertEquals("GET", LAST_METHOD.get());
        assertEquals("/api/v1/workflows/instances/wf_inst_001", LAST_PATH.get());
        assertEquals("RUNNING", inst.get("status"));

        // listTasks
        Map<String, Object> taskFilter = new LinkedHashMap<String, Object>();
        taskFilter.put("status", "TODO");
        taskFilter.put("assignee", "eng_zhang");
        PageResult<Map<String, Object>> tasks = client.workflow().listTasks(taskFilter);
        assertEquals("/api/v1/workflows/tasks", LAST_PATH.get());
        assertTrue(LAST_QUERY.get().contains("status=TODO"));
        assertTrue(LAST_QUERY.get().contains("assignee=eng_zhang"));
        assertEquals(1L, tasks.getTotal());
        assertEquals("task_001", tasks.getRecords().get(0).get("id"));

        // completeTask with raw output map -> wrapped under variables, boolean response normalized
        Map<String, Object> completeRes = client.workflow().completeTask(
                "task_001",
                Collections.<String, Object>singletonMap("approved", Boolean.TRUE));
        assertEquals("POST", LAST_METHOD.get());
        assertEquals("/api/v1/workflows/tasks/task_001/complete", LAST_PATH.get());
        assertTrue(LAST_BODY.get().get("variables").get("approved").asBoolean());
        assertEquals(Boolean.TRUE, completeRes.get("completed"));
        assertEquals("task_001", completeRes.get("taskId"));
    }

    // ---- 8. Tier 2: MediaClient (list, getStreamUrl, upload 3-step + dedup, unbind) ----

    @Test
    void mediaClientListStreamUploadDedupAndUnbind() {
        LoambaseClient client = newClient();

        // list
        List<Map<String, Object>> listed = client.media().list("tck_equipment", "EQ-001", "inspection_photos");
        assertEquals("GET", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/instances/EQ-001/media", LAST_PATH.get());
        assertEquals("propertyApiName=inspection_photos", LAST_QUERY.get());
        assertEquals(1, listed.size());
        assertEquals("asset_001", listed.get(0).get("assetId"));

        // getStreamUrl
        Map<String, Object> stream = client.media().getStreamUrl("asset_001");
        assertEquals("/api/v1/media/asset_001/stream-url", LAST_PATH.get());
        assertEquals("https://minio.local/presigned/asset_001", stream.get("url"));

        // upload (full 3-step with raw binary bytes including non-UTF8 bytes!)
        byte[] binaryPng = new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, (byte) 0xFF, 0x00, 0x42 };
        String expectedSha = MediaClient.sha256Hex(binaryPng);
        Map<String, Object> uploaded = client.media().upload(
                "tck_equipment",
                "EQ-001",
                "inspection_photos",
                "spindle.png",
                binaryPng,
                "image/png",
                "Daily check");
        assertEquals(1, UPLOAD_PUT_COUNT.get());
        assertEquals(1, COMMIT_COUNT.get());
        assertArrayEquals(binaryPng, LAST_UPLOAD_BYTES.get());
        assertEquals("image/png", LAST_UPLOAD_HEADERS.get().get("Content-type"));
        assertEquals("x-presign-ok", LAST_UPLOAD_HEADERS.get().get("X-amz-meta-check"));
        // Presigned PUT MUST NOT leak LoamBase Bearer token!
        assertNull(LAST_UPLOAD_HEADERS.get().get("Authorization"));
        assertEquals("asset_new_001", uploaded.get("assetId"));
        assertEquals("INDEXED", uploaded.get("ingestionStatus"));
        assertEquals(64, expectedSha.length());

        // upload (SHA-256 deduplicated -> skips PUT and commit!)
        byte[] dedupBytes = "already-stored".getBytes(StandardCharsets.UTF_8);
        Map<String, Object> deduped = client.media().upload(
                "tck_equipment",
                "EQ-001",
                "manual_doc",
                "dedup.pdf",
                dedupBytes,
                "application/pdf",
                null);
        assertEquals(Boolean.TRUE, deduped.get("deduplicated"));
        assertEquals("asset_dedup_999", deduped.get("assetId"));
        assertEquals(1, UPLOAD_PUT_COUNT.get());
        assertEquals(1, COMMIT_COUNT.get());

        // unbind
        client.media().unbind("tck_equipment", "EQ-001", "bind_001");
        assertEquals("DELETE", LAST_METHOD.get());
        assertEquals("/api/v1/ontology/objects/tck_equipment/instances/EQ-001/media/bind_001", LAST_PATH.get());
    }

    // ---- 9. Tier 2: PermissionsClient ----

    @Test
    void permissionsClientCachingCanAndInvalidate() {
        LoambaseClient client = newClient();

        Map<String, Object> perms1 = client.permissions().getMyPermissions(false);
        assertEquals("ws_tck_standard", perms1.get("workspaceId"));
        assertEquals(1, PERMISSIONS_FETCH_COUNT.get());

        // Cached hit
        assertTrue(client.permissions().can("OBJECT", "tck_equipment", "READ"));
        assertTrue(client.permissions().can("OBJECT", "tck_equipment", "WRITE"));
        assertFalse(client.permissions().can("OBJECT", "tck_equipment", "DELETE"));
        assertTrue(client.permissions().can("ACTION", "dispatch_maintenance", "EXECUTE"));
        assertEquals(1, PERMISSIONS_FETCH_COUNT.get());

        // Invalidate + refresh with global ADMIN role
        PERMISSIONS_ADMIN_MODE.set(true);
        client.permissions().invalidate();
        assertTrue(client.permissions().can("OBJECT", "any_object", "DELETE"));
        assertEquals(2, PERMISSIONS_FETCH_COUNT.get());

        // Force refresh
        client.permissions().getMyPermissions(true);
        assertEquals(3, PERMISSIONS_FETCH_COUNT.get());
    }

    // ---- 10. Custom 1-method HttpTransport backward compatibility ----

    @Test
    void customSingleMethodHttpTransportRemainsCompatible() throws IOException {
        HttpTransport legacyTransport = new HttpTransport() {
            @Override
            public HttpResponse execute(String method, String url, Map<String, String> headers, String body) {
                return new HttpResponse(200, Collections.<String, List<String>>emptyMap(), method + ":" + body);
            }
        };
        HttpResponse resp = legacyTransport.executeBytes(
                "PUT",
                "http://example.test/upload",
                Collections.<String, String>emptyMap(),
                "hello".getBytes(StandardCharsets.UTF_8));
        assertTrue(resp.isSuccessful());
        assertEquals("PUT:hello", resp.getBody());
    }

    // ---- Test DTOs ----

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class EquipmentModel {
        @JsonProperty("equip_id")
        public String equipId;
        @JsonProperty("equip_name")
        public String equipName;
        @JsonProperty("status")
        public String status;
        @JsonProperty("oee_pct")
        public Double oeePct;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class EquipmentCreatePayload {
        @JsonProperty("equip_id")
        public final String equipId;
        @JsonProperty("equip_name")
        public final String equipName;
        @JsonProperty("status")
        public final String status;
        @JsonProperty("oee_pct")
        public final Double oeePct;

        public EquipmentCreatePayload(String equipId, String equipName, String status, Double oeePct) {
            this.equipId = equipId;
            this.equipName = equipName;
            this.status = status;
            this.oeePct = oeePct;
        }
    }

    public static final class SparseEquipmentPatch implements MutationPatch {
        private final Map<String, Object> updates = new LinkedHashMap<String, Object>();

        public SparseEquipmentPatch status(String status) {
            updates.put("status", status);
            return this;
        }

        public SparseEquipmentPatch oeePct(Double oeePct) {
            updates.put("oee_pct", oeePct);
            return this;
        }

        @Override
        public Map<String, Object> toUpdateMap() {
            return Collections.unmodifiableMap(new LinkedHashMap<String, Object>(updates));
        }
    }

    // ---- Mock HTTP Handler ----

    private static final class TierMockHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getRawPath();
            String query = exchange.getRequestURI().getRawQuery();
            Map<String, String> flatHeaders = new LinkedHashMap<String, String>();
            for (Map.Entry<String, List<String>> e : exchange.getRequestHeaders().entrySet()) {
                if (!e.getValue().isEmpty()) {
                    flatHeaders.put(e.getKey(), e.getValue().get(0));
                }
            }

            byte[] rawBytes = readAllBytes(exchange.getRequestBody());

            // Presigned binary upload mock endpoint
            if ("PUT".equals(method) && path.startsWith("/presigned-upload/")) {
                UPLOAD_PUT_COUNT.incrementAndGet();
                LAST_UPLOAD_BYTES.set(rawBytes);
                LAST_UPLOAD_HEADERS.set(flatHeaders);
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
                return;
            }

            LAST_METHOD.set(method);
            LAST_PATH.set(path);
            LAST_QUERY.set(query);
            LAST_HEADERS.set(flatHeaders);

            String rawBody = new String(rawBytes, StandardCharsets.UTF_8);
            JsonNode bodyNode = rawBody.trim().isEmpty() ? MAPPER.createObjectNode() : MAPPER.readTree(rawBody);
            LAST_BODY.set(bodyNode);

            // Direct CRUD: Create
            if ("POST".equals(method) && "/api/v1/ontology/objects/tck_equipment".equals(path)) {
                Map<String, Object> snap = new LinkedHashMap<String, Object>();
                snap.put("equip_id", "EQ-100");
                snap.put("equip_name", "CNC Mill 100");
                snap.put("status", "RUNNING");
                Map<String, Object> rule = new LinkedHashMap<String, Object>();
                rule.put("action", "WARN");
                rule.put("message", "Missing oee_pct");
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("affectedRows", Integer.valueOf(1));
                resp.put("snapshot", snap);
                resp.put("ruleDecision", rule);
                sendEnvelope(exchange, resp);
                return;
            }

            // Direct CRUD: Update (nested { objectName: {...} } snapshot)
            if ("PUT".equals(method) && path.startsWith("/api/v1/ontology/objects/tck_equipment/")) {
                Map<String, Object> inner = new LinkedHashMap<String, Object>();
                inner.put("equip_id", "EQ-100");
                inner.put("status", "IDLE");
                inner.put("oee_pct", Double.valueOf(89.5));
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("affectedRows", Integer.valueOf(1));
                resp.put("snapshot", Collections.singletonMap("tck_equipment", inner));
                sendEnvelope(exchange, resp);
                return;
            }

            // Direct CRUD: Upsert (nested { "default": {...} } snapshot)
            if ("POST".equals(method) && "/api/v1/ontology/objects/tck_equipment/upsert".equals(path)) {
                Map<String, Object> inner = new LinkedHashMap<String, Object>();
                inner.put("equip_id", "EQ-101");
                inner.put("status", "RUNNING");
                inner.put("oee_pct", Double.valueOf(92.0));
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("affectedRows", Integer.valueOf(1));
                resp.put("snapshot", Collections.singletonMap("default", inner));
                sendEnvelope(exchange, resp);
                return;
            }

            // Direct CRUD: Delete
            if ("DELETE".equals(method) && path.matches("/api/v1/ontology/objects/tck_equipment/[^/]+")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("affectedRows", Integer.valueOf(1));
                resp.put("snapshot", null);
                sendEnvelope(exchange, resp);
                return;
            }

            // BatchWrite
            if ("POST".equals(method) && "/api/v1/ontology/objects/tck_equipment:batch-write".equals(path)) {
                String mode = bodyNode.get("mode").asText();
                boolean atomic = bodyNode.get("atomic").asBoolean();
                if ("UPSERT".equals(mode)) {
                    Map<String, Object> r0 = new LinkedHashMap<String, Object>();
                    r0.put("index", Integer.valueOf(0));
                    r0.put("primaryKey", "EQ-201");
                    r0.put("ok", Boolean.TRUE);
                    r0.put("affectedRows", Integer.valueOf(1));
                    r0.put("snapshot", Collections.singletonMap("equip_id", "EQ-201"));

                    Map<String, Object> r1 = new LinkedHashMap<String, Object>();
                    r1.put("index", Integer.valueOf(1));
                    r1.put("primaryKey", "EQ-202");
                    r1.put("ok", Boolean.TRUE);
                    r1.put("affectedRows", Integer.valueOf(1));
                    r1.put("snapshot", Collections.singletonMap("tck_equipment", Collections.singletonMap("equip_id", "EQ-202")));

                    Map<String, Object> resp = new LinkedHashMap<String, Object>();
                    resp.put("mode", "UPSERT");
                    resp.put("atomic", Boolean.valueOf(atomic));
                    resp.put("totalCount", Integer.valueOf(2));
                    resp.put("succeededCount", Integer.valueOf(2));
                    resp.put("failedCount", Integer.valueOf(0));
                    resp.put("results", Arrays.asList(r0, r1));
                    sendEnvelope(exchange, resp);
                    return;
                }
                if ("UPDATE".equals(mode)) {
                    Map<String, Object> r0 = new LinkedHashMap<String, Object>();
                    r0.put("index", Integer.valueOf(0));
                    r0.put("primaryKey", "EQ-201");
                    r0.put("ok", Boolean.TRUE);
                    r0.put("affectedRows", Integer.valueOf(1));
                    r0.put("snapshot", Collections.singletonMap("equip_id", "EQ-201"));

                    Map<String, Object> r1 = new LinkedHashMap<String, Object>();
                    r1.put("index", Integer.valueOf(1));
                    r1.put("primaryKey", "EQ-MISSING");
                    r1.put("ok", Boolean.FALSE);
                    r1.put("affectedRows", Integer.valueOf(0));
                    r1.put("errorCode", "NOT_FOUND");
                    r1.put("errorMessage", "Instance not found: EQ-MISSING");

                    Map<String, Object> resp = new LinkedHashMap<String, Object>();
                    resp.put("mode", "UPDATE");
                    resp.put("atomic", Boolean.valueOf(atomic));
                    resp.put("totalCount", Integer.valueOf(2));
                    resp.put("succeededCount", Integer.valueOf(1));
                    resp.put("failedCount", Integer.valueOf(1));
                    resp.put("results", Arrays.asList(r0, r1));
                    sendEnvelope(exchange, resp);
                    return;
                }
                Map<String, Object> r0 = new LinkedHashMap<String, Object>();
                r0.put("index", Integer.valueOf(0));
                r0.put("primaryKey", "EQ-201");
                r0.put("ok", Boolean.TRUE);
                r0.put("affectedRows", Integer.valueOf(1));
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("mode", mode);
                resp.put("atomic", Boolean.valueOf(atomic));
                resp.put("totalCount", Integer.valueOf(1));
                resp.put("succeededCount", Integer.valueOf(1));
                resp.put("failedCount", Integer.valueOf(0));
                resp.put("results", Collections.singletonList(r0));
                sendEnvelope(exchange, resp);
                return;
            }

            // Link / Unlink
            if (("POST".equals(method) || "DELETE".equals(method))
                    && path.matches("/api/v1/ontology/objects/[^/]+/[^/]+/links/[^/]+")) {
                Map<String, Object> snap = new LinkedHashMap<String, Object>();
                snap.put("targetPrimaryKey", bodyNode.get("targetPrimaryKey").asText());
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("affectedRows", Integer.valueOf(1));
                resp.put("snapshot", snap);
                sendEnvelope(exchange, resp);
                return;
            }

            // Action getRunStatus
            if ("GET".equals(method) && path.startsWith("/api/v1/actions/runs/")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("status", "COMPLETED");
                resp.put("trace_id", "tr_status_001");
                resp.put("result_json", Collections.singletonMap("ok", Boolean.TRUE));
                sendEnvelope(exchange, resp);
                return;
            }

            // Action listRuns
            if ("GET".equals(method) && "/api/v1/actions/runs".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("records", Arrays.asList(
                        Collections.singletonMap("actionRunId", "run_001"),
                        Collections.singletonMap("actionRunId", "run_002")));
                resp.put("total", Integer.valueOf(2));
                resp.put("current", Integer.valueOf(1));
                resp.put("size", Integer.valueOf(10));
                sendEnvelope(exchange, resp);
                return;
            }

            // ActionPlan stagePlan / commitPlan / rollbackPlan
            if ("POST".equals(method) && "/api/v1/actions/stage-plan".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("stageId", "plan:abc123");
                resp.put("planName", bodyNode.get("planName").asText());
                resp.put("status", "STAGED");
                resp.put("actionCount", Integer.valueOf(2));
                resp.put("runIds", Arrays.asList("run_p1", "run_p2"));
                resp.put("combinedDiffPreview", Collections.singletonList(
                        Collections.singletonMap("field", "status")));
                resp.put("impactPreview", Collections.singletonMap("oeeDeltaPct", Double.valueOf(-1.2)));
                resp.put("warnings", Collections.emptyList());
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && path.endsWith("/commit") && path.startsWith("/api/v1/actions/stage-plan/")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("stageId", "plan:abc123");
                resp.put("status", "COMMITTED");
                resp.put("actionCount", Integer.valueOf(2));
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && path.endsWith("/rollback") && path.startsWith("/api/v1/actions/stage-plan/")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("stageId", "plan:abc123");
                resp.put("status", "ROLLED_BACK");
                resp.put("actionCount", Integer.valueOf(2));
                sendEnvelope(exchange, resp);
                return;
            }

            // convertUnit
            if ("POST".equals(method) && "/api/v1/ontology/value-types:convert-unit".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("fromValueType", "sys.duration_min");
                resp.put("toValueType", "sys.duration_sec");
                resp.put("dimension", "TIME_DURATION");
                resp.put("sourceValue", Double.valueOf(2.5));
                resp.put("sourceSymbol", "min");
                resp.put("convertedValue", Double.valueOf(150.0));
                resp.put("targetSymbol", "s");
                sendEnvelope(exchange, resp);
                return;
            }

            // batchQuery / facets / explain
            if ("POST".equals(method) && "/api/v1/ontology/query:batch".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("results", Collections.singletonMap("active", Collections.singletonMap("ok", Boolean.TRUE)));
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && "/api/v1/ontology/query:facets".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("facets", Collections.singletonMap("status", Collections.singletonMap("totalDistinct", Integer.valueOf(3))));
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && "/api/v1/ontology/query/explain".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("engine", "DUCKDB_SCAN");
                sendEnvelope(exchange, resp);
                return;
            }

            // Decision
            if ("POST".equals(method) && path.endsWith(":evaluate")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("decision", "ALLOW");
                resp.put("matchedRule", "rule_safe");
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && path.endsWith(":evaluate-batch")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("total", Integer.valueOf(1));
                sendEnvelope(exchange, resp);
                return;
            }

            // Workflow
            if ("POST".equals(method) && "/api/v1/workflows/instances".equals(path)) {
                if (WORKFLOW_RETURN_OBJECT.get()) {
                    Map<String, Object> resp = new LinkedHashMap<String, Object>();
                    resp.put("instanceId", "wf_inst_obj_002");
                    resp.put("status", "RUNNING");
                    sendEnvelope(exchange, resp);
                } else {
                    sendEnvelope(exchange, "wf_inst_001");
                }
                return;
            }
            if ("GET".equals(method) && path.startsWith("/api/v1/workflows/instances/")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("id", "wf_inst_001");
                resp.put("status", "RUNNING");
                sendEnvelope(exchange, resp);
                return;
            }
            if ("GET".equals(method) && "/api/v1/workflows/tasks".equals(path)) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("records", Collections.singletonList(Collections.singletonMap("id", "task_001")));
                resp.put("total", Integer.valueOf(1));
                resp.put("current", Integer.valueOf(1));
                resp.put("size", Integer.valueOf(10));
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/workflows/tasks/[^/]+/complete")) {
                sendEnvelope(exchange, Boolean.TRUE);
                return;
            }

            // Media
            if ("GET".equals(method) && path.matches("/api/v1/ontology/objects/[^/]+/instances/[^/]+/media")) {
                sendEnvelope(exchange, Collections.singletonList(Collections.singletonMap("assetId", "asset_001")));
                return;
            }
            if ("GET".equals(method) && path.matches("/api/v1/media/[^/]+/stream-url")) {
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("assetId", "asset_001");
                resp.put("url", "https://minio.local/presigned/asset_001");
                resp.put("expiresInSeconds", Integer.valueOf(300));
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && "/api/v1/media/upload:prepare".equals(path)) {
                String fileName = bodyNode.get("fileName").asText();
                if ("dedup.pdf".equals(fileName)) {
                    Map<String, Object> resp = new LinkedHashMap<String, Object>();
                    resp.put("assetId", "asset_dedup_999");
                    resp.put("bindingId", "bind_dedup_999");
                    resp.put("deduplicated", Boolean.TRUE);
                    sendEnvelope(exchange, resp);
                    return;
                }
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("assetId", "asset_new_001");
                resp.put("deduplicated", Boolean.FALSE);
                resp.put("uploadUrl", baseUrl + "/presigned-upload/asset_new_001");
                resp.put("requiredHeaders", Collections.singletonMap("X-Amz-Meta-Check", "x-presign-ok"));
                sendEnvelope(exchange, resp);
                return;
            }
            if ("POST".equals(method) && path.matches("/api/v1/media/[^/]+:commit")) {
                COMMIT_COUNT.incrementAndGet();
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("assetId", "asset_new_001");
                resp.put("ingestionStatus", "INDEXED");
                sendEnvelope(exchange, resp);
                return;
            }
            if ("DELETE".equals(method) && path.matches("/api/v1/ontology/objects/[^/]+/instances/[^/]+/media/[^/]+")) {
                sendEnvelope(exchange, null);
                return;
            }

            // Permissions
            if ("GET".equals(method) && "/api/v1/access-control/my-permissions".equals(path)) {
                PERMISSIONS_FETCH_COUNT.incrementAndGet();
                Map<String, Object> resp = new LinkedHashMap<String, Object>();
                resp.put("workspaceId", "ws_tck_standard");
                if (PERMISSIONS_ADMIN_MODE.get()) {
                    resp.put("globalRoles", Collections.singletonList("ADMIN"));
                    resp.put("permissions", Collections.emptyMap());
                } else {
                    resp.put("globalRoles", Collections.singletonList("MEMBER"));
                    Map<String, Object> perms = new LinkedHashMap<String, Object>();
                    perms.put("OBJECT", Collections.singletonMap("tck_equipment", Arrays.asList("READ", "WRITE")));
                    perms.put("ACTION", Collections.singletonMap("*", Collections.singletonList("EXECUTE")));
                    resp.put("permissions", perms);
                }
                sendEnvelope(exchange, resp);
                return;
            }

            Map<String, Object> err = new LinkedHashMap<String, Object>();
            err.put("code", "NOT_FOUND");
            err.put("message", "Unhandled route: " + method + " " + path);
            sendJson(exchange, 404, err);
        }

        private static byte[] readAllBytes(InputStream is) throws IOException {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        }

        private static void sendEnvelope(HttpExchange exchange, Object data) throws IOException {
            Map<String, Object> env = new LinkedHashMap<String, Object>();
            env.put("code", Integer.valueOf(200));
            env.put("data", data);
            sendJson(exchange, 200, env);
        }

        private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
            byte[] bytes = MAPPER.writeValueAsBytes(payload);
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
