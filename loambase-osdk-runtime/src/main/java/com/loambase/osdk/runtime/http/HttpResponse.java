package com.loambase.osdk.runtime.http;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Immutable HTTP response returned by an {@link HttpTransport}.
 */
public final class HttpResponse {

    private final int statusCode;
    private final Map<String, List<String>> headers;
    private final String body;

    public HttpResponse(int statusCode, Map<String, List<String>> headers, String body) {
        this.statusCode = statusCode;
        Map<String, List<String>> normalized = new LinkedHashMap<String, List<String>>();
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                List<String> values = entry.getValue() == null
                        ? Collections.<String>emptyList()
                        : Collections.unmodifiableList(new ArrayList<String>(entry.getValue()));
                normalized.put(entry.getKey(), values);
            }
        }
        this.headers = Collections.unmodifiableMap(normalized);
        this.body = body == null ? "" : body;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public Map<String, List<String>> getHeaders() {
        return headers;
    }

    public String getBody() {
        return body;
    }

    public boolean isSuccessful() {
        return statusCode >= 200 && statusCode < 300;
    }

    /**
     * Case-insensitive lookup for the first value of a response header.
     */
    public String getFirstHeader(String name) {
        if (name == null) {
            return null;
        }
        String target = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).equals(target) && !entry.getValue().isEmpty()) {
                return entry.getValue().get(0);
            }
        }
        return null;
    }
}
