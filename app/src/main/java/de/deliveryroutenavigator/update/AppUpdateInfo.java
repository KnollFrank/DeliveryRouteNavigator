package de.deliveryroutenavigator.update;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Parsed representation of {@code update.json} published alongside a GitHub Release APK.
 */
public record AppUpdateInfo(
        int versionCode,
        @NonNull String versionName,
        @NonNull String apkUrl,
        @NonNull String sha256,
        long sizeBytes,
        @Nullable String changelog,
        int minSdk) {

    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    public AppUpdateInfo {
        if (versionCode <= 0) {
            throw new IllegalArgumentException("versionCode must be positive: " + versionCode);
        }
        versionName = requireNonBlank(versionName, "versionName");
        apkUrl = validateApkUrl(apkUrl);
        sha256 = normalizeAndValidateSha256(sha256);
        sizeBytes = Math.max(0L, sizeBytes);
        changelog = normalizeOptionalText(changelog);
        minSdk = Math.max(1, minSdk);
    }

    public boolean isNewerThan(final int currentVersionCode) {
        return versionCode > currentVersionCode;
    }

    public boolean isCompatibleWithSdk(final int deviceSdkInt) {
        return deviceSdkInt >= minSdk;
    }

    @NonNull
    public static AppUpdateInfo parseJson(@NonNull final String json) {
        final Map<String, Object> root = new MiniJsonParser(json).parseObject();
        final int versionCode = requirePositiveInt(root, "versionCode");
        final String versionName = requireString(root, "versionName");
        final String apkUrl = requireString(root, "apkUrl");
        final String sha256 = requireString(root, "sha256");
        final long sizeBytes = optionalLong(root, "sizeBytes", 0L);
        final String changelog = optionalString(root, "changelog");
        final int minSdk = optionalInt(root, "minSdk", 1);
        return new AppUpdateInfo(versionCode, versionName, apkUrl, sha256, sizeBytes, changelog, minSdk);
    }

    @NonNull
    private static String requireNonBlank(@Nullable final String value, @NonNull final String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("Missing or blank field: " + fieldName);
        }
        return value.trim();
    }

    @NonNull
    private static String validateApkUrl(@Nullable final String rawUrl) {
        final String trimmed = requireNonBlank(rawUrl, "apkUrl");
        final URI uri;
        try {
            uri = new URI(trimmed);
        } catch (final URISyntaxException exception) {
            throw new IllegalArgumentException("Invalid apkUrl: " + trimmed, exception);
        }
        final String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        final String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
        final boolean isHttps = "https".equals(scheme) && !host.isEmpty();
        final boolean isLocalHttp = "http".equals(scheme)
                && ("localhost".equals(host) || "127.0.0.1".equals(host) || "10.0.2.2".equals(host));
        if (!isHttps && !isLocalHttp) {
            throw new IllegalArgumentException("apkUrl must use HTTPS: " + trimmed);
        }
        return trimmed;
    }

    @NonNull
    private static String normalizeAndValidateSha256(@Nullable final String rawHash) {
        final String normalized = requireNonBlank(rawHash, "sha256").toLowerCase(Locale.ROOT);
        if (!SHA256_HEX_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid sha256 hash");
        }
        return normalized;
    }

    @Nullable
    private static String normalizeOptionalText(@Nullable final String text) {
        if (text == null) {
            return null;
        }
        final String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static int requirePositiveInt(@NonNull final Map<String, Object> root, @NonNull final String key) {
        final Object value = root.get(key);
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("Missing numeric field: " + key);
        }
        final long longValue = number.longValue();
        if (longValue <= 0 || longValue > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid integer value for " + key + ": " + longValue);
        }
        return (int) longValue;
    }

    private static int optionalInt(
            @NonNull final Map<String, Object> root,
            @NonNull final String key,
            final int defaultValue) {
        final Object value = root.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("Expected numeric field: " + key);
        }
        return number.intValue();
    }

    private static long optionalLong(
            @NonNull final Map<String, Object> root,
            @NonNull final String key,
            final long defaultValue) {
        final Object value = root.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("Expected numeric field: " + key);
        }
        return number.longValue();
    }

    @NonNull
    private static String requireString(@NonNull final Map<String, Object> root, @NonNull final String key) {
        final Object value = root.get(key);
        if (!(value instanceof String str)) {
            throw new IllegalArgumentException("Missing string field: " + key);
        }
        return str;
    }

    @Nullable
    private static String optionalString(@NonNull final Map<String, Object> root, @NonNull final String key) {
        final Object value = root.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String str)) {
            throw new IllegalArgumentException("Expected string field: " + key);
        }
        return str;
    }

    /**
     * Minimal, pure-Java JSON parser so {@link AppUpdateInfo#parseJson(String)} can run
     * in JVM unit tests without depending on Android's {@code org.json} stubs.
     */
    private static final class MiniJsonParser {

        private final String input;
        private int pos;

        MiniJsonParser(@NonNull final String input) {
            this.input = input;
        }

        @NonNull
        Map<String, Object> parseObject() {
            skipWhitespace();
            final Map<String, Object> result = readObject();
            skipWhitespace();
            if (pos != input.length()) {
                throw new IllegalArgumentException("Unexpected trailing JSON content at index " + pos);
            }
            return result;
        }

        @NonNull
        private Map<String, Object> readObject() {
            expect('{');
            final Map<String, Object> map = new LinkedHashMap<>();
            skipWhitespace();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                final String key = readString();
                skipWhitespace();
                expect(':');
                skipWhitespace();
                final Object value = readValue();
                map.put(key, value);
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek('}')) {
                    pos++;
                    return map;
                }
                throw new IllegalArgumentException("Expected ',' or '}' at index " + pos);
            }
        }

        @Nullable
        private Object readValue() {
            skipWhitespace();
            if (pos >= input.length()) {
                throw new IllegalArgumentException("Unexpected end of JSON");
            }
            final char c = input.charAt(pos);
            if (c == '"') {
                return readString();
            }
            if (c == '{') {
                return readObject();
            }
            if (c == '[') {
                skipArray();
                return null;
            }
            if (c == 't' && input.startsWith("true", pos)) {
                pos += 4;
                return Boolean.TRUE;
            }
            if (c == 'f' && input.startsWith("false", pos)) {
                pos += 5;
                return Boolean.FALSE;
            }
            if (c == 'n' && input.startsWith("null", pos)) {
                pos += 4;
                return null;
            }
            if (c == '-' || (c >= '0' && c <= '9')) {
                return readNumber();
            }
            throw new IllegalArgumentException("Unexpected JSON token at index " + pos + ": " + c);
        }

        private void skipArray() {
            expect('[');
            skipWhitespace();
            if (peek(']')) {
                pos++;
                return;
            }
            while (true) {
                skipWhitespace();
                readValue();
                skipWhitespace();
                if (peek(',')) {
                    pos++;
                    continue;
                }
                if (peek(']')) {
                    pos++;
                    return;
                }
                throw new IllegalArgumentException("Expected ',' or ']' at index " + pos);
            }
        }

        @NonNull
        private String readString() {
            expect('"');
            final StringBuilder sb = new StringBuilder();
            while (pos < input.length()) {
                final char c = input.charAt(pos++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c == '\\') {
                    if (pos >= input.length()) {
                        throw new IllegalArgumentException("Unterminated escape sequence");
                    }
                    final char escaped = input.charAt(pos++);
                    switch (escaped) {
                        case '"', '\\', '/' -> sb.append(escaped);
                        case 'b' -> sb.append('\b');
                        case 'f' -> sb.append('\f');
                        case 'n' -> sb.append('\n');
                        case 'r' -> sb.append('\r');
                        case 't' -> sb.append('\t');
                        case 'u' -> {
                            if (pos + 4 > input.length()) {
                                throw new IllegalArgumentException("Incomplete unicode escape");
                            }
                            final String hex = input.substring(pos, pos + 4);
                            pos += 4;
                            sb.append((char) Integer.parseInt(hex, 16));
                        }
                        default ->
                                throw new IllegalArgumentException("Invalid escape: \\" + escaped);
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        @NonNull
        private Number readNumber() {
            final int start = pos;
            if (peek('-')) {
                pos++;
            }
            boolean isFloat = false;
            while (pos < input.length()) {
                final char c = input.charAt(pos);
                if (c >= '0' && c <= '9') {
                    pos++;
                } else if (c == '.' || c == 'e' || c == 'E' || c == '+' || c == '-') {
                    isFloat = true;
                    pos++;
                } else {
                    break;
                }
            }
            final String token = input.substring(start, pos);
            try {
                return isFloat ? Double.parseDouble(token) : Long.parseLong(token);
            } catch (final NumberFormatException exception) {
                throw new IllegalArgumentException("Invalid JSON number: " + token, exception);
            }
        }

        private void skipWhitespace() {
            while (pos < input.length()) {
                final char c = input.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    pos++;
                } else {
                    break;
                }
            }
        }

        private boolean peek(final char expected) {
            return pos < input.length() && input.charAt(pos) == expected;
        }

        private void expect(final char expected) {
            if (!peek(expected)) {
                throw new IllegalArgumentException("Expected '" + expected + "' at index " + pos);
            }
            pos++;
        }
    }
}
