package de.deliveryroutenavigator.organicmaps.places.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class AddressHistoryMatcher {

    private static final double DUPLICATE_LAT_TOLERANCE = 0.0003;
    private static final double DUPLICATE_LON_TOLERANCE = 0.0004;

    private record RankedEntry(int rank, @NonNull AddressHistoryEntry entry) {
    }

    private record NormalizedWithMap(@NonNull String normalized, @NonNull int[] originalIndices) {
    }

    private AddressHistoryMatcher() {
    }

    @NonNull
    public static String createDedupKey(@Nullable final String title, @Nullable final String address) {
        return trimToEmpty(title).toLowerCase(Locale.ROOT)
                + "|"
                + trimToEmpty(address).toLowerCase(Locale.ROOT);
    }

    @NonNull
    public static List<AddressHistoryEntry> filter(@NonNull final List<AddressHistoryEntry> history,
                                                   @Nullable final String query,
                                                   final int maxResults) {
        if (history.isEmpty() || maxResults <= 0) {
            return List.of();
        }
        final String trimmedQuery = trimToEmpty(query);
        if (trimmedQuery.isEmpty()) {
            final int limit = Math.min(history.size(), maxResults);
            return List.copyOf(history.subList(0, limit));
        }

        final String normalizedFullQuery = normalizeForSearch(trimmedQuery);
        final List<String> tokens = tokenize(trimmedQuery);
        if (tokens.isEmpty()) {
            final int limit = Math.min(history.size(), maxResults);
            return List.copyOf(history.subList(0, limit));
        }

        final String firstToken = tokens.get(0);
        final List<RankedEntry> matches = new ArrayList<>();
        for (final AddressHistoryEntry entry : history) {
            final String normalizedTitle = normalizeForSearch(entry.displayTitle());
            final String normalizedAddress = normalizeForSearch(entry.address());
            final String normalizedSubtitle = normalizeForSearch(entry.subtitle());
            final String combined = normalizedTitle + " " + normalizedAddress + " " + normalizedSubtitle;

            if (!matchesAllTokens(combined, tokens)) {
                continue;
            }

            final int rank;
            if (normalizedTitle.startsWith(normalizedFullQuery)) {
                rank = 0;
            } else if (hasWordStartingWith(normalizedTitle, firstToken)) {
                rank = 1;
            } else if (hasWordStartingWith(normalizedAddress, firstToken)) {
                rank = 2;
            } else {
                rank = 3;
            }
            matches.add(new RankedEntry(rank, entry));
        }

        matches.sort(
                Comparator.comparingInt(RankedEntry::rank)
                        .thenComparing(
                                Comparator.comparingLong((RankedEntry r) -> r.entry().lastUsedAt())
                                        .reversed()));

        final int limit = Math.min(matches.size(), maxResults);
        final List<AddressHistoryEntry> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            result.add(matches.get(i).entry());
        }
        return result;
    }

    public static boolean isDuplicatePlace(@Nullable final String title,
                                           @Nullable final String address,
                                           final double lat,
                                           final double lon,
                                           @NonNull final List<AddressHistoryEntry> displayedHistory) {
        if (displayedHistory.isEmpty()) {
            return false;
        }
        final String candidateKey = createDedupKey(title, address);
        final String normalizedCandidateTitle = normalizeForSearch(trimToEmpty(title));
        for (final AddressHistoryEntry entry : displayedHistory) {
            if (candidateKey.equals(entry.dedupKey())) {
                return true;
            }
            if (!normalizedCandidateTitle.isEmpty()
                    && normalizedCandidateTitle.equals(normalizeForSearch(entry.displayTitle()))
                    && Math.abs(lat - entry.lat()) <= DUPLICATE_LAT_TOLERANCE
                    && Math.abs(lon - entry.lon()) <= DUPLICATE_LON_TOLERANCE) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    public static List<int[]> findMatchRanges(@NonNull final String text, @Nullable final String query) {
        final String trimmedQuery = trimToEmpty(query);
        if (text.isEmpty() || trimmedQuery.isEmpty()) {
            return List.of();
        }
        final List<String> tokens = tokenize(trimmedQuery);
        if (tokens.isEmpty()) {
            return List.of();
        }

        final NormalizedWithMap mapped = normalizeWithOriginalIndices(text);
        final String normalizedText = mapped.normalized();
        final int[] originalIndices = mapped.originalIndices();
        final List<int[]> rawRanges = new ArrayList<>();

        for (final String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            int searchFrom = 0;
            while (searchFrom < normalizedText.length()) {
                final int foundStart = normalizedText.indexOf(token, searchFrom);
                if (foundStart < 0) {
                    break;
                }
                final int foundEndExclusive = foundStart + token.length();
                final int origStart = originalIndices[foundStart];
                final int origEnd = originalIndices[foundEndExclusive - 1] + 1;
                if (origStart >= 0 && origEnd <= text.length() && origStart < origEnd) {
                    rawRanges.add(new int[]{origStart, origEnd});
                }
                searchFrom = foundEndExclusive;
            }
        }

        if (rawRanges.isEmpty()) {
            return List.of();
        }

        rawRanges.sort(Comparator.comparingInt((int[] r) -> r[0]).thenComparingInt(r -> r[1]));
        final List<int[]> merged = new ArrayList<>(rawRanges.size());
        int[] current = rawRanges.get(0);
        for (int i = 1; i < rawRanges.size(); i++) {
            final int[] next = rawRanges.get(i);
            if (next[0] <= current[1]) {
                current[1] = Math.max(current[1], next[1]);
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }

    @NonNull
    static String normalizeForSearch(@Nullable final String text) {
        final String cleaned = trimToEmpty(text).toLowerCase(Locale.ROOT);
        if (cleaned.isEmpty()) {
            return "";
        }
        return cleaned.replace("ß", "ss");
    }

    @NonNull
    private static NormalizedWithMap normalizeWithOriginalIndices(@NonNull final String text) {
        final StringBuilder normalized = new StringBuilder(text.length() + 4);
        final int[] indexBuffer = new int[text.length() * 2 + 4];
        int outLen = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == 'ß' || c == 'ẞ') {
                normalized.append("ss");
                indexBuffer[outLen++] = i;
                indexBuffer[outLen++] = i;
            } else {
                final String lower = String.valueOf(c).toLowerCase(Locale.ROOT);
                for (int j = 0; j < lower.length(); j++) {
                    normalized.append(lower.charAt(j));
                    indexBuffer[outLen++] = i;
                }
            }
        }
        final int[] exactIndices = new int[outLen];
        System.arraycopy(indexBuffer, 0, exactIndices, 0, outLen);
        return new NormalizedWithMap(normalized.toString(), exactIndices);
    }

    @NonNull
    private static List<String> tokenize(@NonNull final String query) {
        final String[] parts = query.split("[\\s,]+");
        final List<String> tokens = new ArrayList<>(parts.length);
        for (final String part : parts) {
            final String normalized = normalizeForSearch(part);
            if (!normalized.isEmpty()) {
                tokens.add(normalized);
            }
        }
        return tokens;
    }

    private static boolean matchesAllTokens(@NonNull final String combined, @NonNull final List<String> tokens) {
        for (final String token : tokens) {
            if (!combined.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasWordStartingWith(@NonNull final String text, @NonNull final String prefix) {
        if (text.isEmpty() || prefix.isEmpty()) {
            return false;
        }
        final String[] words = text.split("[\\s,./-]+");
        for (final String word : words) {
            if (word.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String trimToEmpty(@Nullable final String value) {
        return value == null ? "" : value.trim();
    }
}
