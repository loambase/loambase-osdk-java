package com.loambase.osdk.runtime.media;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.loambase.osdk.runtime.LoambaseClient;
import com.loambase.osdk.runtime.error.LoambaseException;
import com.loambase.osdk.runtime.http.HttpResponse;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Client for Ontology-bound Media Asset endpoints:
 * listing bound assets, fetching presigned stream URLs, presigned 3-step upload
 * ({@code prepare -> PUT bytes -> commit}) with SHA-256 deduplication, and unbinding assets.
 */
public final class MediaClient {

    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();

    private final LoambaseClient client;

    public MediaClient(LoambaseClient client) {
        if (client == null) {
            throw new IllegalArgumentException("client must not be null");
        }
        this.client = client;
    }

    /**
     * Lists media assets bound to an ontology object instance.
     */
    public List<Map<String, Object>> list(String objectName, String primaryKey) {
        return list(objectName, primaryKey, null);
    }

    /**
     * Lists media assets bound to an ontology object instance, optionally filtered by {@code propertyApiName}.
     */
    public List<Map<String, Object>> list(String objectName, String primaryKey, String propertyApiName) {
        requireNonEmpty(objectName, "objectName");
        requireNonEmpty(primaryKey, "primaryKey");

        StringBuilder path = new StringBuilder("/api/v1/ontology/objects/")
                .append(LoambaseClient.urlEncodeSegment(objectName.trim()))
                .append("/instances/")
                .append(LoambaseClient.urlEncodeSegment(primaryKey.trim()))
                .append("/media");
        if (propertyApiName != null && !propertyApiName.trim().isEmpty()) {
            path.append("?propertyApiName=").append(LoambaseClient.urlEncodeQueryParam(propertyApiName.trim()));
        }

        JsonNode data = client.getJson(path.toString());
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        JsonNode arrayNode = null;
        if (data != null && data.isArray()) {
            arrayNode = data;
        } else if (data != null && data.isObject()) {
            if (data.has("records") && data.get("records").isArray()) {
                arrayNode = data.get("records");
            } else if (data.has("items") && data.get("items").isArray()) {
                arrayNode = data.get("items");
            }
        }
        if (arrayNode != null) {
            for (JsonNode item : arrayNode) {
                out.add(client.getObjectMapper().convertValue(item, new TypeReference<Map<String, Object>>() {}));
            }
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * Fetches a short-lived presigned stream/download URL for a media asset via
     * {@code GET /api/v1/media/{assetId}/stream-url}.
     */
    public Map<String, Object> getStreamUrl(String assetId) {
        requireNonEmpty(assetId, "assetId");
        String path = "/api/v1/media/" + LoambaseClient.urlEncodeSegment(assetId.trim()) + "/stream-url";
        return toMap(client.getJson(path));
    }

    /**
     * Requests a presigned upload URL or SHA-256 deduplication binding via
     * {@code POST /api/v1/media/upload:prepare}.
     */
    public Map<String, Object> prepareUpload(Map<String, Object> req) {
        Map<String, Object> payload = req != null ? req : Collections.<String, Object>emptyMap();
        return toMap(client.postJson("/api/v1/media/upload:prepare", payload));
    }

    /**
     * Commits a direct binary upload and triggers media indexing via
     * {@code POST /api/v1/media/{assetId}:commit}.
     */
    public Map<String, Object> commitUpload(String assetId, Map<String, Object> req) {
        requireNonEmpty(assetId, "assetId");
        String path = "/api/v1/media/" + LoambaseClient.urlEncodeSegment(assetId.trim()) + ":commit";
        Map<String, Object> payload = req != null ? req : Collections.<String, Object>emptyMap();
        return toMap(client.postJson(path, payload));
    }

    /**
     * Performs the complete SHA-256 deduplication-aware upload flow:
     * <ol>
     *   <li>Computes lowercase hex SHA-256 of {@code content}</li>
     *   <li>Calls {@link #prepareUpload(Map)}</li>
     *   <li>If {@code deduplicated == true}, returns the prepared response immediately</li>
     *   <li>Otherwise uploads raw bytes via HTTP {@code PUT} to {@code uploadUrl}</li>
     *   <li>Calls {@link #commitUpload(String, Map)} and returns the committed asset</li>
     * </ol>
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> upload(
            String objectName,
            String objectPk,
            String propertyApiName,
            String fileName,
            byte[] content,
            String mimeType,
            String caption) {
        requireNonEmpty(objectName, "objectName");
        requireNonEmpty(objectPk, "objectPk");
        requireNonEmpty(propertyApiName, "propertyApiName");
        requireNonEmpty(fileName, "fileName");
        if (content == null) {
            throw new IllegalArgumentException("content must not be null");
        }

        String effectiveMime = (mimeType == null || mimeType.trim().isEmpty())
                ? "application/octet-stream"
                : mimeType.trim();
        String sha256Hex = sha256Hex(content);

        Map<String, Object> prepareReq = new LinkedHashMap<String, Object>();
        prepareReq.put("fileName", fileName.trim());
        prepareReq.put("mimeType", effectiveMime);
        prepareReq.put("sizeBytes", Long.valueOf(content.length));
        prepareReq.put("contentSha256", sha256Hex);
        prepareReq.put("objectName", objectName.trim());
        prepareReq.put("objectPk", objectPk.trim());
        prepareReq.put("propertyApiName", propertyApiName.trim());
        prepareReq.put("sourceChannel", "SDK_JAVA");
        if (caption != null) {
            prepareReq.put("caption", caption);
        }

        Map<String, Object> prepared = prepareUpload(prepareReq);
        if (Boolean.TRUE.equals(prepared.get("deduplicated"))) {
            return prepared;
        }

        Object assetIdObj = prepared.get("assetId");
        Object uploadUrlObj = prepared.get("uploadUrl");
        String assetId = assetIdObj == null ? null : String.valueOf(assetIdObj);
        String uploadUrl = uploadUrlObj == null ? null : String.valueOf(uploadUrlObj);
        if (assetId == null || assetId.trim().isEmpty()) {
            throw new LoambaseException("Media prepareUpload response missing assetId", 500, "MEDIA_PREPARE_INVALID", null);
        }
        if (uploadUrl == null || uploadUrl.trim().isEmpty()) {
            throw new LoambaseException("Media prepareUpload response missing uploadUrl", 500, "MEDIA_PREPARE_INVALID", null);
        }

        String targetUrl = uploadUrl.trim();
        if (!targetUrl.startsWith("http://") && !targetUrl.startsWith("https://")) {
            targetUrl = client.getBaseUrl() + (targetUrl.startsWith("/") ? targetUrl : "/" + targetUrl);
        }

        Map<String, String> uploadHeaders = new LinkedHashMap<String, String>();
        boolean hasContentType = false;
        Object requiredHeadersObj = prepared.get("requiredHeaders");
        if (requiredHeadersObj instanceof Map) {
            Map<Object, Object> reqHeaders = (Map<Object, Object>) requiredHeadersObj;
            for (Map.Entry<Object, Object> entry : reqHeaders.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    String k = String.valueOf(entry.getKey());
                    uploadHeaders.put(k, String.valueOf(entry.getValue()));
                    if ("content-type".equals(k.toLowerCase(Locale.ROOT))) {
                        hasContentType = true;
                    }
                }
            }
        }
        if (!hasContentType) {
            uploadHeaders.put("Content-Type", effectiveMime);
        }

        try {
            HttpResponse putResp = client.getTransport().executeBytes("PUT", targetUrl, uploadHeaders, content);
            if (!putResp.isSuccessful()) {
                throw new LoambaseException(
                        "Media binary upload failed with HTTP " + putResp.getStatusCode(),
                        putResp.getStatusCode(),
                        "MEDIA_UPLOAD_FAILED",
                        putResp.getFirstHeader("X-Trace-Id"),
                        null,
                        putResp.getBody());
            }
        } catch (LoambaseException e) {
            throw e;
        } catch (IOException e) {
            throw new LoambaseException(
                    "I/O failure uploading media binary to presigned URL: " + e.getMessage(),
                    0,
                    "IO_ERROR",
                    e);
        }

        Map<String, Object> commitReq = new LinkedHashMap<String, Object>();
        commitReq.put("objectName", objectName.trim());
        commitReq.put("objectPk", objectPk.trim());
        commitReq.put("propertyApiName", propertyApiName.trim());
        commitReq.put("sourceChannel", "SDK_JAVA");
        if (caption != null) {
            commitReq.put("caption", caption);
        }
        return commitUpload(assetId, commitReq);
    }

    /**
     * Unbinds a media asset from an ontology object instance via
     * {@code DELETE /api/v1/ontology/objects/{objectName}/instances/{pk}/media/{bindingId}}.
     */
    public void unbind(String objectName, String primaryKey, String bindingId) {
        requireNonEmpty(objectName, "objectName");
        requireNonEmpty(primaryKey, "primaryKey");
        requireNonEmpty(bindingId, "bindingId");
        String path = "/api/v1/ontology/objects/"
                + LoambaseClient.urlEncodeSegment(objectName.trim())
                + "/instances/"
                + LoambaseClient.urlEncodeSegment(primaryKey.trim())
                + "/media/"
                + LoambaseClient.urlEncodeSegment(bindingId.trim());
        client.deleteJson(path);
    }

    private Map<String, Object> toMap(JsonNode data) {
        if (data == null || data.isNull() || !data.isObject()) {
            return Collections.<String, Object>emptyMap();
        }
        return client.getObjectMapper().convertValue(data, new TypeReference<Map<String, Object>>() {});
    }

    private static void requireNonEmpty(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be null or empty");
        }
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            char[] hex = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                hex[i * 2] = HEX_CHARS[v >>> 4];
                hex[i * 2 + 1] = HEX_CHARS[v & 0x0F];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 MessageDigest not available", e);
        }
    }
}
