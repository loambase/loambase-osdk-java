package com.loambase.osdk.runtime.mutation;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable request payload for {@code POST /api/v1/ontology/objects/{objectName}:batch-write}.
 */
public final class BatchWriteRequest {

    private final BatchWriteMode mode;
    private final boolean atomic;
    private final Boolean hardDelete;
    private final List<BatchWriteItem> items;
    private final String idempotencyKey;

    private BatchWriteRequest(Builder builder) {
        if (builder.mode == null) {
            throw new IllegalArgumentException("mode must not be null");
        }
        this.mode = builder.mode;
        this.atomic = builder.atomic;
        this.hardDelete = builder.hardDelete;
        this.items = Collections.unmodifiableList(new ArrayList<BatchWriteItem>(builder.items));
        this.idempotencyKey = (builder.idempotencyKey == null || builder.idempotencyKey.trim().isEmpty())
                ? null
                : builder.idempotencyKey.trim();
    }

    public static Builder builder() {
        return new Builder();
    }

    public BatchWriteMode getMode() {
        return mode;
    }

    public boolean isAtomic() {
        return atomic;
    }

    public Boolean getHardDelete() {
        return hardDelete;
    }

    public List<BatchWriteItem> getItems() {
        return items;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public Map<String, Object> toWireMap(ObjectMapper mapper) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("mode", mode.name());
        body.put("atomic", Boolean.valueOf(atomic));
        if (hardDelete != null) {
            body.put("hardDelete", hardDelete);
        }
        if (idempotencyKey != null) {
            body.put("idempotencyKey", idempotencyKey);
        }
        List<Map<String, Object>> wireItems = new ArrayList<Map<String, Object>>(items.size());
        for (BatchWriteItem item : items) {
            if (item != null) {
                wireItems.add(item.toWireMap(mapper));
            }
        }
        body.put("items", wireItems);
        return body;
    }

    public static final class Builder {
        private BatchWriteMode mode;
        private boolean atomic = true;
        private Boolean hardDelete;
        private final List<BatchWriteItem> items = new ArrayList<BatchWriteItem>();
        private String idempotencyKey;

        public Builder mode(BatchWriteMode mode) {
            this.mode = mode;
            return this;
        }

        public Builder atomic(boolean atomic) {
            this.atomic = atomic;
            return this;
        }

        public Builder hardDelete(Boolean hardDelete) {
            this.hardDelete = hardDelete;
            return this;
        }

        public Builder hardDelete(boolean hardDelete) {
            this.hardDelete = Boolean.valueOf(hardDelete);
            return this;
        }

        public Builder items(Collection<BatchWriteItem> items) {
            this.items.clear();
            if (items != null) {
                this.items.addAll(items);
            }
            return this;
        }

        public Builder addItem(BatchWriteItem item) {
            if (item != null) {
                this.items.add(item);
            }
            return this;
        }

        public Builder idempotencyKey(String idempotencyKey) {
            this.idempotencyKey = idempotencyKey;
            return this;
        }

        public BatchWriteRequest build() {
            return new BatchWriteRequest(this);
        }
    }
}
