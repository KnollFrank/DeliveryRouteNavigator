package de.deliveryroutenavigator.organicmaps.downloader;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Immutable catalog of map IDs hosted by a custom OrganicMaps download server.
 * Supports both {@code available_maps.json} and OrganicMaps {@code countries.json} payloads.
 */
public final class ServerMapCatalog {

    private static final String COUNTRIES_ROOT_ID = "Countries";
    private static final Set<String> WORLD_MAP_IDS = Set.of("World", "WorldCoasts");

    private final long version;
    private final Set<String> hostedLeafIds;
    private final Set<String> visibleNodeIds;
    private final Map<String, List<String>> groupToLeafIds;
    private final Map<String, Long> leafSizes;

    private ServerMapCatalog(final long version,
                             @NonNull final Set<String> hostedLeafIds,
                             @NonNull final Set<String> visibleNodeIds,
                             @NonNull final Map<String, List<String>> groupToLeafIds,
                             @NonNull final Map<String, Long> leafSizes) {
        this.version = version;
        this.hostedLeafIds = Collections.unmodifiableSet(hostedLeafIds);
        this.visibleNodeIds = Collections.unmodifiableSet(visibleNodeIds);
        this.groupToLeafIds = Collections.unmodifiableMap(groupToLeafIds);
        this.leafSizes = Collections.unmodifiableMap(leafSizes);
    }

    @NonNull
    public static String buildVersionCatalogUrl(@NonNull final String serverBaseUrl,
                                                @NonNull final String dataVersion) {
        return buildVersionAssetUrl(serverBaseUrl, dataVersion, "available_maps.json");
    }

    @NonNull
    public static String buildFallbackCatalogUrl(@NonNull final String serverBaseUrl) {
        return buildLatestCatalogUrl(serverBaseUrl);
    }

    @NonNull
    public static String buildLatestCatalogUrl(@NonNull final String serverBaseUrl) {
        return buildLatestAssetUrl(serverBaseUrl, "available_maps.json", "maps/available_maps.json");
    }

    @NonNull
    public static String buildVersionCountriesUrl(@NonNull final String serverBaseUrl,
                                                  @NonNull final String dataVersion) {
        return buildVersionAssetUrl(serverBaseUrl, dataVersion, "countries.json");
    }

    @NonNull
    public static String buildLatestCountriesUrl(@NonNull final String serverBaseUrl) {
        return buildLatestAssetUrl(serverBaseUrl, "countries.json", "maps/countries.json");
    }

    @NonNull
    public static String buildDataVersionUrl(@NonNull final String serverBaseUrl) {
        return buildLatestAssetUrl(serverBaseUrl, "data_version.json", "data_version.json");
    }

    @NonNull
    private static String buildVersionAssetUrl(@NonNull final String serverBaseUrl,
                                               @NonNull final String dataVersion,
                                               @NonNull final String fileName) {
        final GitHubReleasesTarget ghTarget = parseGitHubReleasesTarget(serverBaseUrl);
        if (ghTarget != null) {
            if (ghTarget.pinnedTag() != null) {
                return ensureTrailingSlash(serverBaseUrl) + fileName;
            }
            return ensureTrailingSlash(serverBaseUrl) + "maps-" + dataVersion + "/" + fileName;
        }
        return ensureTrailingSlash(serverBaseUrl) + "maps/" + dataVersion + "/" + fileName;
    }

    @NonNull
    private static String buildLatestAssetUrl(@NonNull final String serverBaseUrl,
                                              @NonNull final String ghAssetName,
                                              @NonNull final String genericRelativePath) {
        final GitHubReleasesTarget ghTarget = parseGitHubReleasesTarget(serverBaseUrl);
        if (ghTarget != null) {
            if (ghTarget.pinnedTag() != null) {
                return ensureTrailingSlash(serverBaseUrl) + ghAssetName;
            }
            return ghTarget.scheme() + "://github.com/" + ghTarget.owner() + "/" + ghTarget.repo()
                    + "/releases/latest/download/" + ghAssetName;
        }
        return ensureTrailingSlash(serverBaseUrl) + genericRelativePath;
    }

