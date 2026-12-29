package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.Objects;

public final class RouteNameFormatter {

    private static final String DEFAULT_NAME_PATTERN = "E, d. MMM";

    private RouteNameFormatter() {
    }

    @NonNull
    public static String defaultRouteName(final long epochMillis) {
        return defaultRouteName(epochMillis, Locale.getDefault(), ZoneId.systemDefault());
    }

    @NonNull
    public static String defaultRouteName(final long epochMillis,
                                          @NonNull final Locale locale,
                                          @NonNull final ZoneId zoneId) {
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(zoneId, "zoneId");
        final LocalDate date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate();
        return DateTimeFormatter.ofPattern(DEFAULT_NAME_PATTERN, locale).format(date);
    }

    @NonNull
    public static String displayName(@Nullable final String rawName, final long createdAtMillis) {
        return displayName(rawName, createdAtMillis, Locale.getDefault(), ZoneId.systemDefault());
    }

    @NonNull
    public static String displayName(@Nullable final String rawName,
                                     final long createdAtMillis,
                                     @NonNull final Locale locale,
                                     @NonNull final ZoneId zoneId) {
        if (rawName != null) {
            final String trimmed = rawName.trim();
            if (!trimmed.isEmpty()) {
                return trimmed;
            }
        }
        return defaultRouteName(createdAtMillis, locale, zoneId);
    }

    @NonNull
    public static String formatRouteDate(final long epochMillis) {
        return formatRouteDate(epochMillis, Locale.getDefault(), ZoneId.systemDefault());
    }

    @NonNull
    public static String formatRouteDate(final long epochMillis,
                                         @NonNull final Locale locale,
                                         @NonNull final ZoneId zoneId) {
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(zoneId, "zoneId");
        final LocalDate date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate();
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date);
    }

    public static boolean isSameDay(final long firstMillis,
                                    final long secondMillis,
                                    @NonNull final ZoneId zoneId) {
        Objects.requireNonNull(zoneId, "zoneId");
        final LocalDate firstDate = Instant.ofEpochMilli(firstMillis).atZone(zoneId).toLocalDate();
        final LocalDate secondDate = Instant.ofEpochMilli(secondMillis).atZone(zoneId).toLocalDate();
        return firstDate.equals(secondDate);
    }
}
