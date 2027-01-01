package com.loambase.osdk.runtime;

import java.util.Map;

/**
 * Observability hook for inspecting outbound LoamBase OSDK HTTP requests, responses, and failures
 * (e.g. for metrics, structured logging, or OpenTelemetry spans).
 */
public interface RequestObserver {

    /**
     * Invoked immediately before each HTTP attempt is sent.
     */
    default void onRequest(String method, String path, Map<String, String> headers) {
    }

    /**
     * Invoked when an HTTP response is received from the transport.
     */
    default void onResponse(String method, String path, int statusCode, long durationMs, String traceId) {
    }

    /**
     * Invoked when a transport {@link java.io.IOException} or API error occurs.
     */
    default void onError(String method, String path, Throwable error, long durationMs) {
    }
}
