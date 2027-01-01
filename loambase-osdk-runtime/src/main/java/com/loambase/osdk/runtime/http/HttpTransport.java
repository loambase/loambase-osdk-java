package com.loambase.osdk.runtime.http;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Pluggable HTTP transport SPI for {@link com.loambase.osdk.runtime.LoambaseClient}.
 *
 * <p>The default implementation {@link HttpUrlConnectionTransport} uses only standard JDK 8 APIs
 * with zero third-party HTTP dependencies. Callers may supply custom implementations backed by
 * OkHttp, Apache HttpClient, or Spring RestClient/WebClient.</p>
 */
public interface HttpTransport {

    /**
     * Executes an HTTP request and returns the full status code, headers, and UTF-8 response body.
     *
     * @param method  HTTP verb (e.g. {@code GET}, {@code POST}, {@code PUT}, {@code DELETE})
     * @param url     fully-qualified target URL
     * @param headers request headers (may be {@code null} or empty)
     * @param body    optional UTF-8 request payload (may be {@code null})
     * @return immutable HTTP response
     * @throws IOException on network or I/O failure
     */
    HttpResponse execute(String method, String url, Map<String, String> headers, String body) throws IOException;

    /**
     * Executes an HTTP request with an optional raw binary request payload (for example, presigned
     * media uploads via {@code PUT}).
     *
     * <p>The default implementation delegates to {@link #execute(String, String, Map, String)} for
     * full backward compatibility with custom single-method {@code HttpTransport} implementations.</p>
     *
     * @param method  HTTP verb (e.g. {@code PUT}, {@code POST}, {@code DELETE})
     * @param url     fully-qualified target URL
     * @param headers request headers (may be {@code null} or empty)
     * @param body    optional raw byte payload (may be {@code null})
     * @return immutable HTTP response
     * @throws IOException on network or I/O failure
     */
    default HttpResponse executeBytes(String method, String url, Map<String, String> headers, byte[] body)
            throws IOException {
        String textBody = body == null ? null : new String(body, StandardCharsets.UTF_8);
        return execute(method, url, headers, textBody);
    }
}
