package com.loambase.osdk.runtime.error;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unchecked exception raised when a LoamBase Foundry API request fails or returns an error envelope.
 */
public class LoambaseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int statusCode;
    private final String errorCode;
    private final String traceId;
    private final Map<String, Object> details;
    private final List<Object> detailItems;
    private final String rawBody;

    public LoambaseException(String message, int statusCode, String errorCode, Throwable cause) {
        this(message, statusCode, errorCode, null, null, null, null, cause);
    }

    public LoambaseException(
            String message,
            int statusCode,
            String errorCode,
            String traceId,
            Map<String, Object> details,
            String rawBody) {
        this(message, statusCode, errorCode, traceId, details, null, rawBody, null);
    }

    public LoambaseException(
            String message,
            int statusCode,
            String errorCode,
            String traceId,
            Map<String, Object> details,
            String rawBody,
            Throwable cause) {
        this(message, statusCode, errorCode, traceId, details, null, rawBody, cause);
    }

    public LoambaseException(
            String message,
            int statusCode,
            String errorCode,
            String traceId,
            Map<String, Object> details,
            List<Object> detailItems,
            String rawBody,
            Throwable cause) {
        super(formatMessage(message, statusCode, errorCode, traceId), cause);
        this.statusCode = statusCode;
        this.errorCode = errorCode;
        this.traceId = traceId;
        this.details = details == null
                ? Collections.<String, Object>emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<String, Object>(details));
        this.detailItems = detailItems == null
                ? Collections.<Object>emptyList()
                : Collections.unmodifiableList(new ArrayList<Object>(detailItems));
        this.rawBody = rawBody;
    }

    private static String formatMessage(String message, int statusCode, String errorCode, String traceId) {
        StringBuilder sb = new StringBuilder();
        if (message != null && !message.trim().isEmpty()) {
            sb.append(message);
        } else {
            sb.append("LoamBase API error");
        }
        sb.append(" [status=").append(statusCode);
        if (errorCode != null && !errorCode.trim().isEmpty()) {
            sb.append(", code=").append(errorCode);
        }
        if (traceId != null && !traceId.trim().isEmpty()) {
            sb.append(", traceId=").append(traceId);
        }
        sb.append(']');
        return sb.toString();
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getTraceId() {
        return traceId;
    }

    public Map<String, Object> getDetails() {
        return details;
    }

    /**
     * Returns structured validation error items when the server returned {@code error.details} as a JSON array.
     */
    public List<Object> getDetailItems() {
        return detailItems;
    }

    public String getRawBody() {
        return rawBody;
    }

    public boolean isUnauthorized() {
        return statusCode == 401;
    }

    public boolean isForbidden() {
        return statusCode == 403;
    }

    public boolean isNotFound() {
        return statusCode == 404;
    }

    public boolean isConflict() {
        return statusCode == 409;
    }

    public boolean isServerError() {
        return statusCode >= 500;
    }

    public boolean isRetryable() {
        return statusCode == 408 || statusCode == 429 || statusCode == 502 || statusCode == 503 || statusCode == 504;
    }

    public String getFixHint() {
        String codeUpper = errorCode == null ? "" : errorCode.toUpperCase();
        String msg = getMessage() == null ? "" : getMessage();
        String msgLower = msg.toLowerCase();
        if (statusCode == 401 || "UNAUTHORIZED".equals(codeUpper)) {
            return "Authentication token is missing, invalid, or expired. Refresh credentials or run `osdk init`.";
        }
        if (statusCode == 403 || codeUpper.contains("FORBIDDEN")) {
            return "Principal lacks RBAC/RLS permission for this operation. Check policies with `osdk permission ls`.";
        }
        if (statusCode == 409 || codeUpper.contains("CONFLICT")) {
            if (msgLower.contains("draft") || msgLower.contains("publish") || msg.contains("未发布") || msg.contains("状态不允许")) {
                return "Target ontology object is in DRAFT state. Publish it first via `osdk schema publish <object>`.";
            }
            return "Write conflict or duplicate Idempotency-Key. Re-read latest state or pass a fresh Idempotency-Key.";
        }
        if (statusCode == 404 || "NOT_FOUND".equals(codeUpper)) {
            return "Target object, primary key, action, or function was not found. Verify apiName in `.loambase/ontology-manifest.json`.";
        }
        if (statusCode == 400 || statusCode == 422) {
            return "Request validation failed. Check field wire names, required inputs, and BigDecimal precision in `.loambase/ontology-manifest.json`.";
        }
        if (isRetryable()) {
            return "Transient HTTP " + statusCode + " error. Safe reads and writes with an Idempotency-Key can be retried with backoff.";
        }
        return null;
    }

    public String getSuggestedCommand() {
        String codeUpper = errorCode == null ? "" : errorCode.toUpperCase();
        String msg = getMessage() == null ? "" : getMessage();
        String msgLower = msg.toLowerCase();
        if (statusCode == 401 || "UNAUTHORIZED".equals(codeUpper)) {
            return "osdk init";
        }
        if (statusCode == 403 || codeUpper.contains("FORBIDDEN")) {
            return "osdk permission ls";
        }
        if (statusCode == 409 && (msgLower.contains("draft") || msgLower.contains("publish") || msg.contains("未发布") || msg.contains("状态不允许"))) {
            return "osdk schema publish <object>";
        }
        if (statusCode == 404 || "NOT_FOUND".equals(codeUpper)) {
            return "osdk schema ls --json";
        }
        if (statusCode == 400 || statusCode == 422) {
            return "osdk verify . --json";
        }
        return null;
    }
}
