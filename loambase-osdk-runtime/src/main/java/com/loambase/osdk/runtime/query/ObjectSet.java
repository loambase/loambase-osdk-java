package com.loambase.osdk.runtime.query;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.mutation.BatchWriteItem;
import com.loambase.osdk.runtime.mutation.BatchWriteItemResult;
import com.loambase.osdk.runtime.mutation.BatchWriteMode;
import com.loambase.osdk.runtime.mutation.BatchWriteRequest;
import com.loambase.osdk.runtime.mutation.BatchWriteResult;
import com.loambase.osdk.runtime.mutation.DeleteOptions;
import com.loambase.osdk.runtime.mutation.MutationResult;
import com.loambase.osdk.runtime.mutation.MutationSnapshotHelper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Immutable, fluent query builder over an Ontology ObjectType backed by {@code POST /api/v1/ontology/query}.
 *
 * <p>Every builder method returns a new {@code ObjectSet<T>} instance so base object sets may be
 * shared safely across threads and requests.</p>
 *
 * @param <T> target Java record / POJO type (or {@code Map<String, Object>} for untyped access)
 */
public final class ObjectSet<T> {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int FETCH_ALL_PAGE_SIZE = 200;
    private static final int MAX_FETCH_ALL_PAGES = 1000;

    private final LoambaseClient client;
    private final String objectName;
    private final Class<T> recordType;
    private final List<FilterExpr> filters;
    private final List<SortSpec> sorts;
    private final List<String> selectedFields;
    private final Integer limit;
    private final Integer offset;
    private final String primaryKeyValue;
    private final boolean emptyShortCircuit;

    public ObjectSet(LoambaseClient client, String objectName, Class<T> recordType) {
        this(
                client,
                objectName,
                recordType,
                Collections.<FilterExpr>emptyList(),
                Collections.<SortSpec>emptyList(),
                Collections.<String>emptyList(),
                null,
                null,
                null,
                false);
    }

    /**
     * Creates a short-circuited empty {@code ObjectSet<T>} whose query operations return empty results
     * without issuing network calls.
     */
    public static <T> ObjectSet<T> empty(LoambaseClient client, String objectName, Class<T> recordType) {
        return new ObjectSet<T>(
                client,
                objectName,
                recordType,
                Collections.<FilterExpr>emptyList(),
                Collections.<SortSpec>emptyList(),
                Collections.<String>emptyList(),
                null,
                null,
                null,
                true);
    }