    @Nullable
    private static GitHubReleasesTarget parseGitHubReleasesTarget(@NonNull final String serverBaseUrl) {
        try {
            final URI uri = URI.create(serverBaseUrl.trim());
            final String host = uri.getHost();
            final String scheme = uri.getScheme();
            if (host == null || scheme == null || !"github.com".equals(host.toLowerCase(Locale.US))) {
                return null;
            }
            final String path = uri.getPath();
            if (path == null) {
                return null;
            }
            final List<String> segments = new ArrayList<>();
            for (final String segment : path.split("/")) {
                if (!segment.isEmpty()) {
                    segments.add(segment);
                }
            }
            if ((segments.size() != 4 && segments.size() != 5)
                    || !"releases".equals(segments.get(2))
                    || !"download".equals(segments.get(3))) {
                return null;
            }
            final String pinnedTag = segments.size() == 5 ? segments.get(4) : null;
            return new GitHubReleasesTarget(scheme.toLowerCase(Locale.US), segments.get(0), segments.get(1), pinnedTag);
        } catch (final IllegalArgumentException ignored) {
            return null;
        }
    }

    private record GitHubReleasesTarget(@NonNull String scheme,
                                        @NonNull String owner,
                                        @NonNull String repo,
                                        @Nullable String pinnedTag) {
    }

    @NonNull
    private static String ensureTrailingSlash(@NonNull final String url) {
        return url.endsWith("/") ? url : url + "/";
    }

    @NonNull
    public static ServerMapCatalog parse(@NonNull final String json) {
        final Object parsed = new JsonParser(json).parse();
        if (!(parsed instanceof Map<?, ?> root)) {
            throw new IllegalArgumentException("Catalog root must be a JSON object");
        }

        if (root.containsKey("maps")) {
            return parseAvailableMapsCatalog(root);
        }
        if (root.containsKey("g")) {
            return parseCountriesTreeCatalog(root);
        }
        throw new IllegalArgumentException("Unsupported map catalog format");
    }

    /**
     * Parses OrganicMaps {@code data_version.json} (e.g. {@code [{"0": 261227}]})
     * and returns the highest positive data version, or {@code 0} if invalid.
     */
    public static long parseDataVersion(@NonNull final String json) {
        try {
            final Object parsed = new JsonParser(json).parse();
            if (!(parsed instanceof List<?> items)) {
                return 0L;
            }
            long maxVersion = 0L;
            for (final Object item : items) {
                if (!(item instanceof Map<?, ?> entry)) {
                    continue;
                }
                for (final Map.Entry<?, ?> pair : entry.entrySet()) {
                    if (!(pair.getKey() instanceof String key)) {
                        continue;
                    }
                    try {
                        Long.parseLong(key);
                    } catch (final NumberFormatException ignored) {
                        continue;
                    }
                    final long version = asLong(pair.getValue(), 0L);
                    if (version > maxVersion) {
                        maxVersion = version;
                    }
                }
            }
            return maxVersion;
        } catch (final IllegalArgumentException ignored) {
            return 0L;
        }
    }

    /**
     * Extracts and validates the positive data version {@code "v"} from a {@code countries.json} payload.
     * Returns {@code 0} if the payload is not a valid {@code countries.json} tree.
     */
    public static long parseCountriesVersion(@NonNull final String json) {
        try {
            final Object parsed = new JsonParser(json).parse();
            if (!(parsed instanceof Map<?, ?> root)) {
                return 0L;
            }
            final long version = asLong(root.get("v"), 0L);
            if (version <= 0L) {
                return 0L;
            }
            final Object rawChildren = root.get("g");
            if (!(rawChildren instanceof List<?> children) || children.isEmpty()) {
                return 0L;
            }
            return version;
        } catch (final IllegalArgumentException ignored) {
            return 0L;
        }
    }

    @NonNull
    private static ServerMapCatalog parseAvailableMapsCatalog(@NonNull final Map<?, ?> root) {
        final long version = asLong(root.get("version"), 0L);
        final Object rawMaps = root.get("maps");
        if (!(rawMaps instanceof List<?> mapsList)) {
            throw new IllegalArgumentException("Catalog 'maps' field must be an array");
        }

        final Set<String> hostedLeaves = new LinkedHashSet<>();
        final Set<String> visibleNodes = new LinkedHashSet<>();
        final Map<String, Set<String>> groupToLeavesMutable = new LinkedHashMap<>();
        final Map<String, Long> sizes = new LinkedHashMap<>();

        for (final Object item : mapsList) {
            if (!(item instanceof Map<?, ?> entry)) {
                continue;
            }
            final String id = asNonEmptyString(entry.get("id"));
            if (id == null || WORLD_MAP_IDS.contains(id)) {
                continue;
            }
            hostedLeaves.add(id);
            visibleNodes.add(id);

            final long size = asLong(entry.get("size"), -1L);
            if (size >= 0L) {
                sizes.put(id, size);
            }

            final Object rawAncestors = entry.get("ancestors");
            if (rawAncestors instanceof List<?> ancestorsList) {
                for (final Object rawAncestor : ancestorsList) {
                    final String ancestorId = asNonEmptyString(rawAncestor);
                    if (ancestorId != null && !COUNTRIES_ROOT_ID.equals(ancestorId)) {
                        visibleNodes.add(ancestorId);
                        groupToLeavesMutable
                                .computeIfAbsent(ancestorId, ignored -> new LinkedHashSet<>())
                                .add(id);
                    }
                }
            }
        }

        return new ServerMapCatalog(
                version,
                hostedLeaves,
                visibleNodes,
                freezeGroupMap(groupToLeavesMutable),
                sizes);
    }

