package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

import app.organicmaps.sdk.util.Distance;

public final class RouteDistanceFormatter {

    private static final double METERS_PER_KILOMETER = 1000.0;
    private static final double KILOMETERS_PER_MILE = 1.609344;
    private static final double KILOMETERS_PER_FOOT = 0.0003048;

    private RouteDistanceFormatter() {
    }

    @Nullable
    public static Double toKilometers(@Nullable final Distance distance) {
        if (distance == null
                || !distance.isValid()
                || !Double.isFinite(distance.mDistance)
                || distance.mUnits == null) {
            return null;
        }
        return switch (distance.mUnits) {
            case Kilometers -> distance.mDistance;
            case Meters -> distance.mDistance / METERS_PER_KILOMETER;
            case Miles -> distance.mDistance * KILOMETERS_PER_MILE;
            case Feet -> distance.mDistance * KILOMETERS_PER_FOOT;
        };
    }

    @NonNull
    public static String formatKilometers(final double kilometers, @NonNull final Locale locale) {
        final double safeKilometers = Math.max(0.0, kilometers);
        return String.format(locale, "%.1f", safeKilometers);
    }
}
