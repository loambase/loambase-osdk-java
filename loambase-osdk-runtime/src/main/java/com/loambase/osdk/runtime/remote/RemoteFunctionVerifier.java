package com.loambase.osdk.runtime.remote;

import com.loambase.osdk.runtime.error.LoambaseException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Verifies LoamBase Remote External Function webhook signatures ({@code X-Loambase-Timestamp} and
 * {@code X-Loambase-Signature: sha256=<hex>}) using {@code HmacSHA256} and constant-time
 * {@link MessageDigest#isEqual(byte[], byte[])} comparison.
 */
public final class RemoteFunctionVerifier {

    public static final String HEADER_TIMESTAMP = "X-Loambase-Timestamp";
    public static final String HEADER_SIGNATURE = "X-Loambase-Signature";
    public static final String SIGNATURE_PREFIX = "sha256=";
    public static final long DEFAULT_MAX_SKEW_SECONDS = 300L;

    private static final char[] HEX_LOWER = "0123456789abcdef".toCharArray();

    private final byte[] secretBytes;
    private final long maxSkewSeconds;
    private final Clock clock;

    public RemoteFunctionVerifier(String secret) {
        this(secret, DEFAULT_MAX_SKEW_SECONDS, Clock.systemUTC());
    }

    public RemoteFunctionVerifier(String secret, long maxSkewSeconds) {
        this(secret, maxSkewSeconds, Clock.systemUTC());
    }

    public RemoteFunctionVerifier(String secret, long maxSkewSeconds, Clock clock) {
        if (secret == null || secret.trim().isEmpty()) {
            throw new IllegalArgumentException("secret must not be null or empty");
        }
        if (maxSkewSeconds < 0L) {
            throw new IllegalArgumentException("maxSkewSeconds must be >= 0");
        }
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.maxSkewSeconds = maxSkewSeconds;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public long getMaxSkewSeconds() {
        return maxSkewSeconds;
    }

    /**
     * Computes {@code sha256=<lowercase-hex>} over {@code timestamp + "." + rawBody}.
     */
    public String sign(String timestamp, String rawBody) {
        if (timestamp == null || timestamp.trim().isEmpty()) {
            throw new IllegalArgumentException("timestamp must not be null or empty");
        }
        String body = rawBody == null ? "" : rawBody;
        String canonical = timestamp.trim() + "." + body;
        return SIGNATURE_PREFIX + hmacSha256Hex(canonical.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Computes {@code sha256=<lowercase-hex>} over {@code timestamp + "."} concatenated with {@code rawBody}.
     */
    public String sign(String timestamp, byte[] rawBody) {
        return sign(timestamp, rawBody == null ? "" : new String(rawBody, StandardCharsets.UTF_8));
    }

    /**
     * Verifies {@code X-Loambase-Timestamp} (including replay-window check when {@code maxSkewSeconds > 0})
     * and {@code X-Loambase-Signature: sha256=<hex>} in constant time.
     */
    public boolean verify(String timestampHeader, String signatureHeader, String rawBody) {
        if (timestampHeader == null || signatureHeader == null) {
            return false;
        }
        String ts = timestampHeader.trim();
        String sig = signatureHeader.trim();
        if (ts.isEmpty() || !sig.startsWith(SIGNATURE_PREFIX)) {
            return false;
        }
        long tsSeconds;
        try {
            long parsed = Long.parseLong(ts);
            tsSeconds = Math.abs(parsed) > 1_000_000_000_000L ? (parsed / 1000L) : parsed;
        } catch (NumberFormatException e) {
            return false;
        }

        if (maxSkewSeconds > 0L) {
            long nowSeconds = clock.instant().getEpochSecond();
            if (Math.abs(nowSeconds - tsSeconds) > maxSkewSeconds) {
                return false;
            }
        }

        String expected = sign(ts, rawBody);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Byte-array convenience overload for {@link #verify(String, String, String)}.
     */
    public boolean verify(String timestampHeader, String signatureHeader, byte[] rawBody) {
        return verify(
                timestampHeader,
                signatureHeader,
                rawBody == null ? "" : new String(rawBody, StandardCharsets.UTF_8));
    }

    /**
     * Case-insensitively extracts {@code X-Loambase-Timestamp} and {@code X-Loambase-Signature}
     * from {@code headers} and verifies {@code rawBody}.
     */
    public boolean verify(Map<String, String> headers, String rawBody) {
        String ts = findHeaderIgnoreCase(headers, HEADER_TIMESTAMP);
        String sig = findHeaderIgnoreCase(headers, HEADER_SIGNATURE);
        return verify(ts, sig, rawBody);
    }

    /**
     * Verifies headers and body, throwing a {@link LoambaseException} (HTTP 401, {@code INVALID_SIGNATURE})
     * when verification fails.
     */
    public void verifyOrThrow(Map<String, String> headers, String rawBody) {
        if (!verify(headers, rawBody)) {
            throw new LoambaseException(
                    "Invalid or expired LoamBase remote function signature",
                    401,
                    "INVALID_SIGNATURE",
                    null,
                    null,
                    null);
        }
    }

    private String hmacSha256Hex(byte[] payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] digest = mac.doFinal(payload);
            char[] hex = new char[digest.length * 2];
            for (int i = 0; i < digest.length; i++) {
                int v = digest[i] & 0xFF;
                hex[i * 2] = HEX_LOWER[v >>> 4];
                hex[i * 2 + 1] = HEX_LOWER[v & 0x0F];
            }
            return new String(hex);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 not available", e);
        }
    }

    static String findHeaderIgnoreCase(Map<String, String> headers, String name) {
        if (headers == null || name == null) {
            return null;
        }
        String target = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).equals(target)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
