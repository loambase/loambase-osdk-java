package com.loambase.osdk.runtime;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.deser.DeserializationProblemHandler;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.loambase.osdk.runtime.action.ActionClient;
import com.loambase.osdk.runtime.auth.PatTokenProvider;
import com.loambase.osdk.runtime.auth.ServicePrincipalTokenProvider;
import com.loambase.osdk.runtime.auth.TokenProvider;
import com.loambase.osdk.runtime.decision.DecisionClient;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.function.FunctionClient;
import com.loambase.osdk.runtime.http.HttpResponse;
import com.loambase.osdk.runtime.http.HttpTransport;
import com.loambase.osdk.runtime.http.HttpUrlConnectionTransport;
import com.loambase.osdk.runtime.media.MediaClient;
import com.loambase.osdk.runtime.metric.MetricClient;
import com.loambase.osdk.runtime.permissions.PermissionsClient;
import com.loambase.osdk.runtime.query.ObjectSet;
import com.loambase.osdk.runtime.timeseries.TimeSeriesClient;
import com.loambase.osdk.runtime.types.UnitConversionResult;
import com.loambase.osdk.runtime.types.ValueTypeMeta;
import com.loambase.osdk.runtime.workflow.WorkflowClient;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Primary thread-safe client for accessing the LoamBase Foundry Ontology Runtime APIs.
 */
public final class LoambaseClient {

    private static final Logger LOGGER = LoggerFactory.getLogger(LoambaseClient.class);
    private static final ObjectMapper FINGERPRINT_MAPPER = new ObjectMapper();
    private static final char[] HEX_LOWER = "0123456789abcdef".toCharArray();

    private final String baseUrl;
    private final TokenProvider tokenProvider;
    private final String workspaceId;
    private final String tenantId;
    private final HttpTransport transport;
    private final ObjectMapper objectMapper;
    private final Map<String, String> extraHeaders;
    private final RetryConfig retryConfig;
    private final RequestObserver requestObserver;
    private final Supplier<String> traceparentProvider;

    private final ActionClient actionClient;
    private final MetricClient metricClient;
    private final FunctionClient functionClient;
    private final TimeSeriesClient timeSeriesClient;
    private final DecisionClient decisionClient;
    private final WorkflowClient workflowClient;
    private final MediaClient mediaClient;
    private final PermissionsClient permissionsClient;