    @NonNull
    private static ServerMapCatalog parseCountriesTreeCatalog(@NonNull final Map<?, ?> root) {
        final long version = asLong(root.get("v"), 0L);
        final Set<String> hostedLeaves = new LinkedHashSet<>();
        final Set<String> visibleNodes = new LinkedHashSet<>();
        final Map<String, Set<String>> groupToLeavesMutable = new LinkedHashMap<>();
        final Map<String, Long> sizes = new LinkedHashMap<>();

        walkCountriesTree(root, new ArrayList<>(), hostedLeaves, visibleNodes, groupToLeavesMutable, sizes);

        return new ServerMapCatalog(
                version,
                hostedLeaves,
                visibleNodes,
                freezeGroupMap(groupToLeavesMutable),
                sizes);
    }

    private static void walkCountriesTree(@NonNull final Map<?, ?> node,
                                          @NonNull final List<String> ancestors,
                                          @NonNull final Set<String> hostedLeaves,
                                          @NonNull final Set<String> visibleNodes,
                                          @NonNull final Map<String, Set<String>> groupToLeaves,
                                          @NonNull final Map<String, Long> sizes) {
        final String id = asNonEmptyString(node.get("id"));
        final Object rawChildren = node.get("g");
        if (rawChildren instanceof List<?> children && !children.isEmpty()) {
            final boolean pushAncestor = id != null && !COUNTRIES_ROOT_ID.equals(id);
            if (pushAncestor) {
                ancestors.add(id);
            }
            for (final Object child : children) {
                if (child instanceof Map<?, ?> childMap) {
                    walkCountriesTree(childMap, ancestors, hostedLeaves, visibleNodes, groupToLeaves, sizes);
                }
            }
            if (pushAncestor) {
                ancestors.remove(ancestors.size() - 1);
            }
            return;
        }

        if (id == null || WORLD_MAP_IDS.contains(id)) {
            return;
        }

        hostedLeaves.add(id);
        visibleNodes.add(id);
        final long size = asLong(node.get("s"), -1L);
        if (size >= 0L) {
            sizes.put(id, size);
        }
        for (final String ancestor : ancestors) {
            visibleNodes.add(ancestor);
            groupToLeaves.computeIfAbsent(ancestor, ignored -> new LinkedHashSet<>()).add(id);
        }
    }

    @NonNull
    private static Map<String, List<String>> freezeGroupMap(
            @NonNull final Map<String, Set<String>> groupToLeavesMutable) {
        final Map<String, List<String>> frozen = new LinkedHashMap<>(groupToLeavesMutable.size());
        for (final Map.Entry<String, Set<String>> entry : groupToLeavesMutable.entrySet()) {
            frozen.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return frozen;
    }

    public long getVersion() {
        return version;
    }

    public boolean isEmpty() {
        return hostedLeafIds.isEmpty();
    }

    public boolean isHostedLeaf(@Nullable final String countryId) {
        return countryId != null && hostedLeafIds.contains(countryId);
    }

    public boolean isVisibleNode(@Nullable final String countryId) {
        return countryId != null && visibleNodeIds.contains(countryId);
    }

    @NonNull
    public List<String> getHostedLeafIds(@Nullable final String nodeId) {
        if (nodeId == null) {
            return List.of();
        }
        if (hostedLeafIds.contains(nodeId)) {
            return List.of(nodeId);
        }
        final List<String> children = groupToLeafIds.get(nodeId);
        return children != null ? children : List.of();
    }

    @NonNull
    public List<String> getAllHostedLeafIds() {
        return List.copyOf(hostedLeafIds);
    }

    public long getSizeForNode(@Nullable final String nodeId) {
        final List<String> leaves = getHostedLeafIds(nodeId);
        if (leaves.isEmpty()) {
            return -1L;
        }
        long total = 0L;
        for (final String leafId : leaves) {
            final Long size = leafSizes.get(leafId);
            if (size == null) {
                return -1L;
            }
            total += size;
        }
        return total;
    }

    @Nullable
    private static String asNonEmptyString(@Nullable final Object value) {
        if (value instanceof String s && !s.isEmpty()) {
            return s;
        }
        return null;
    }

    private static long asLong(@Nullable final Object value, final long defaultValue) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        return defaultValue;
    }

