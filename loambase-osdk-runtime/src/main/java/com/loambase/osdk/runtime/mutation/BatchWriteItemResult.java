package com.loambase.osdk.runtime.mutation;

/**
 * Per-item outcome inside a {@link BatchWriteResult}.
 *
 * @param <T> deserialized snapshot model type
 */
public final class BatchWriteItemResult<T> {

    private final int index;
    private final String primaryKey;
    private final boolean ok;
    private final int affectedRows;
    private final T snapshot;
    private final String errorCode;
    private final String errorMessage;

    public BatchWriteItemResult(
            int index,
            String primaryKey,
            boolean ok,
            int affectedRows,
            T snapshot,
            String errorCode,
            String errorMessage) {
        this.index = index;
        this.primaryKey = primaryKey;
        this.ok = ok;
        this.affectedRows = affectedRows;
        this.snapshot = snapshot;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public int getIndex() {
        return index;
    }

    public String getPrimaryKey() {
        return primaryKey;
    }

    public boolean isOk() {
        return ok;
    }

    public int getAffectedRows() {
        return affectedRows;
    }

    public T getSnapshot() {
        return snapshot;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    @Override
    public String toString() {
        return "BatchWriteItemResult{index=" + index
                + ", primaryKey='" + primaryKey
                + "', ok=" + ok
                + ", affectedRows=" + affectedRows
                + ", errorCode='" + errorCode + "'}";
    }
}
