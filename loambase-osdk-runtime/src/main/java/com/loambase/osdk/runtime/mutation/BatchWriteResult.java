package com.loambase.osdk.runtime.mutation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Immutable aggregate result returned by {@code POST /api/v1/ontology/objects/{objectName}:batch-write}.
 *
 * @param <T> deserialized snapshot model type
 */
public final class BatchWriteResult<T> {

    private final String mode;
    private final boolean atomic;
    private final int totalCount;
    private final int succeededCount;
    private final int failedCount;
    private final List<BatchWriteItemResult<T>> results;

    public BatchWriteResult(
            String mode,
            boolean atomic,
            int totalCount,
            int succeededCount,
            int failedCount,
            List<BatchWriteItemResult<T>> results) {
        this.mode = mode;
        this.atomic = atomic;
        this.totalCount = totalCount;
        this.succeededCount = succeededCount;
        this.failedCount = failedCount;
        this.results = results == null
                ? Collections.<BatchWriteItemResult<T>>emptyList()
                : Collections.unmodifiableList(new ArrayList<BatchWriteItemResult<T>>(results));
    }

    public String getMode() {
        return mode;
    }

    public boolean isAtomic() {
        return atomic;
    }

    public int getTotalCount() {
        return totalCount;
    }

    public int getSucceededCount() {
        return succeededCount;
    }

    public int getFailedCount() {
        return failedCount;
    }

    public List<BatchWriteItemResult<T>> getResults() {
        return results;
    }

    public boolean isAllSucceeded() {
        return failedCount == 0 && succeededCount == totalCount;
    }

    @Override
    public String toString() {
        return "BatchWriteResult{mode='" + mode
                + "', atomic=" + atomic
                + ", totalCount=" + totalCount
                + ", succeededCount=" + succeededCount
                + ", failedCount=" + failedCount + "}";
    }
}
