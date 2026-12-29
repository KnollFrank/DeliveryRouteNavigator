package de.deliveryroutenavigator.organicmaps.places.detail;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class StopAddressFormatter {

    public record FormattedStopAddress(
            @NonNull String primaryTitle,
            @NonNull String subtitle,
            @NonNull String detailedAddress) {
    }

    private StopAddressFormatter() {
    }

    @NonNull
    public static FormattedStopAddress format(
            @Nullable final String title,
            @Nullable final String subtitle,
            @Nullable final String storedAddress,
            @Nullable final String resolvedAddress) {
        final String cleanTitle = trimToEmpty(title);
        final String cleanSubtitle = trimToEmpty(subtitle);
        final String cleanStoredAddress = trimToEmpty(storedAddress);
        final String cleanResolvedAddress = trimToEmpty(resolvedAddress);

        final String primaryTitle;
        if (!cleanTitle.isEmpty()) {
            primaryTitle = cleanTitle;
        } else if (!cleanResolvedAddress.isEmpty()) {
            primaryTitle = cleanResolvedAddress;
        } else {
            primaryTitle = cleanStoredAddress;
        }

        final List<String> storedSegments = splitSegments(cleanStoredAddress);
        final List<String> resolvedSegments = splitSegments(cleanResolvedAddress);
        final List<String> mergedSegments = new ArrayList<>();

        for (final String segment : resolvedSegments) {
            if (!containsIgnoreCase(primaryTitle, segment)
                    && !isContainedInAny(storedSegments, segment)
                    && !isContainedInAny(mergedSegments, segment)) {
                mergedSegments.add(segment);
            }
        }
        for (final String segment : storedSegments) {
            if (!containsIgnoreCase(primaryTitle, segment)
                    && !isContainedInAny(mergedSegments, segment)) {
                mergedSegments.add(segment);
            }
        }

        final String detailedAddress = String.join(", ", mergedSegments);
        final String formattedSubtitle =
                !cleanSubtitle.isEmpty()
                        && !containsIgnoreCase(primaryTitle, cleanSubtitle)
                        && !containsIgnoreCase(detailedAddress, cleanSubtitle)
                        ? cleanSubtitle
                        : "";

        return new FormattedStopAddress(primaryTitle, formattedSubtitle, detailedAddress);
    }

    @NonNull
    public static String initialEditQuery(
            final boolean isMyPosition,
            @Nullable final String title,
            @Nullable final String storedAddress) {
        if (isMyPosition) {
            return "";
        }
        final String cleanTitle = trimToEmpty(title);
        if (!cleanTitle.isEmpty()) {
            return cleanTitle;
        }
        return trimToEmpty(storedAddress);
    }

    @NonNull
    private static String trimToEmpty(@Nullable final String value) {
        return value == null ? "" : value.trim();
    }

    @NonNull
    private static List<String> splitSegments(@NonNull final String address) {
        if (address.isEmpty()) {
            return List.of();
        }
        final String[] rawParts = address.split(",");
        final List<String> result = new ArrayList<>(rawParts.length);
        for (final String rawPart : rawParts) {
            final String trimmed = rawPart.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private static boolean isContainedInAny(@NonNull final List<String> candidates, @NonNull final String needle) {
        for (final String candidate : candidates) {
            if (containsIgnoreCase(candidate, needle)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsIgnoreCase(@NonNull final String haystack, @NonNull final String needle) {
        if (haystack.isEmpty() || needle.isEmpty()) {
            return false;
        }
        return haystack.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }
}