    private ObjectSet(
            LoambaseClient client,
            String objectName,
            Class<T> recordType,
            List<FilterExpr> filters,
            List<SortSpec> sorts,
            List<String> selectedFields,
            Integer limit,
            Integer offset,
            String primaryKeyValue,
            boolean emptyShortCircuit) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        if (objectName == null || objectName.trim().isEmpty()) {
            throw new IllegalArgumentException("objectName must not be null or empty");
        }
        if (recordType == null) {
            throw new IllegalArgumentException("recordType must not be null");
        }
        this.client = client;
        this.objectName = objectName;
        this.recordType = recordType;
        this.filters = Collections.unmodifiableList(new ArrayList<FilterExpr>(filters));
        this.sorts = Collections.unmodifiableList(new ArrayList<SortSpec>(sorts));
        this.selectedFields = Collections.unmodifiableList(new ArrayList<String>(selectedFields));
        this.limit = limit;
        this.offset = offset;
        this.primaryKeyValue = primaryKeyValue;
        this.emptyShortCircuit = emptyShortCircuit;
    }

    public String getObjectName() {
        return objectName;
    }

    public Class<T> getRecordType() {
        return recordType;
    }

    public ObjectSet<T> where(FilterExpr filter) {
        if (filter == null) {
            return this;
        }
        List<FilterExpr> next = new ArrayList<FilterExpr>(this.filters);
        next.add(filter);
        return new ObjectSet<T>(client, objectName, recordType, next, sorts, selectedFields, limit, offset, primaryKeyValue, emptyShortCircuit);
    }

    public ObjectSet<T> orderBy(SortSpec... sortSpecs) {
        if (sortSpecs == null || sortSpecs.length == 0) {
            return this;
        }
        List<SortSpec> next = new ArrayList<SortSpec>(this.sorts);
        for (SortSpec spec : sortSpecs) {
            if (spec != null) {
                next.add(spec);
            }
        }
        return new ObjectSet<T>(client, objectName, recordType, filters, next, selectedFields, limit, offset, primaryKeyValue, emptyShortCircuit);
    }

    public ObjectSet<T> orderByAsc(String propertyApiName) {
        return orderBy(SortSpec.asc(propertyApiName));
    }

    public ObjectSet<T> orderByDesc(String propertyApiName) {
        return orderBy(SortSpec.desc(propertyApiName));
    }

    public ObjectSet<T> select(String... fields) {
        if (fields == null || fields.length == 0) {
            return this;
        }
        return select(Arrays.asList(fields));
    }

    public ObjectSet<T> select(Collection<String> fields) {
        if (fields == null || fields.isEmpty()) {
            return this;
        }
        List<String> next = new ArrayList<String>(this.selectedFields);
        for (String field : fields) {
            if (field != null && !field.trim().isEmpty()) {
                next.add(field.trim());
            }
        }
        return new ObjectSet<T>(client, objectName, recordType, filters, sorts, next, limit, offset, primaryKeyValue, emptyShortCircuit);
    }

    public ObjectSet<T> limit(int limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("limit must be >= 0");
        }
        return new ObjectSet<T>(client, objectName, recordType, filters, sorts, selectedFields, limit, offset, primaryKeyValue, emptyShortCircuit);
    }

    public ObjectSet<T> offset(int offset) {
        if (offset < 0) {
            throw new IllegalArgumentException("offset must be >= 0");
        }
        return new ObjectSet<T>(client, objectName, recordType, filters, sorts, selectedFields, limit, offset, primaryKeyValue, emptyShortCircuit);
    }

    public ObjectSet<T> primaryKey(String primaryKeyValue) {
        return new ObjectSet<T>(client, objectName, recordType, filters, sorts, selectedFields, limit, offset, primaryKeyValue, emptyShortCircuit);
    }

    /**
     * Fetches a single page using the configured {@code limit} and {@code offset}.
     */
    public PageResult<T> fetchPage() {
        int pageSize = limit != null ? limit : DEFAULT_PAGE_SIZE;
        int current = (offset != null && pageSize > 0) ? (offset / pageSize) + 1 : 1;
        return fetchPage(current, pageSize);
    }

    /**
     * Fetches an explicit 1-indexed page of size {@code size}.
     */
    public PageResult<T> fetchPage(int current, int size) {
        if (emptyShortCircuit) {
            return new PageResult<T>(
                    Collections.<T>emptyList(),
                    Long.valueOf(0L),
                    true,
                    Boolean.FALSE,
                    null,
                    current,
                    size,
                    Collections.<String, String>emptyMap(),
                    Collections.<String>emptyList());
        }
        Map<String, Object> body = buildBaseQueryBody();
        Map<String, Object> page = new LinkedHashMap<String, Object>();
        page.put("current", current);
        page.put("size", size);
        body.put("page", page);

        JsonNode data = client.postJson("/api/v1/ontology/query", body);
        return parsePageResult(data, recordType, current, size);
    }

    /**
     * Fetches all matching records across pages (respecting {@code limit} if set).
     */
    public List<T> fetchAll() {
        if (emptyShortCircuit) {
            return Collections.emptyList();
        }
        int pageSize = (limit != null && limit > 0) ? Math.min(limit, FETCH_ALL_PAGE_SIZE) : FETCH_ALL_PAGE_SIZE;
        int startPage = (offset != null && pageSize > 0) ? (offset / pageSize) + 1 : 1;
        List<T> all = new ArrayList<T>();
        int current = startPage;

        for (int i = 0; i < MAX_FETCH_ALL_PAGES; i++) {
            PageResult<T> page = fetchPage(current, pageSize);
            List<T> batch = page.getRecords();
            if (batch.isEmpty()) {
                break;
            }
            for (T item : batch) {
                all.add(item);
                if (limit != null && limit > 0 && all.size() >= limit) {
                    return Collections.unmodifiableList(all);
                }
            }
            if (Boolean.FALSE.equals(page.getHasMore()) || batch.size() < pageSize) {
                break;
            }
            if (page.hasExactTotal() && ((long) current * pageSize) >= page.getTotal()) {
                break;
            }
            current++;
        }
        return Collections.unmodifiableList(all);
    }

    /**
     * Lazily iterates over matching records page-by-page using the default page size (200).
     */
    public Iterable<T> iterate() {
        int defaultSize = (limit != null && limit > 0) ? Math.min(limit, FETCH_ALL_PAGE_SIZE) : FETCH_ALL_PAGE_SIZE;
        return iterate(defaultSize);
    }

    /**
     * Lazily iterates over matching records page-by-page using {@code pageSize}.
     * No HTTP request is issued until the returned {@link Iterator} is advanced.
     */
    public Iterable<T> iterate(final int pageSize) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("pageSize must be > 0");
        }
        if (emptyShortCircuit || (limit != null && limit.intValue() == 0)) {
            return Collections.emptyList();
        }
        return new Iterable<T>() {
            @Override
            public Iterator<T> iterator() {
                return new LazyPageIterator(pageSize);
            }
        };
    }

    /**
     * Returns a lazy Java 8 {@link Stream} backed by {@link #iterate()}.
     */
    public Stream<T> stream() {
        int defaultSize = (limit != null && limit > 0) ? Math.min(limit, FETCH_ALL_PAGE_SIZE) : FETCH_ALL_PAGE_SIZE;
        return stream(defaultSize);
    }

    /**
     * Returns a lazy Java 8 {@link Stream} fetching pages of {@code pageSize} on demand.
     */
    public Stream<T> stream(int pageSize) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("pageSize must be > 0");
        }
        return StreamSupport.stream(
                Spliterators.spliteratorUnknownSize(iterate(pageSize).iterator(), Spliterator.ORDERED),
                false);
    }

    /**
     * Returns the first matching record, if present.
     */
    public Optional<T> first() {
        if (emptyShortCircuit) {
            return Optional.empty();
        }
        PageResult<T> page = limit(1).fetchPage(1, 1);
        if (page.getRecords().isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(page.getRecords().get(0));
    }

    /**
     * Counts matching records without transferring full page payloads.
     */
    public long count() {
        if (emptyShortCircuit) {
            return 0L;
        }
        Map<String, Object> body = buildBaseQueryBody();
        Map<String, Object> page = new LinkedHashMap<String, Object>();
        page.put("current", 1);
        page.put("size", 1);
        page.put("countTotal", Boolean.TRUE);
        body.put("page", page);

        JsonNode data = client.postJson("/api/v1/ontology/query", body);
        JsonNode pageNode = data != null ? data.get("page") : null;
        if (pageNode != null && pageNode.has("total") && pageNode.get("total").isNumber()) {
            long val = pageNode.get("total").asLong();
            if (val >= 0L) {
                return val;
            }
        }
        JsonNode records = data != null ? data.get("records") : null;
        return records != null && records.isArray() ? records.size() : 0L;
    }

    /**
     * Executes an aggregation query with optional {@code groupBy} properties and deserializes each
     * row into {@code rowType}.
     */
    public <R> PageResult<R> aggregate(
            List<AggregateSpec> aggregates,
            List<String> groupBy,
            Class<R> rowType) {
        if (aggregates == null || aggregates.isEmpty()) {
            throw new IllegalArgumentException("aggregates must not be empty");
        }
        if (rowType == null) {
            throw new IllegalArgumentException("rowType must not be null");
        }
        Map<String, Object> body = buildBaseQueryBody();
        List<Map<String, Object>> aggWire = new ArrayList<Map<String, Object>>(aggregates.size());
        for (AggregateSpec agg : aggregates) {
            if (agg != null) {
                aggWire.add(agg.toWireMap());
            }
        }
        if (aggWire.isEmpty()) {
            throw new IllegalArgumentException("aggregates must not be empty");
        }
        // Emit both canonical QuerySpec ("aggregations") and TCK mock ("aggregates") keys for full compatibility.
        body.put("aggregations", aggWire);
        body.put("aggregates", aggWire);

        if (groupBy != null && !groupBy.isEmpty()) {
            List<Map<String, Object>> groupWire = new ArrayList<Map<String, Object>>(groupBy.size());
            for (String field : groupBy) {
                if (field != null && !field.trim().isEmpty()) {
                    Map<String, Object> item = new LinkedHashMap<String, Object>();
                    item.put("propertyApiName", field.trim());
                    groupWire.add(item);
                }
            }
            if (!groupWire.isEmpty()) {
                body.put("groupBy", groupWire);
            }
        }

        JsonNode data = client.postJson("/api/v1/ontology/query", body);
        JsonNode rowsNode = (data != null
                && data.has("aggregations")
                && data.get("aggregations").isArray()
                && data.get("aggregations").size() > 0)
                ? data.get("aggregations")
                : (data != null ? data.get("records") : null);
        List<R> rows = new ArrayList<R>();
        if (rowsNode != null && rowsNode.isArray()) {
            for (JsonNode node : rowsNode) {
                rows.add(convertRecord(node, rowType));
            }
        }
        return buildPageResult(rows, data, 1, rows.size());
    }

    /**
     * Executes an aggregation query without {@code groupBy} and deserializes each row into {@code rowType}.
     */
    public <R> PageResult<R> aggregate(Class<R> rowType, AggregateSpec... aggregates) {
        List<AggregateSpec> aggList = aggregates == null
                ? Collections.<AggregateSpec>emptyList()
                : Arrays.asList(aggregates);
        return aggregate(aggList, Collections.<String>emptyList(), rowType);
    }

    /**
     * Executes an aggregation query with optional {@code groupBy} properties.
     */
    @SuppressWarnings("unchecked")
    public PageResult<Map<String, Object>> aggregate(List<AggregateSpec> aggregates, List<String> groupBy) {
        return aggregate(aggregates, groupBy, (Class<Map<String, Object>>) (Class<?>) Map.class);
    }

    public PageResult<Map<String, Object>> aggregate(AggregateSpec... aggregates) {
        List<AggregateSpec> aggList = aggregates == null
                ? Collections.<AggregateSpec>emptyList()
                : Arrays.asList(aggregates);
        return aggregate(aggList, Collections.<String>emptyList());
    }

    /**
     * Traverses a link (1:1 / 1:N / N:M) from this object set and deserializes target records into {@code targetType}.
     */
    public <R> PageResult<R> traverse(String linkName, Class<R> targetType) {
        return traverse(linkName, targetType, null, null, null);
    }

    /**
     * Traverses a link from this object set and returns raw map target records.
     */
    @SuppressWarnings("unchecked")
    public PageResult<Map<String, Object>> traverse(String linkName) {
        return traverse(linkName, (Class<Map<String, Object>>) (Class<?>) Map.class, null, null, null);
    }

    /**
     * Traverses a link with optional target filter and pagination.
     */
    public <R> PageResult<R> traverse(
            String linkName,
            Class<R> targetType,
            FilterExpr targetFilter,
            Integer targetLimit,
            Integer targetOffset) {
        if (linkName == null || linkName.trim().isEmpty()) {
            throw new IllegalArgumentException("linkName must not be null or empty");
        }
        if (targetType == null) {
            throw new IllegalArgumentException("targetType must not be null");
        }
        if (emptyShortCircuit) {
            return new PageResult<R>(
                    Collections.<R>emptyList(),
                    Long.valueOf(0L),
                    true,
                    Boolean.FALSE,
                    null,
                    1,
                    targetLimit != null ? targetLimit.intValue() : 0,
                    Collections.<String, String>emptyMap(),
                    Collections.<String>emptyList());
        }
        Map<String, Object> body = buildBaseQueryBody();

        Map<String, Object> join = new LinkedHashMap<String, Object>();
        join.put("linkName", linkName);
        join.put("alias", linkName);
        Map<String, Object> joinProjection = new LinkedHashMap<String, Object>();
        joinProjection.put("all", Boolean.TRUE);
        join.put("projection", joinProjection);
        if (targetFilter != null) {
            join.put("filters", targetFilter.toRootWireMap());
        }
        if (targetLimit != null || targetOffset != null) {
            int jSize = targetLimit != null ? targetLimit : DEFAULT_PAGE_SIZE;
            int jCurrent = (targetOffset != null && jSize > 0) ? (targetOffset / jSize) + 1 : 1;
            Map<String, Object> jPage = new LinkedHashMap<String, Object>();
            jPage.put("current", jCurrent);
            jPage.put("size", jSize);
            join.put("page", jPage);
        }
        body.put("joins", Collections.singletonList(join));

        JsonNode data = client.postJson("/api/v1/ontology/query", body);
        List<R> linkedItems = new ArrayList<R>();
        JsonNode records = data.get("records");
        if (records != null && records.isArray()) {
            for (JsonNode rec : records) {
                JsonNode joined = rec.get(linkName);
                if (joined == null || joined.isNull()) {
                    continue;
                }
                if (joined.isArray()) {
                    for (JsonNode item : joined) {
                        if (item != null && item.isObject()) {
                            linkedItems.add(convertRecord(item, targetType));
                        }
                    }
                } else if (joined.isObject()) {
                    linkedItems.add(convertRecord(joined, targetType));
                }
            }
        }
        Map<String, String> masked = parseMaskedProperties(data);
        List<String> warnings = parseWarnings(data);
        int size = targetLimit != null ? targetLimit : linkedItems.size();
        return new PageResult<R>(
                linkedItems,
                Long.valueOf(linkedItems.size()),
                true,
                Boolean.FALSE,
                null,
                1,
                size,
                masked,
                warnings);
    }

    /**
     * Collection-level link traversal ("searchAround"): runs a {@code joins} traversal over this
     * object set to collect unique linked target primary keys, returning a new {@link ObjectSet}
     * scoped with {@code FilterExpr.in(targetPrimaryKeyField, targetPks)} — or a short-circuited
     * empty {@link ObjectSet} if zero links matched.
     */
    public <R> ObjectSet<R> searchAround(
            String linkName,
            String targetObjectName,
            String targetPrimaryKeyField,
            Class<R> targetType) {
        requireNonEmpty(linkName, "linkName");
        requireNonEmpty(targetObjectName, "targetObjectName");
        requireNonEmpty(targetPrimaryKeyField, "targetPrimaryKeyField");
        if (targetType == null) {
            throw new IllegalArgumentException("targetType must not be null");
        }
        if (emptyShortCircuit || (limit != null && limit.intValue() == 0)) {
            return ObjectSet.empty(client, targetObjectName, targetType);
        }

        int pageSize = (limit != null && limit > 0) ? Math.min(limit, FETCH_ALL_PAGE_SIZE) : FETCH_ALL_PAGE_SIZE;
        int startPage = (offset != null && pageSize > 0) ? (offset / pageSize) + 1 : 1;
        int current = startPage;
        int processedSources = 0;

        Set<String> targetPks = new LinkedHashSet<String>();
        for (int i = 0; i < MAX_FETCH_ALL_PAGES; i++) {
            Map<String, Object> body = buildBaseQueryBody();
            Map<String, Object> page = new LinkedHashMap<String, Object>();
            page.put("current", Integer.valueOf(current));
            page.put("size", Integer.valueOf(pageSize));
            body.put("page", page);

            Map<String, Object> join = new LinkedHashMap<String, Object>();
            join.put("linkName", linkName);
            join.put("alias", linkName);
            Map<String, Object> joinProjection = new LinkedHashMap<String, Object>();
            joinProjection.put("all", Boolean.TRUE);
            join.put("projection", joinProjection);
            body.put("joins", Collections.singletonList(join));

            JsonNode data = client.postJson("/api/v1/ontology/query", body);
            JsonNode records = data != null ? data.get("records") : null;
            if (records == null || !records.isArray() || records.size() == 0) {
                break;
            }
            for (JsonNode rec : records) {
                processedSources++;
                JsonNode joined = rec.get(linkName);
                if (joined != null && !joined.isNull()) {
                    if (joined.isArray()) {
                        for (JsonNode item : joined) {
                            collectTargetPk(item, targetPrimaryKeyField, targetPks);
                        }
                    } else if (joined.isObject()) {
                        collectTargetPk(joined, targetPrimaryKeyField, targetPks);
                    }
                }
                if (limit != null && limit > 0 && processedSources >= limit) {
                    break;
                }
            }
            if (limit != null && limit > 0 && processedSources >= limit) {
                break;
            }
            JsonNode pageNode = data.get("page");
            Boolean hasMore = null;
            boolean hasExactTotal = false;
            long total = records.size();
            if (pageNode != null && pageNode.isObject()) {
                JsonNode hasMoreNode = pageNode.get("hasMore");
                if (hasMoreNode != null && hasMoreNode.isBoolean()) {
                    hasMore = Boolean.valueOf(hasMoreNode.asBoolean());
                }
                JsonNode hasExactNode = pageNode.get("hasExactTotal");
                JsonNode totalNode = pageNode.get("total");
                if (hasExactNode != null && hasExactNode.isBoolean() && !hasExactNode.asBoolean()) {
                    hasExactTotal = false;
                } else if (totalNode != null && totalNode.isNumber() && totalNode.asLong() >= 0L) {
                    hasExactTotal = true;
                    total = totalNode.asLong();
                }
            }
            if (Boolean.FALSE.equals(hasMore) || records.size() < pageSize) {
                break;
            }
            if (hasExactTotal && ((long) current * pageSize) >= total) {
                break;
            }
            current++;
        }

        if (targetPks.isEmpty()) {
            return ObjectSet.empty(client, targetObjectName, targetType);
        }
        return client.objectSet(targetObjectName, targetType)
                .where(FilterExpr.in(targetPrimaryKeyField, new ArrayList<String>(targetPks)));
    }

    private static void collectTargetPk(JsonNode item, String pkField, Set<String> out) {
        if (item == null || !item.isObject()) {
            return;
        }
        JsonNode pkNode = item.get(pkField);
        if (pkNode != null && !pkNode.isNull()) {
            String pkText = pkNode.asText();
            if (pkText != null && !pkText.trim().isEmpty()) {
                out.add(pkText);
            }
        }
    }

    /**
     * Creates a new instance of this ObjectType via {@code POST /api/v1/ontology/objects/{objectName}}.
     */
    public MutationResult<T> create(Object payload) {
        return create(payload, null);
    }

    /**
     * Creates a new instance of this ObjectType with an optional {@code Idempotency-Key} header.
     */
    public MutationResult<T> create(Object payload, String idempotencyKey) {
        if (payload == null) {
            throw new IllegalArgumentException("payload must not be null");
        }
        Map<String, Object> properties = MutationSnapshotHelper.toPropertyMap(payload, client.getObjectMapper());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("objectName", objectName);
        body.put("propertiesByPropertyApiName", properties);

        String path = "/api/v1/ontology/objects/" + LoambaseClient.urlEncodeSegment(objectName);
        JsonNode data = client.postJson(path, body, idempotencyHeaders(idempotencyKey));
        return MutationSnapshotHelper.parseMutationResult(data, objectName, recordType, client.getObjectMapper());
    }

    /**
     * Updates an existing instance by primary key via
     * {@code PUT /api/v1/ontology/objects/{objectName}/{primaryKey}}.
     *
     * <p>When {@code patch} implements {@link com.loambase.osdk.runtime.mutation.MutationPatch} or is a
     * {@link Map}, only explicitly populated fields are transmitted.</p>
     */
    public MutationResult<T> update(String primaryKey, Object patch) {
        return update(primaryKey, patch, null);
    }

    /**
     * Updates an existing instance by primary key with an optional {@code Idempotency-Key} header.
     */
    public MutationResult<T> update(String primaryKey, Object patch, String idempotencyKey) {
        if (primaryKey == null || primaryKey.trim().isEmpty()) {
            throw new IllegalArgumentException("primaryKey must not be null or empty");
        }
        if (patch == null) {
            throw new IllegalArgumentException("patch must not be null");
        }
        Map<String, Object> updates = MutationSnapshotHelper.toPropertyMap(patch, client.getObjectMapper());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("objectName", objectName);
        body.put("primaryKeyValue", primaryKey);
        body.put("updatesByPropertyApiName", updates);

        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/"
                + LoambaseClient.urlEncodeSegment(primaryKey);
        JsonNode data = client.putJson(path, body, idempotencyHeaders(idempotencyKey));
        return MutationSnapshotHelper.parseMutationResult(data, objectName, recordType, client.getObjectMapper());
    }

    /**
     * Upserts an instance via {@code POST /api/v1/ontology/objects/{objectName}/upsert}.
     */
    public MutationResult<T> upsert(Object payload) {
        return upsert(null, payload, null);
    }

    /**
     * Upserts an instance with an explicit primary key value.
     */
    public MutationResult<T> upsert(String primaryKey, Object payload) {
        return upsert(primaryKey, payload, null);
    }

    /**
     * Upserts an instance with an optional explicit primary key value and {@code Idempotency-Key} header.
     */
    public MutationResult<T> upsert(String primaryKey, Object payload, String idempotencyKey) {
        if (payload == null) {
            throw new IllegalArgumentException("payload must not be null");
        }
        Map<String, Object> properties = MutationSnapshotHelper.toPropertyMap(payload, client.getObjectMapper());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("objectName", objectName);
        if (primaryKey != null && !primaryKey.trim().isEmpty()) {
            body.put("primaryKeyValue", primaryKey);
        }
        body.put("propertiesByPropertyApiName", properties);

        String path = "/api/v1/ontology/objects/" + LoambaseClient.urlEncodeSegment(objectName) + "/upsert";
        JsonNode data = client.postJson(path, body, idempotencyHeaders(idempotencyKey));
        return MutationSnapshotHelper.parseMutationResult(data, objectName, recordType, client.getObjectMapper());
    }

    /**
     * Deletes an instance by primary key via {@code DELETE /api/v1/ontology/objects/{objectName}/{primaryKey}}.
     */
    public MutationResult<T> delete(String primaryKey) {
        return delete(primaryKey, null);
    }

    /**
     * Deletes an instance by primary key with optional soft/hard delete and idempotency options.
     */
    public MutationResult<T> delete(String primaryKey, DeleteOptions options) {
        if (primaryKey == null || primaryKey.trim().isEmpty()) {
            throw new IllegalArgumentException("primaryKey must not be null or empty");
        }
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("objectName", objectName);
        body.put("primaryKeyValue", primaryKey);
        if (options != null && options.getHardDelete() != null) {
            body.put("hardDelete", options.getHardDelete());
        }
        String idempotencyKey = options != null ? options.getIdempotencyKey() : null;
        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/"
                + LoambaseClient.urlEncodeSegment(primaryKey);
        JsonNode data = client.deleteJson(path, body, idempotencyHeaders(idempotencyKey));
        return MutationSnapshotHelper.parseMutationResult(data, objectName, recordType, client.getObjectMapper());
    }

    /**
     * Executes a batch write request ({@code CREATE}, {@code UPSERT}, {@code UPDATE}, or {@code DELETE})
     * via {@code POST /api/v1/ontology/objects/{objectName}:batch-write}.
     */
    public BatchWriteResult<T> batchWrite(BatchWriteRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("request must not be null");
        }
        String path = "/api/v1/ontology/objects/" + LoambaseClient.urlEncodeSegment(objectName) + ":batch-write";
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("objectName", objectName);
        body.putAll(request.toWireMap(client.getObjectMapper()));
        JsonNode data = client.postJson(path, body, idempotencyHeaders(request.getIdempotencyKey()));
        return parseBatchWriteResult(data, request);
    }

    /**
     * Batch-creates instances via {@link #batchWrite(BatchWriteRequest)}.
     */
    public BatchWriteResult<T> batchCreate(List<?> items, boolean atomic) {
        List<BatchWriteItem> batchItems = toBatchPropertyItems(items);
        return batchWrite(BatchWriteRequest.builder()
                .mode(BatchWriteMode.CREATE)
                .atomic(atomic)
                .items(batchItems)
                .build());
    }

    /**
     * Batch-upserts instances via {@link #batchWrite(BatchWriteRequest)}.
     */
    public BatchWriteResult<T> batchUpsert(List<?> items, boolean atomic) {
        List<BatchWriteItem> batchItems = toBatchPropertyItems(items);
        return batchWrite(BatchWriteRequest.builder()
                .mode(BatchWriteMode.UPSERT)
                .atomic(atomic)
                .items(batchItems)
                .build());
    }

    /**
     * Batch-updates instances via {@link #batchWrite(BatchWriteRequest)}.
     */
    public BatchWriteResult<T> batchUpdate(List<BatchWriteItem> items, boolean atomic) {
        return batchWrite(BatchWriteRequest.builder()
                .mode(BatchWriteMode.UPDATE)
                .atomic(atomic)
                .items(items)
                .build());
    }

    /**
     * Batch-deletes instances by primary key via {@link #batchWrite(BatchWriteRequest)}.
     */
    public BatchWriteResult<T> batchDelete(List<String> primaryKeys, boolean atomic) {
        return batchDelete(primaryKeys, atomic, null);
    }

    /**
     * Batch-deletes instances by primary key with an optional {@code hardDelete} flag.
     */
    public BatchWriteResult<T> batchDelete(List<String> primaryKeys, boolean atomic, Boolean hardDelete) {
        List<BatchWriteItem> batchItems = new ArrayList<BatchWriteItem>();
        if (primaryKeys != null) {
            for (String pk : primaryKeys) {
                if (pk != null && !pk.trim().isEmpty()) {
                    batchItems.add(BatchWriteItem.ofPrimaryKey(pk));
                }
            }
        }
        return batchWrite(BatchWriteRequest.builder()
                .mode(BatchWriteMode.DELETE)
                .atomic(atomic)
                .hardDelete(hardDelete)
                .items(batchItems)
                .build());
    }

    /**
     * Creates a link between {@code sourcePrimaryKey} and {@code targetPrimaryKey} via
     * {@code POST /api/v1/ontology/objects/{objectName}/{sourcePrimaryKey}/links/{linkName}}.
     */
    @SuppressWarnings("unchecked")
    public MutationResult<Map<String, Object>> link(
            String sourcePrimaryKey, String linkName, String targetPrimaryKey) {
        requireNonEmpty(sourcePrimaryKey, "sourcePrimaryKey");
        requireNonEmpty(linkName, "linkName");
        requireNonEmpty(targetPrimaryKey, "targetPrimaryKey");

        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/"
                + LoambaseClient.urlEncodeSegment(sourcePrimaryKey)
                + "/links/"
                + LoambaseClient.urlEncodeSegment(linkName);
        Map<String, Object> body = Collections.<String, Object>singletonMap("targetPrimaryKey", targetPrimaryKey);
        JsonNode data = client.postJson(path, body);
        return MutationSnapshotHelper.parseMutationResult(
                data,
                objectName,
                (Class<Map<String, Object>>) (Class<?>) Map.class,
                client.getObjectMapper());
    }

    /**
     * Removes a link between {@code sourcePrimaryKey} and {@code targetPrimaryKey} via
     * {@code DELETE /api/v1/ontology/objects/{objectName}/{sourcePrimaryKey}/links/{linkName}}.
     */
    @SuppressWarnings("unchecked")
    public MutationResult<Map<String, Object>> unlink(
            String sourcePrimaryKey, String linkName, String targetPrimaryKey) {
        requireNonEmpty(sourcePrimaryKey, "sourcePrimaryKey");
        requireNonEmpty(linkName, "linkName");
        requireNonEmpty(targetPrimaryKey, "targetPrimaryKey");

        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName)
                + "/"
                + LoambaseClient.urlEncodeSegment(sourcePrimaryKey)
                + "/links/"
                + LoambaseClient.urlEncodeSegment(linkName);
        Map<String, Object> body = Collections.<String, Object>singletonMap("targetPrimaryKey", targetPrimaryKey);
        JsonNode data = client.deleteJson(path, body);
        return MutationSnapshotHelper.parseMutationResult(
                data,
                objectName,
                (Class<Map<String, Object>>) (Class<?>) Map.class,
                client.getObjectMapper());
    }

    /**
     * Builds the root filter wire map for this object set, or {@code null} if no filters were added.
     */
    public Map<String, Object> buildFilterWire() {
        if (filters.isEmpty()) {
            return null;
        }
        if (filters.size() == 1) {
            return filters.get(0).toRootWireMap();
        }
        return FilterExpr.and(filters).toRootWireMap();
    }

    private Map<String, Object> buildBaseQueryBody() {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("objectName", objectName);
        if (primaryKeyValue != null) {
            body.put("primaryKeyValue", primaryKeyValue);
        }
        Map<String, Object> filterWire = buildFilterWire();
        if (filterWire != null) {
            body.put("filters", filterWire);
        }
        if (!sorts.isEmpty()) {
            List<Map<String, Object>> sortWire = new ArrayList<Map<String, Object>>(sorts.size());
            for (SortSpec s : sorts) {
                sortWire.add(s.toWireMap());
            }
            body.put("sorts", sortWire);
        }
        if (!selectedFields.isEmpty()) {
            Map<String, Object> projection = new LinkedHashMap<String, Object>();
            projection.put("propertyApiNames", selectedFields);
            body.put("projection", projection);
        }
        return body;
    }

    private <R> PageResult<R> parsePageResult(JsonNode data, Class<R> targetType, int defaultCurrent, int defaultSize) {
        List<R> items = new ArrayList<R>();
        JsonNode records = data != null ? data.get("records") : null;
        if (records != null && records.isArray()) {
            for (JsonNode node : records) {
                items.add(convertRecord(node, targetType));
            }
        }
        return buildPageResult(items, data, defaultCurrent, defaultSize);
    }

    private <R> PageResult<R> buildPageResult(List<R> items, JsonNode data, int defaultCurrent, int defaultSize) {
        int current = defaultCurrent;
        int size = defaultSize;
        Long exactTotal;
        boolean hasExactTotal;
        Boolean hasMore = null;
        String nextCursor = null;

        JsonNode pageNode = data != null ? data.get("page") : null;
        if (pageNode != null && pageNode.isObject()) {
            if (pageNode.has("current") && pageNode.get("current").isNumber()) {
                current = pageNode.get("current").asInt();
            }
            if (pageNode.has("size") && pageNode.get("size").isNumber()) {
                size = pageNode.get("size").asInt();
            }
            JsonNode hasExactNode = pageNode.get("hasExactTotal");
            JsonNode totalNode = pageNode.get("total");
            if (hasExactNode != null && hasExactNode.isBoolean() && !hasExactNode.asBoolean()) {
                hasExactTotal = false;
                exactTotal = null;
            } else if (totalNode != null && totalNode.isNumber()) {
                long parsedTotal = totalNode.asLong();
                if (parsedTotal >= 0L) {
                    hasExactTotal = true;
                    exactTotal = Long.valueOf(parsedTotal);
                } else {
                    hasExactTotal = false;
                    exactTotal = null;
                }
            } else if (pageNode.has("total")) {
                hasExactTotal = false;
                exactTotal = null;
            } else {
                hasExactTotal = false;
                exactTotal = null;
            }

            JsonNode hasMoreNode = pageNode.get("hasMore");
            if (hasMoreNode != null && hasMoreNode.isBoolean()) {
                hasMore = Boolean.valueOf(hasMoreNode.asBoolean());
            }
            JsonNode nextCursorNode = pageNode.get("nextCursor");
            if (nextCursorNode != null && !nextCursorNode.isNull()) {
                String c = nextCursorNode.asText();
                if (c != null && !c.isEmpty()) {
                    nextCursor = c;
                }
            }
        } else {
            hasExactTotal = true;
            exactTotal = Long.valueOf(items.size());
        }

        return new PageResult<R>(
                items,
                exactTotal,
                hasExactTotal,
                hasMore,
                nextCursor,
                current,
                size,
                parseMaskedProperties(data),
                parseWarnings(data));
    }

    @SuppressWarnings("unchecked")
    private <R> R convertRecord(JsonNode node, Class<R> targetType) {
        if (Map.class.equals(targetType) || Object.class.equals(targetType)) {
            return (R) client.getObjectMapper().convertValue(node, new TypeReference<Map<String, Object>>() {});
        }
        return client.getObjectMapper().convertValue(node, targetType);
    }

    private Map<String, String> parseMaskedProperties(JsonNode data) {
        if (data == null || !data.has("maskedProperties") || !data.get("maskedProperties").isObject()) {
            return Collections.emptyMap();
        }
        return client.getObjectMapper().convertValue(
                data.get("maskedProperties"),
                new TypeReference<Map<String, String>>() {});
    }

    private List<String> parseWarnings(JsonNode data) {
        if (data == null || !data.has("warnings") || !data.get("warnings").isArray()) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<String>();
        for (JsonNode w : data.get("warnings")) {
            if (w != null && !w.isNull()) {
                out.add(w.asText());
            }
        }
        return out;
    }

    private BatchWriteResult<T> parseBatchWriteResult(JsonNode data, BatchWriteRequest request) {
        String mode = (data != null && data.has("mode") && !data.get("mode").isNull())
                ? data.get("mode").asText()
                : request.getMode().name();
        boolean atomic = (data != null && data.has("atomic") && data.get("atomic").isBoolean())
                ? data.get("atomic").asBoolean()
                : request.isAtomic();

        List<BatchWriteItemResult<T>> itemResults = new ArrayList<BatchWriteItemResult<T>>();
        int derivedOk = 0;
        int derivedFailed = 0;
        JsonNode resultsNode = data != null ? data.get("results") : null;
        if (resultsNode != null && resultsNode.isArray()) {
            int pos = 0;
            for (JsonNode itemNode : resultsNode) {
                int index = (itemNode.has("index") && itemNode.get("index").isNumber())
                        ? itemNode.get("index").asInt()
                        : pos;
                String pk = null;
                if (itemNode.has("primaryKey") && !itemNode.get("primaryKey").isNull()) {
                    pk = itemNode.get("primaryKey").asText();
                } else if (itemNode.has("primaryKeyValue") && !itemNode.get("primaryKeyValue").isNull()) {
                    pk = itemNode.get("primaryKeyValue").asText();
                }
                boolean ok = itemNode.has("ok") && itemNode.get("ok").asBoolean(false);
                int affected = (itemNode.has("affectedRows") && itemNode.get("affectedRows").isNumber())
                        ? itemNode.get("affectedRows").asInt()
                        : 0;
                T snapshot = MutationSnapshotHelper.convertSnapshotNode(
                        itemNode.get("snapshot"),
                        objectName,
                        recordType,
                        client.getObjectMapper());
                String errorCode = (itemNode.has("errorCode") && !itemNode.get("errorCode").isNull())
                        ? itemNode.get("errorCode").asText()
                        : null;
                String errorMessage = (itemNode.has("errorMessage") && !itemNode.get("errorMessage").isNull())
                        ? itemNode.get("errorMessage").asText()
                        : null;

                if (ok) {
                    derivedOk++;
                } else {
                    derivedFailed++;
                }
                itemResults.add(new BatchWriteItemResult<T>(
                        index, pk, ok, affected, snapshot, errorCode, errorMessage));
                pos++;
            }
        }

        int totalCount = (data != null && data.has("totalCount") && data.get("totalCount").isNumber())
                ? data.get("totalCount").asInt()
                : itemResults.size();
        int succeededCount = (data != null && data.has("succeededCount") && data.get("succeededCount").isNumber())
                ? data.get("succeededCount").asInt()
                : derivedOk;
        int failedCount = (data != null && data.has("failedCount") && data.get("failedCount").isNumber())
                ? data.get("failedCount").asInt()
                : derivedFailed;

        return new BatchWriteResult<T>(mode, atomic, totalCount, succeededCount, failedCount, itemResults);
    }

    private static List<BatchWriteItem> toBatchPropertyItems(List<?> items) {
        List<BatchWriteItem> out = new ArrayList<BatchWriteItem>();
        if (items != null) {
            for (Object item : items) {
                if (item == null) {
                    continue;
                }
                if (item instanceof BatchWriteItem) {
                    out.add((BatchWriteItem) item);
                } else {
                    out.add(BatchWriteItem.ofProperties(item));
                }
            }
        }
        return out;
    }

    private static Map<String, String> idempotencyHeaders(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.trim().isEmpty()) {
            return null;
        }
        return Collections.singletonMap("Idempotency-Key", idempotencyKey.trim());
    }

    private static void requireNonEmpty(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be null or empty");
        }
    }

    private final class LazyPageIterator implements Iterator<T> {
        private final int pageSize;
        private int currentPage;
        private int pagesFetched;
        private int yieldedCount;
        private List<T> buffer = Collections.emptyList();
        private int bufferIndex;
        private boolean noMorePages;
        private boolean exhausted;

        LazyPageIterator(int requestedPageSize) {
            this.pageSize = (limit != null && limit > 0)
                    ? Math.min(requestedPageSize, limit.intValue())
                    : requestedPageSize;
            this.currentPage = (offset != null && this.pageSize > 0)
                    ? (offset.intValue() / this.pageSize) + 1
                    : 1;
        }

        @Override
        public boolean hasNext() {
            ensureBufferLoaded();
            return bufferIndex < buffer.size() && (limit == null || yieldedCount < limit.intValue());
        }

        @Override
        public T next() {
            if (!hasNext()) {
                throw new NoSuchElementException("No more records in ObjectSet");
            }
            yieldedCount++;
            return buffer.get(bufferIndex++);
        }

        @Override
        public void remove() {
            throw new UnsupportedOperationException("ObjectSet iterator is read-only");
        }

        private void ensureBufferLoaded() {
            while (!exhausted && bufferIndex >= buffer.size()) {
                if (noMorePages
                        || pagesFetched >= MAX_FETCH_ALL_PAGES
                        || (limit != null && yieldedCount >= limit.intValue())) {
                    exhausted = true;
                    return;
                }
                int fetchedPage = currentPage;
                PageResult<T> page = fetchPage(fetchedPage, pageSize);
                pagesFetched++;
                currentPage++;
                List<T> records = page.getRecords();
                if (records.isEmpty()) {
                    exhausted = true;
                    return;
                }
                buffer = records;
                bufferIndex = 0;
                if (Boolean.FALSE.equals(page.getHasMore()) || records.size() < pageSize) {
                    noMorePages = true;
                } else if (page.hasExactTotal() && ((long) fetchedPage * pageSize) >= page.getTotal()) {
                    noMorePages = true;
                }
            }
        }
    }
}