    /**
     * Minimal RFC 8259 JSON parser using only JDK classes so {@link ServerMapCatalog}
     * can be tested in standard JVM unit tests without Android stubs.
     */
    private static final class JsonParser {
        private final String input;
        private int pos;

        JsonParser(@NonNull final String input) {
            this.input = input;
        }

        @Nullable
        Object parse() {
            skipWhitespace();
            final Object value = parseValue();
            skipWhitespace();
            if (pos != input.length()) {
                throw new IllegalArgumentException("Unexpected trailing characters at position " + pos);
            }
            return value;
        }

        @Nullable
        private Object parseValue() {
            skipWhitespace();
            if (pos >= input.length()) {
                throw new IllegalArgumentException("Unexpected end of JSON");
            }
            final char c = input.charAt(pos);
            return switch (c) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> parseLiteral("true", Boolean.TRUE);
                case 'f' -> parseLiteral("false", Boolean.FALSE);
                case 'n' -> parseLiteral("null", null);
                default -> {
                    if (c == '-' || (c >= '0' && c <= '9')) {
                        yield parseNumber();
                    }
                    throw new IllegalArgumentException("Unexpected character '" + c + "' at position " + pos);
                }
            };
        }

        @NonNull
        private Map<String, Object> parseObject() {
            expect('{');
            skipWhitespace();
            final Map<String, Object> map = new LinkedHashMap<>();
            if (peek('}')) {
                pos++;
                return map;
            }
            while (true) {
                skipWhitespace();
                final String key = parseString();
                skipWhitespace();
                expect(':');
                final Object value = parseValue();
                map.put(key, value);
                skipWhitespace();
                if (peek('}')) {
                    pos++;
                    return map;
                }
                expect(',');
            }
        }

        @NonNull
        private List<Object> parseArray() {
            expect('[');
            skipWhitespace();
            final List<Object> list = new ArrayList<>();
            if (peek(']')) {
                pos++;
                return list;
            }
            while (true) {
                list.add(parseValue());
                skipWhitespace();
                if (peek(']')) {
                    pos++;
                    return list;
                }
                expect(',');
            }
        }

        @NonNull
        private String parseString() {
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
                    final char esc = input.charAt(pos++);
                    switch (esc) {
                        case '"', '\\', '/' -> sb.append(esc);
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
                            sb.append((char) Integer.parseInt(hex, 16));
                            pos += 4;
                        }
                        default -> throw new IllegalArgumentException("Invalid escape character '\\" + esc + "'");
                    }
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string literal");
        }

        @NonNull
        private Number parseNumber() {
            final int start = pos;
            if (peek('-')) {
                pos++;
            }
            while (pos < input.length() && Character.isDigit(input.charAt(pos))) {
                pos++;
            }
            boolean isFloat = false;
            if (peek('.')) {
                isFloat = true;
                pos++;
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            if (peek('e') || peek('E')) {
                isFloat = true;
                pos++;
                if (peek('+') || peek('-')) {
                    pos++;
                }
                while (pos < input.length() && Character.isDigit(input.charAt(pos))) {
                    pos++;
                }
            }
            final String token = input.substring(start, pos);
            try {
                return isFloat ? Double.parseDouble(token) : Long.parseLong(token);
            } catch (final NumberFormatException exception) {
                throw new IllegalArgumentException("Invalid number: " + token, exception);
            }
        }

        @Nullable
        private Object parseLiteral(@NonNull final String literal, @Nullable final Object value) {
            if (!input.startsWith(literal, pos)) {
                throw new IllegalArgumentException("Expected '" + literal + "' at position " + pos);
            }
            pos += literal.length();
            return value;
        }

        private void skipWhitespace() {
            while (pos < input.length()) {
                final char c = input.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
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
                throw new IllegalArgumentException("Expected '" + expected + "' at position " + pos);
            }
            pos++;
        }
    }
}