    private LoambaseClient(Builder builder) {
        if (builder.baseUrl == null || builder.baseUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("baseUrl must not be null or empty");
        }
        String normalizedBase = builder.baseUrl.trim();
        while (normalizedBase.endsWith("/")) {
            normalizedBase = normalizedBase.substring(0, normalizedBase.length() - 1);
        }
        this.baseUrl = normalizedBase;
        this.tokenProvider = builder.tokenProvider;
        this.workspaceId = trimToNull(builder.workspaceId);
        this.tenantId = trimToNull(builder.tenantId);
        this.transport = builder.transport != null
                ? builder.transport
                : new HttpUrlConnectionTransport(builder.connectTimeoutMs, builder.readTimeoutMs);
        this.objectMapper = builder.objectMapper != null ? builder.objectMapper : createDefaultObjectMapper();
        this.extraHeaders = Collections.unmodifiableMap(new LinkedHashMap<String, String>(builder.extraHeaders));
        this.retryConfig = builder.retryConfig != null ? builder.retryConfig : RetryConfig.defaults();
        this.requestObserver = builder.requestObserver;
        this.traceparentProvider = builder.traceparentProvider;

        this.actionClient = new ActionClient(this);
        this.metricClient = new MetricClient(this);
        this.functionClient = new FunctionClient(this);
        this.timeSeriesClient = new TimeSeriesClient(this);
        this.decisionClient = new DecisionClient(this);
        this.workflowClient = new WorkflowClient(this);
        this.mediaClient = new MediaClient(this);
        this.permissionsClient = new PermissionsClient(this);
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Constructs a {@link LoambaseClient} from standard environment variables ({@link System#getenv()}).
     *
     * <p>Reads {@code LOAMBASE_BASE_URL}, {@code LOAMBASE_WORKSPACE_ID}, {@code LOAMBASE_TENANT_ID},
     * preferring {@code LOAMBASE_CLIENT_ID} + {@code LOAMBASE_CLIENT_SECRET} (with optional
     * {@code LOAMBASE_TOKEN_URL}, defaulting to {@code <baseUrl>/api/v1/iam/oauth/token}), else {@code LOAMBASE_TOKEN}.</p>
     */
    public static LoambaseClient fromEnv() {
        return fromEnv(System.getenv());
    }

    /**
     * Constructs a {@link LoambaseClient} from the supplied environment variable map (useful for unit tests).
     */
    public static LoambaseClient fromEnv(Map<String, String> env) {
        if (env == null) {
            throw new IllegalArgumentException("env must not be null");
        }
        String rawBaseUrl = trimToNull(env.get("LOAMBASE_BASE_URL"));
        if (rawBaseUrl == null) {
            throw new IllegalArgumentException("Environment variable LOAMBASE_BASE_URL is required");
        }
        String normalizedBase = rawBaseUrl;
        while (normalizedBase.endsWith("/")) {
            normalizedBase = normalizedBase.substring(0, normalizedBase.length() - 1);
        }

        String resolvedTenantId = trimToNull(env.get("LOAMBASE_TENANT_ID"));
        Builder builder = builder()
                .baseUrl(normalizedBase)
                .workspaceId(trimToNull(env.get("LOAMBASE_WORKSPACE_ID")))
                .tenantId(resolvedTenantId);

        String clientId = trimToNull(env.get("LOAMBASE_CLIENT_ID"));
        String clientSecret = trimToNull(env.get("LOAMBASE_CLIENT_SECRET"));
        if (clientId != null && clientSecret != null) {
            String tokenUrl = trimToNull(env.get("LOAMBASE_TOKEN_URL"));
            if (tokenUrl == null) {
                tokenUrl = normalizedBase + "/api/v1/iam/oauth/token";
            }
            ServicePrincipalTokenProvider.Builder spBuilder = ServicePrincipalTokenProvider.builder()
                    .tokenEndpoint(tokenUrl)
                    .clientId(clientId)
                    .clientSecret(clientSecret)
                    .tenantId(resolvedTenantId);
            String scope = trimToNull(env.get("LOAMBASE_OAUTH_SCOPE"));
            if (scope != null) {
                spBuilder.scope(scope);
            }
            builder.tokenProvider(spBuilder.build());
        } else {
            String pat = trimToNull(env.get("LOAMBASE_TOKEN"));
            if (pat != null) {
                builder.token(pat);
            }
        }
        return builder.build();
    }

    /**
     * Creates a Jackson 2 {@link ObjectMapper} configured with Java 8 date/time support and
     * Column-Level Security (CLS) masked-value resilience.
     */
    public static ObjectMapper createDefaultObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.configure(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS, false);
        mapper.addHandler(new DeserializationProblemHandler() {
            @Override
            public Object handleWeirdStringValue(
                    DeserializationContext ctxt,
                    Class<?> targetType,
                    String valueToConvert,
                    String failureMsg) throws IOException {
                if (valueToConvert == null) {
                    return NOT_HANDLED;
                }
                String trimmed = valueToConvert.trim();
                if ("***".equals(trimmed) || trimmed.startsWith("sha256:")) {
                    return null;
                }
                if (targetType == java.time.LocalDate.class) {
                    if (trimmed.isEmpty()) {
                        return null;
                    }
                    if (trimmed.length() >= 10 && trimmed.charAt(4) == '-' && trimmed.charAt(7) == '-') {
                        try {
                            return java.time.LocalDate.parse(trimmed.substring(0, 10));
                        } catch (java.time.format.DateTimeParseException ignored) {
                            return NOT_HANDLED;
                        }
                    }
                } else if (targetType == java.time.Instant.class) {
                    if (trimmed.isEmpty()) {
                        return null;
                    }
                    String iso = trimmed.indexOf(' ') == 10 ? trimmed.replace(' ', 'T') : trimmed;
                    try {
                        return java.time.OffsetDateTime.parse(iso).toInstant();
                    } catch (java.time.format.DateTimeParseException ignored1) {
                        try {
                            return java.time.LocalDateTime.parse(iso).toInstant(java.time.ZoneOffset.UTC);
                        } catch (java.time.format.DateTimeParseException ignored2) {
                            return NOT_HANDLED;
                        }
                    }
                } else if (targetType == java.time.OffsetDateTime.class) {
                    if (trimmed.isEmpty()) {
                        return null;
                    }
                    String iso = trimmed.indexOf(' ') == 10 ? trimmed.replace(' ', 'T') : trimmed;
                    try {
                        return java.time.LocalDateTime.parse(iso).atOffset(java.time.ZoneOffset.UTC);
                    } catch (java.time.format.DateTimeParseException ignored) {
                        return NOT_HANDLED;
                    }
                } else if (targetType == java.time.LocalDateTime.class) {
                    if (trimmed.isEmpty()) {
                        return null;
                    }
                    String iso = trimmed.indexOf(' ') == 10 ? trimmed.replace(' ', 'T') : trimmed;
                    try {
                        return java.time.LocalDateTime.parse(iso);
                    } catch (java.time.format.DateTimeParseException ignored1) {
                        try {
                            return java.time.OffsetDateTime.parse(iso).toLocalDateTime();
                        } catch (java.time.format.DateTimeParseException ignored2) {
                            return NOT_HANDLED;
                        }
                    }
                }
                return NOT_HANDLED;
            }
        });
        return mapper;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getWorkspaceId() {
        return workspaceId;
    }

    public String getTenantId() {
        return tenantId;
    }

    public ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    public HttpTransport getTransport() {
        return transport;
    }

    public TokenProvider getTokenProvider() {
        return tokenProvider;
    }

    public RetryConfig getRetryConfig() {
        return retryConfig;
    }

    public RequestObserver getRequestObserver() {
        return requestObserver;
    }

    public Supplier<String> getTraceparentProvider() {
        return traceparentProvider;
    }

    /**
     * Creates a typed {@link ObjectSet} for querying an Ontology ObjectType.
     */
    public <T> ObjectSet<T> objectSet(String objectName, Class<T> recordType) {
        return new ObjectSet<T>(this, objectName, recordType);
    }

    /**
     * Creates an untyped {@link ObjectSet} backed by {@code Map<String, Object>} records.
     */
    @SuppressWarnings("unchecked")
    public ObjectSet<Map<String, Object>> rawObjectSet(String objectName) {
        return new ObjectSet<Map<String, Object>>(this, objectName, (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    public ActionClient actions() {
        return actionClient;
    }

    public MetricClient metrics() {
        return metricClient;
    }

    public FunctionClient functions() {
        return functionClient;
    }

    public TimeSeriesClient timeSeries() {
        return timeSeriesClient;
    }

    public DecisionClient decision() {
        return decisionClient;
    }

    public WorkflowClient workflow() {
        return workflowClient;
    }

    public MediaClient media() {
        return mediaClient;
    }

    public PermissionsClient permissions() {
        return permissionsClient;
    }

    /**
     * Converts a numeric value between two ValueTypes of the same physical dimension via
     * {@code POST /api/v1/ontology/value-types:convert-unit}.
     */
    public UnitConversionResult convertUnit(String fromValueType, String toValueType, double value) {
        if (fromValueType == null || fromValueType.trim().isEmpty()) {
            throw new IllegalArgumentException("fromValueType must not be null or empty");
        }
        if (toValueType == null || toValueType.trim().isEmpty()) {
            throw new IllegalArgumentException("toValueType must not be null or empty");
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("fromValueType", fromValueType.trim());
        body.put("toValueType", toValueType.trim());
        body.put("value", Double.valueOf(value));
        JsonNode data = postJson("/api/v1/ontology/value-types:convert-unit", body);
        return objectMapper.convertValue(data, UnitConversionResult.class);
    }

    /**
     * Executes multiple named ontology queries in a single batch request via
     * {@code POST /api/v1/ontology/query:batch} with {@code failFast=false}.
     */
    public Map<String, Object> batchQuery(Map<String, Map<String, Object>> queries) {
        return batchQuery(queries, false);
    }

    /**
     * Executes multiple named ontology queries in a single batch request via
     * {@code POST /api/v1/ontology/query:batch}.
     */
    public Map<String, Object> batchQuery(Map<String, Map<String, Object>> queries, boolean failFast) {
        if (queries == null || queries.isEmpty()) {
            throw new IllegalArgumentException("queries must not be null or empty");
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("queries", queries);
        body.put("failFast", Boolean.valueOf(failFast));
        JsonNode data = postJson("/api/v1/ontology/query:batch", body);
        if (data == null || data.isNull() || !data.isObject()) {
            return Collections.<String, Object>emptyMap();
        }
        return objectMapper.convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    /**
     * Computes multi-dimensional facet counts for an Ontology ObjectType via
     * {@code POST /api/v1/ontology/query:facets}.
     */
    public Map<String, Object> facets(String objectName, Map<String, Object> body) {
        if (objectName == null || objectName.trim().isEmpty()) {
            throw new IllegalArgumentException("objectName must not be null or empty");
        }
        Map<String, Object> payload = body != null
                ? new LinkedHashMap<String, Object>(body)
                : new LinkedHashMap<String, Object>();
        payload.put("objectName", objectName.trim());
        JsonNode data = postJson("/api/v1/ontology/query:facets", payload);
        if (data == null || data.isNull() || !data.isObject()) {
            return Collections.<String, Object>emptyMap();
        }
        return objectMapper.convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    /**
     * Explains the execution plan of an ontology query specification via
     * {@code POST /api/v1/ontology/query/explain}.
     */
    public Map<String, Object> explain(Map<String, Object> querySpec) {
        Map<String, Object> payload = querySpec != null
                ? querySpec
                : Collections.<String, Object>emptyMap();
        JsonNode data = postJson("/api/v1/ontology/query/explain", payload);
        if (data == null || data.isNull() || !data.isObject()) {
            return Collections.<String, Object>emptyMap();
        }
        return objectMapper.convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    /**
     * Lists system and workspace ValueTypes via {@code GET /api/v1/ontology/value-types}.
     */
    public List<ValueTypeMeta> listValueTypes() {
        JsonNode data = getJson("/api/v1/ontology/value-types");
        List<ValueTypeMeta> result = new ArrayList<ValueTypeMeta>();
        if (data != null && data.isArray()) {
            for (JsonNode node : data) {
                result.add(objectMapper.convertValue(node, ValueTypeMeta.class));
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Fetches the workspace ontology schema via {@code GET /api/v1/ontology/sdk/schema} (with automatic
     * 404 fallback to {@code GET /api/v1/ontology/object-types/schemas?includeComputed=true&includeActions=true}
     * + {@code GET /api/v1/ontology/functions}, and legacy {@code GET /api/v1/ontology/schema}).
     */
    public Map<String, Object> getSchema() {
        JsonNode data = fetchSdkSchema();
        if (data == null || data.isNull()) {
            return Collections.emptyMap();
        }
        if (data.isArray()) {
            Map<String, Object> wrapped = new LinkedHashMap<String, Object>();
            wrapped.put("objectTypes", objectMapper.convertValue(data, new TypeReference<List<Object>>() {}));
            return wrapped;
        }
        return objectMapper.convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    /**
     * Fetches the live workspace ontology schema and compares its canonical SHA-256 fingerprint against
     * {@code expectedFingerprint} (typically {@code OntologyClient.SCHEMA_FINGERPRINT}).
     */
    public SchemaVerificationResult verifySchema(String expectedFingerprint) {
        if (expectedFingerprint == null || expectedFingerprint.trim().isEmpty()) {
            throw new IllegalArgumentException("expectedFingerprint must not be null or empty");
        }
        String expected = expectedFingerprint.trim().toLowerCase(Locale.ROOT);
        JsonNode schema = fetchSdkSchema();
        String actual = computeSchemaFingerprint(schema);
        boolean matched = expected.equals(actual);
        String message = matched
                ? "Schema fingerprint matched (" + actual + ")"
                : "Schema drift detected: expected=" + expected + ", actual=" + actual
                        + ". Regenerate Java OSDK to synchronize with the live ontology schema.";
        return new SchemaVerificationResult(matched, expected, actual, message);
    }

    private JsonNode fetchSdkSchema() {
        try {
            return getJson("/api/v1/ontology/sdk/schema");
        } catch (LoambaseException e) {
            if (!isSchemaFallbackStatus(e)) {
                throw e;
            }
        }

        JsonNode rawSchemas;
        try {
            rawSchemas = getJson("/api/v1/ontology/object-types/schemas?includeComputed=true&includeActions=true");
        } catch (LoambaseException e) {
            if (isSchemaFallbackStatus(e)) {
                return getJson("/api/v1/ontology/schema");
            }
            throw e;
        }

        ObjectNode combined = objectMapper.createObjectNode();
        ArrayNode objectTypes = objectMapper.createArrayNode();
        ArrayNode functions = null;

        if (rawSchemas != null && rawSchemas.isArray()) {
            objectTypes.addAll((ArrayNode) rawSchemas);
        } else if (rawSchemas != null && rawSchemas.isObject()) {
            JsonNode list = null;
            if (rawSchemas.has("objectTypes") && rawSchemas.get("objectTypes").isArray()) {
                list = rawSchemas.get("objectTypes");
            } else if (rawSchemas.has("objects") && rawSchemas.get("objects").isArray()) {
                list = rawSchemas.get("objects");
            } else if (rawSchemas.has("records") && rawSchemas.get("records").isArray()) {
                list = rawSchemas.get("records");
            }
            if (list != null) {
                for (JsonNode item : list) {
                    if (item != null && item.isObject()) {
                        objectTypes.add(item);
                    }
                }
            }
            if (rawSchemas.has("workspaceId") && !rawSchemas.get("workspaceId").isNull()) {
                combined.set("workspaceId", rawSchemas.get("workspaceId"));
            }
            if (rawSchemas.has("functions") && rawSchemas.get("functions").isArray()) {
                functions = objectMapper.createArrayNode();
                for (JsonNode fn : rawSchemas.get("functions")) {
                    if (fn != null && fn.isObject()) {
                        functions.add(fn);
                    }
                }
            }
        }
        combined.set("objectTypes", objectTypes);

        if (functions == null) {
            functions = objectMapper.createArrayNode();
            try {
                JsonNode rawFns = getJson("/api/v1/ontology/functions?current=1&size=200");
                JsonNode fnList = null;
                if (rawFns != null && rawFns.isArray()) {
                    fnList = rawFns;
                } else if (rawFns != null && rawFns.isObject()
                        && rawFns.has("records") && rawFns.get("records").isArray()) {
                    fnList = rawFns.get("records");
                }
                if (fnList != null) {
                    for (JsonNode fn : fnList) {
                        if (fn == null || !fn.isObject()) {
                            continue;
                        }
                        String status = textOrEmpty(fn, "status").toUpperCase(Locale.ROOT);
                        if ("DELETED".equals(status) || "DISABLED".equals(status)) {
                            continue;
                        }
                        functions.add(fn);
                    }
                }
            } catch (LoambaseException e) {
                if (!isSchemaFallbackStatus(e)) {
                    throw e;
                }
            }
        }
        combined.set("functions", functions);
        return combined;
    }

    private static boolean isSchemaFallbackStatus(LoambaseException e) {
        return e.isNotFound() || e.getStatusCode() == 405;
    }

    /**
     * Computes a deterministic 12-character lowercase hex SHA-256 fingerprint of an Ontology schema JSON
     * payload using the canonical OSDK schema fingerprint rules.
     */
    public static String computeSchemaFingerprint(JsonNode schema) {
        JsonNode objectTypesNode = null;
        JsonNode functionsNode = null;
        if (schema != null) {
            if (schema.isArray()) {
                objectTypesNode = schema;
            } else if (schema.isObject()) {
                if (schema.has("objectTypes") && schema.get("objectTypes").isArray()) {
                    objectTypesNode = schema.get("objectTypes");
                } else if (schema.has("objects") && schema.get("objects").isArray()) {
                    objectTypesNode = schema.get("objects");
                } else if (schema.has("records") && schema.get("records").isArray()) {
                    objectTypesNode = schema.get("records");
                }
                if (schema.has("functions") && schema.get("functions").isArray()) {
                    functionsNode = schema.get("functions");
                }
            }
        }

        List<Map<String, Object>> objects = new ArrayList<Map<String, Object>>();
        if (objectTypesNode != null && objectTypesNode.isArray()) {
            for (JsonNode ot : objectTypesNode) {
                if (ot == null || !ot.isObject()) {
                    continue;
                }
                String name = firstNonEmptyText(ot, "name", "objectName", "apiName", "id");
                if (name.isEmpty()) {
                    continue;
                }
                String pk = firstNonEmptyText(ot, "primaryKeyProperty", "primaryKey");

                List<String> props = new ArrayList<String>();
                JsonNode propsNode = ot.get("properties");
                if (propsNode != null && propsNode.isArray()) {
                    for (JsonNode p : propsNode) {
                        if (p == null || !p.isObject()) {
                            continue;
                        }
                        String apiName = firstNonEmptyText(p, "propertyApiName", "apiName");
                        if (pk.isEmpty() && p.has("primaryKey") && p.get("primaryKey").isBoolean()
                                && p.get("primaryKey").asBoolean() && !apiName.isEmpty()) {
                            pk = apiName;
                        }
                        String dt = textOrDefault(p, "dataType", "STRING").toUpperCase(Locale.ROOT);
                        String vt = firstNonEmptyText(p, "valueTypeRef", "valueTypeName");
                        boolean readOnly = (p.has("writable") && p.get("writable").isBoolean() && !p.get("writable").asBoolean())
                                || "DERIVED".equalsIgnoreCase(textOrEmpty(p, "propertyKind"));
                        String writable = readOnly ? "ro" : "rw";
                        props.add(apiName + ":" + dt + ":" + vt + ":" + writable);
                    }
                }
                Collections.sort(props);

                List<String> links = new ArrayList<String>();
                JsonNode linksNode = ot.get("links");
                if (linksNode != null && linksNode.isArray()) {
                    for (JsonNode l : linksNode) {
                        if (l == null || !l.isObject()) {
                            continue;
                        }
                        String linkName = firstNonEmptyText(l, "linkName", "apiName");
                        String target = firstNonEmptyText(l, "targetObjectName", "relatedObjectName");
                        links.add(linkName + "->" + target);
                    }
                }
                Collections.sort(links);

                List<String> metrics = new ArrayList<String>();
                JsonNode metricsNode = ot.get("metrics");
                if (metricsNode != null && metricsNode.isArray()) {
                    for (JsonNode m : metricsNode) {
                        if (m == null || !m.isObject()) {
                            continue;
                        }
                        String mName = firstNonEmptyText(m, "metricApiName", "apiName");
                        String mType = textOrDefault(m, "metricType", "BASE").toUpperCase(Locale.ROOT);
                        metrics.add(mName + ":" + mType);
                    }
                }
                Collections.sort(metrics);

                List<String> actions = new ArrayList<String>();
                JsonNode actionsNode = ot.get("actions");
                if (actionsNode != null && actionsNode.isArray()) {
                    for (JsonNode a : actionsNode) {
                        if (a == null || !a.isObject()) {
                            continue;
                        }
                        String aName = firstNonEmptyText(a, "apiName", "name");
                        String binding = firstNonEmptyText(a, "bindingType", "bindingMode");
                        if (binding.isEmpty()) {
                            binding = "SINGLE_INSTANCE";
                        } else {
                            binding = binding.toUpperCase(Locale.ROOT);
                        }
                        actions.add(aName + ":" + binding);
                    }
                }
                Collections.sort(actions);

                Map<String, Object> objMap = new LinkedHashMap<String, Object>();
                objMap.put("name", name);
                objMap.put("pk", pk);
                objMap.put("props", props);
                objMap.put("links", links);
                objMap.put("metrics", metrics);
                objMap.put("actions", actions);
                objects.add(objMap);
            }
        }
        Collections.sort(objects, new Comparator<Map<String, Object>>() {
            @Override
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return String.valueOf(a.get("name")).compareTo(String.valueOf(b.get("name")));
            }
        });

        List<String> functions = new ArrayList<String>();
        if (functionsNode != null && functionsNode.isArray()) {
            for (JsonNode f : functionsNode) {
                if (f == null || !f.isObject()) {
                    continue;
                }
                String apiName = firstNonEmptyText(f, "apiName", "name");
                String scope = textOrDefault(f, "scopeType", "GLOBAL").toUpperCase(Locale.ROOT);
                String target = textOrEmpty(f, "targetObjectName");
                functions.add(apiName + ":" + scope + ":" + target);
            }
        }
        Collections.sort(functions);

        Map<String, Object> canonicalRoot = new LinkedHashMap<String, Object>();
        canonicalRoot.put("objects", objects);
        canonicalRoot.put("functions", functions);

        try {
            String canonical = FINGERPRINT_MAPPER.writeValueAsString(canonicalRoot);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            char[] hex = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                int v = hash[i] & 0xFF;
                hex[i * 2] = HEX_LOWER[v >>> 4];
                hex[i * 2 + 1] = HEX_LOWER[v & 0x0F];
            }
            return new String(hex, 0, 12);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to serialize canonical ontology schema", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 digest algorithm not available", e);
        }
    }

    /**
     * Performs an authenticated {@code GET} request and unwraps the standard LoamBase response envelope.
     */
    public JsonNode getJson(String path) {
        return executeJson("GET", path, null, null);
    }

    /**
     * Performs an authenticated {@code GET} request with additional per-request headers.
     */
    public JsonNode getJson(String path, Map<String, String> perRequestHeaders) {
        return executeJson("GET", path, null, perRequestHeaders);
    }

    /**
     * Performs an authenticated {@code POST} request with a JSON payload and unwraps the standard response envelope.
     */
    public JsonNode postJson(String path, Object payload) {
        return executeJson("POST", path, payload, null);
    }

    /**
     * Performs an authenticated {@code POST} request with additional per-request headers.
     */
    public JsonNode postJson(String path, Object payload, Map<String, String> perRequestHeaders) {
        return executeJson("POST", path, payload, perRequestHeaders);
    }

    /**
     * Performs an authenticated {@code PUT} request with a JSON payload and unwraps the standard response envelope.
     */
    public JsonNode putJson(String path, Object payload) {
        return executeJson("PUT", path, payload, null);
    }

    /**
     * Performs an authenticated {@code PUT} request with additional per-request headers.
     */
    public JsonNode putJson(String path, Object payload, Map<String, String> perRequestHeaders) {
        return executeJson("PUT", path, payload, perRequestHeaders);
    }

    /**
     * Performs an authenticated {@code DELETE} request without a body and unwraps the standard response envelope.
     */
    public JsonNode deleteJson(String path) {
        return executeJson("DELETE", path, null, null);
    }

    /**
     * Performs an authenticated {@code DELETE} request with an optional JSON payload.
     */
    public JsonNode deleteJson(String path, Object payload) {
        return executeJson("DELETE", path, payload, null);
    }

    /**
     * Performs an authenticated {@code DELETE} request with an optional JSON payload and per-request headers.
     */
    public JsonNode deleteJson(String path, Object payload, Map<String, String> perRequestHeaders) {
        return executeJson("DELETE", path, payload, perRequestHeaders);
    }

    private JsonNode executeJson(String method, String path, Object payload, Map<String, String> perRequestHeaders) {
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        String url = baseUrl + normalizedPath;

        String body;
        try {
            body = payload != null ? objectMapper.writeValueAsString(payload) : null;
        } catch (IOException e) {
            if (requestObserver != null) {
                requestObserver.onError(method, normalizedPath, e, 0L);
            }
            throw new LoambaseException(
                    "Failed to serialize request payload for " + method + " " + normalizedPath + ": " + e.getMessage(),
                    0,
                    "SERIALIZATION_ERROR",
                    e);
        }

        boolean safeToRetry = isSafeToRetry(method, normalizedPath, perRequestHeaders);
        int maxAttempts = safeToRetry ? (1 + retryConfig.getMaxRetries()) : 1;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            Map<String, String> headers = buildHeaders(payload != null, perRequestHeaders);
            if (requestObserver != null) {
                requestObserver.onRequest(
                        method,
                        normalizedPath,
                        Collections.unmodifiableMap(new LinkedHashMap<String, String>(headers)));
            }
            long startNanos = System.nanoTime();
            try {
                LOGGER.debug("LoamBase OSDK {} {} (attempt {}/{})", method, url, Integer.valueOf(attempt), Integer.valueOf(maxAttempts));
                HttpResponse response = transport.execute(method, url, headers, body);
                long durationMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                if (requestObserver != null) {
                    requestObserver.onResponse(
                            method,
                            normalizedPath,
                            response.getStatusCode(),
                            durationMs,
                            response.getFirstHeader("X-Trace-Id"));
                }

                if (isRetryableStatus(response.getStatusCode()) && attempt < maxAttempts) {
                    Long retryAfterMs = response.getStatusCode() == 429
                            ? RetryConfig.parseRetryAfterMs(response.getFirstHeader("Retry-After"))
                            : null;
                    long delayMs = retryConfig.computeDelayMs(attempt, retryAfterMs);
                    sleepBackoff(delayMs, method, normalizedPath);
                    continue;
                }

                try {
                    return handleResponse(response);
                } catch (LoambaseException e) {
                    if (requestObserver != null) {
                        requestObserver.onError(method, normalizedPath, e, durationMs);
                    }
                    throw e;
                }
            } catch (LoambaseException e) {
                throw e;
            } catch (IOException e) {
                long durationMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
                if (requestObserver != null) {
                    requestObserver.onError(method, normalizedPath, e, durationMs);
                }
                if (attempt < maxAttempts) {
                    long delayMs = retryConfig.computeDelayMs(attempt, null);
                    sleepBackoff(delayMs, method, normalizedPath);
                    continue;
                }
                throw new LoambaseException(
                        "I/O failure calling " + method + " " + normalizedPath + ": " + e.getMessage(),
                        0,
                        "IO_ERROR",
                        e);
            }
        }
        throw new IllegalStateException("Retry loop terminated unexpectedly for " + method + " " + normalizedPath);
    }

    private static boolean isRetryableStatus(int statusCode) {
        return statusCode == 429 || statusCode == 502 || statusCode == 503 || statusCode == 504;
    }

    static boolean isSafeToRetry(String method, String normalizedPath, Map<String, String> perRequestHeaders) {
        if ("GET".equalsIgnoreCase(method)) {
            return true;
        }
        if (hasNonEmptyHeaderIgnoreCase(perRequestHeaders, "Idempotency-Key")) {
            return true;
        }
        if ("POST".equalsIgnoreCase(method) && normalizedPath != null) {
            int queryIdx = normalizedPath.indexOf('?');
            String cleanPath = queryIdx >= 0 ? normalizedPath.substring(0, queryIdx) : normalizedPath;
            return cleanPath.endsWith("/query")
                    || cleanPath.endsWith(":query")
                    || cleanPath.endsWith("/query:batch")
                    || cleanPath.endsWith("/query:facets")
                    || cleanPath.endsWith(":evaluate")
                    || cleanPath.endsWith(":evaluate-batch")
                    || cleanPath.endsWith("/explain")
                    || cleanPath.endsWith("/dashboard/query")
                    || cleanPath.endsWith("/slices")
                    || cleanPath.endsWith(":convert-unit");
        }
        return false;
    }

    private static void sleepBackoff(long delayMs, String method, String normalizedPath) {
        if (delayMs <= 0L) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new LoambaseException(
                    "Interrupted while waiting to retry " + method + " " + normalizedPath,
                    0,
                    "RETRY_INTERRUPTED",
                    ie);
        }
    }

    private Map<String, String> buildHeaders(boolean hasBody, Map<String, String> perRequestHeaders) {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Accept", "application/json");
        if (hasBody) {
            headers.put("Content-Type", "application/json; charset=UTF-8");
        }
        if (tokenProvider != null) {
            String token = tokenProvider.getToken();
            if (token != null && !token.trim().isEmpty()) {
                headers.put("Authorization", "Bearer " + token.trim());
            }
        }
        if (workspaceId != null) {
            headers.put("X-Workspace-Id", workspaceId);
        }
        if (tenantId != null) {
            headers.put("X-Tenant-Id", tenantId);
        }
        headers.putAll(extraHeaders);
        if (traceparentProvider != null && !hasNonEmptyHeaderIgnoreCase(headers, "traceparent")) {
            String tp = trimToNull(traceparentProvider.get());
            if (tp != null) {
                headers.put("traceparent", tp);
            }
        }
        if (perRequestHeaders != null) {
            headers.putAll(perRequestHeaders);
        }
        return headers;
    }

    private static boolean hasNonEmptyHeaderIgnoreCase(Map<String, String> headers, String name) {
        if (headers == null || name == null) {
            return false;
        }
        String target = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null
                    && entry.getKey().toLowerCase(Locale.ROOT).equals(target)
                    && entry.getValue() != null
                    && !entry.getValue().trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static String textOrEmpty(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return "";
        }
        return node.get(field).asText("").trim();
    }

    private static String textOrDefault(JsonNode node, String field, String defaultValue) {
        String val = textOrEmpty(node, field);
        return val.isEmpty() ? defaultValue : val;
    }

    private static String firstNonEmptyText(JsonNode node, String... fields) {
        for (String field : fields) {
            String val = textOrEmpty(node, field);
            if (!val.isEmpty()) {
                return val;
            }
        }
        return "";
    }

    private JsonNode handleResponse(HttpResponse response) throws IOException {
        String rawBody = response.getBody();
        JsonNode root = null;
        if (rawBody != null && !rawBody.trim().isEmpty()) {
            try {
                root = objectMapper.readTree(rawBody);
            } catch (IOException ignored) {
                root = null;
            }
        }

        if (!response.isSuccessful()) {
            throw parseError(response.getStatusCode(), root, rawBody, response.getFirstHeader("X-Trace-Id"));
        }

        if (root == null) {
            return objectMapper.createObjectNode();
        }

        if (root.isObject() && root.has("code")) {
            JsonNode codeNode = root.get("code");
            boolean okCode = false;
            if (codeNode.isNull()) {
                okCode = true;
            } else if (codeNode.isNumber()) {
                int codeInt = codeNode.asInt();
                okCode = (codeInt == 0 || codeInt == 200);
            } else if (codeNode.isTextual()) {
                String codeStr = codeNode.asText();
                okCode = "0".equals(codeStr) || "200".equals(codeStr) || "OK".equalsIgnoreCase(codeStr);
            }

            if (!okCode) {
                throw parseError(response.getStatusCode(), root, rawBody, response.getFirstHeader("X-Trace-Id"));
            }
            if (root.has("data")) {
                return root.get("data");
            }
        }

        if (root.isObject() && root.has("data") && !root.has("records") && !root.has("results") && !root.has("series")) {
            return root.get("data");
        }
        return root;
    }

    private LoambaseException parseError(int statusCode, JsonNode root, String rawBody, String headerTraceId) {
        String errorCode = null;
        String message = null;
        String traceId = headerTraceId;
        Map<String, Object> details = null;
        List<Object> detailItems = null;

        if (root != null && root.isObject()) {
            JsonNode errNode = root.get("error");
            boolean hasErrObj = errNode != null && errNode.isObject();

            if (hasErrObj && errNode.has("code") && !errNode.get("code").isNull()) {
                String nestedCode = trimToNull(errNode.get("code").asText());
                if (nestedCode != null) {
                    errorCode = nestedCode;
                }
            }
            if (errorCode == null && root.has("code") && !root.get("code").isNull()) {
                errorCode = trimToNull(root.get("code").asText());
            }

            if (hasErrObj && errNode.has("message") && !errNode.get("message").isNull()) {
                String nestedMsg = trimToNull(errNode.get("message").asText());
                if (nestedMsg != null) {
                    message = nestedMsg;
                }
            }
            if (message == null && root.has("message") && !root.get("message").isNull()) {
                message = trimToNull(root.get("message").asText());
            }
            if (message == null && errNode != null && errNode.isTextual()) {
                message = trimToNull(errNode.asText());
            }

            if (root.has("traceId") && !root.get("traceId").isNull()) {
                traceId = root.get("traceId").asText();
            } else if (root.has("trace_id") && !root.get("trace_id").isNull()) {
                traceId = root.get("trace_id").asText();
            } else if (hasErrObj && errNode.has("traceId") && !errNode.get("traceId").isNull()) {
                traceId = errNode.get("traceId").asText();
            } else if (hasErrObj && errNode.has("trace_id") && !errNode.get("trace_id").isNull()) {
                traceId = errNode.get("trace_id").asText();
            }

            JsonNode detailsNode = null;
            if (hasErrObj && errNode.has("details") && !errNode.get("details").isNull()) {
                detailsNode = errNode.get("details");
            } else if (root.has("details") && !root.get("details").isNull()) {
                detailsNode = root.get("details");
            }
            if (detailsNode != null) {
                try {
                    if (detailsNode.isObject()) {
                        details = objectMapper.convertValue(detailsNode, new TypeReference<Map<String, Object>>() {});
                    } else if (detailsNode.isArray()) {
                        detailItems = objectMapper.convertValue(detailsNode, new TypeReference<List<Object>>() {});
                        details = Collections.<String, Object>singletonMap("items", detailItems);
                    } else if (detailsNode.isValueNode()) {
                        details = Collections.<String, Object>singletonMap(
                                "value",
                                objectMapper.convertValue(detailsNode, Object.class));
                    }
                } catch (IllegalArgumentException ignored) {
                    // Never fail error construction if details has an unexpected shape
                }
            }
        }

        if (message == null || message.trim().isEmpty()) {
            message = (rawBody != null && !rawBody.trim().isEmpty())
                    ? rawBody.substring(0, Math.min(rawBody.length(), 400))
                    : "HTTP " + statusCode;
        }
        if (errorCode == null) {
            errorCode = "HTTP_" + statusCode;
        }
        return new LoambaseException(message, statusCode, errorCode, traceId, details, detailItems, rawBody, null);
    }

    public static String urlEncodeSegment(String segment) {
        try {
            return URLEncoder.encode(segment, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 encoding not available", e);
        }
    }

    public static String urlEncodeQueryParam(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 encoding not available", e);
        }
    }

    public static String buildQueryString(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> entry : params.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            String value = String.valueOf(entry.getValue());
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(urlEncodeQueryParam(entry.getKey()))
                    .append('=')
                    .append(urlEncodeQueryParam(value));
        }
        return sb.toString();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static final class Builder {
        private String baseUrl;
        private TokenProvider tokenProvider;
        private String workspaceId;
        private String tenantId;
        private HttpTransport transport;
        private int connectTimeoutMs = HttpUrlConnectionTransport.DEFAULT_CONNECT_TIMEOUT_MS;
        private int readTimeoutMs = HttpUrlConnectionTransport.DEFAULT_READ_TIMEOUT_MS;
        private ObjectMapper objectMapper;
        private final Map<String, String> extraHeaders = new LinkedHashMap<String, String>();
        private RetryConfig retryConfig;
        private RequestObserver requestObserver;
        private Supplier<String> traceparentProvider;

        public Builder baseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
            return this;
        }

        public Builder token(String patToken) {
            this.tokenProvider = (patToken == null || patToken.trim().isEmpty())
                    ? null
                    : new PatTokenProvider(patToken);
            return this;
        }

        public Builder tokenProvider(TokenProvider tokenProvider) {
            this.tokenProvider = tokenProvider;
            return this;
        }

        public Builder workspaceId(String workspaceId) {
            this.workspaceId = workspaceId;
            return this;
        }

        public Builder tenantId(String tenantId) {
            this.tenantId = tenantId;
            return this;
        }

        public Builder transport(HttpTransport transport) {
            this.transport = transport;
            return this;
        }

        public Builder connectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
            return this;
        }

        public Builder readTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
            return this;
        }

        public Builder objectMapper(ObjectMapper objectMapper) {
            this.objectMapper = objectMapper;
            return this;
        }

        public Builder extraHeader(String name, String value) {
            if (name != null && value != null) {
                this.extraHeaders.put(name, value);
            }
            return this;
        }

        public Builder retryConfig(RetryConfig retryConfig) {
            this.retryConfig = retryConfig;
            return this;
        }

        public Builder requestObserver(RequestObserver requestObserver) {
            this.requestObserver = requestObserver;
            return this;
        }

        public Builder traceparentProvider(Supplier<String> traceparentProvider) {
            this.traceparentProvider = traceparentProvider;
            return this;
        }

        public LoambaseClient build() {
            return new LoambaseClient(this);
        }
    }
}
