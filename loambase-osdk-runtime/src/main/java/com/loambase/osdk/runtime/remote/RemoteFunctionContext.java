package com.loambase.osdk.runtime.remote;

import java.util.Objects;

/**
 * Immutable execution context passed to LoamBase Remote External Function handlers.
 */
public final class RemoteFunctionContext {

    private final String apiName;
    private final String objectName;
    private final String primaryKey;
    private final String traceId;
    private final String traceparent;

    public RemoteFunctionContext(
            String apiName,
            String objectName,
            String primaryKey,
            String traceId,
            String traceparent) {
        this.apiName = apiName;
        this.objectName = objectName;
        this.primaryKey = primaryKey;
        this.traceId = traceId;
        this.traceparent = traceparent;
    }

    public static Builder builder() {
        return new Builder();
    }

    public String getApiName() {
        return apiName;
    }

    public String getObjectName() {
        return objectName;
    }

    public String getPrimaryKey() {
        return primaryKey;
    }

    public String getTraceId() {
        return traceId;
    }

    public String getTraceparent() {
        return traceparent;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof RemoteFunctionContext)) {
            return false;
        }
        RemoteFunctionContext that = (RemoteFunctionContext) o;
        return Objects.equals(apiName, that.apiName)
                && Objects.equals(objectName, that.objectName)
                && Objects.equals(primaryKey, that.primaryKey)
                && Objects.equals(traceId, that.traceId)
                && Objects.equals(traceparent, that.traceparent);
    }

    @Override
    public int hashCode() {
        return Objects.hash(apiName, objectName, primaryKey, traceId, traceparent);
    }

    @Override
    public String toString() {
        return "RemoteFunctionContext{apiName='" + apiName + '\''
                + ", objectName='" + objectName + '\''
                + ", primaryKey='" + primaryKey + '\''
                + ", traceId='" + traceId + '\''
                + ", traceparent='" + traceparent + "'}";
    }

    public static final class Builder {
        private String apiName;
        private String objectName;
        private String primaryKey;
        private String traceId;
        private String traceparent;

        public Builder apiName(String apiName) {
            this.apiName = apiName;
            return this;
        }

        public Builder objectName(String objectName) {
            this.objectName = objectName;
            return this;
        }

        public Builder primaryKey(String primaryKey) {
            this.primaryKey = primaryKey;
            return this;
        }

        public Builder traceId(String traceId) {
            this.traceId = traceId;
            return this;
        }

        public Builder traceparent(String traceparent) {
            this.traceparent = traceparent;
            return this;
        }

        public RemoteFunctionContext build() {
            return new RemoteFunctionContext(apiName, objectName, primaryKey, traceId, traceparent);
        }
    }
}
