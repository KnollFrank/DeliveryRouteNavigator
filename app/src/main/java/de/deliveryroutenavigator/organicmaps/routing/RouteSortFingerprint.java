package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;

/**
 * Computes a deterministic fingerprint over all optimization-relevant properties of a {@link Route}
 * (start coordinates, ordered delivery stop coordinates and {@link StopOrder} preferences, and end
 * coordinates). {@link DeliveryStatus} is intentionally ignored so marking stops delivered or
 * failed during a tour does not invalidate the route's sorted state.
 */
public final class RouteSortFingerprint {

    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    private RouteSortFingerprint() {
    }

    @NonNull
    public static String of(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        final StringBuilder canonical = new StringBuilder(128);
        canonical.append("S:");
        appendEndpoint(canonical, route.start());
        canonical.append("|D:");
        for (final Stop stop : route.deliveryStops()) {
            appendDeliveryStop(canonical, stop);
            canonical.append(';');
        }
        canonical.append("|E:");
        appendEndpoint(canonical, route.end());
        return sha256Hex(canonical.toString());
    }

    @NonNull
    public static RouteSortState evaluate(@NonNull final Route route,
                                          @Nullable final String sortedSignature) {
        Objects.requireNonNull(route, "route");
        if (route.isEmpty() || sortedSignature == null || sortedSignature.isEmpty()) {
            return RouteSortState.UNSORTED;
        }
        return of(route).equals(sortedSignature)
                ? RouteSortState.SORTED
                : RouteSortState.NEEDS_RESORT;
    }

    private static void appendEndpoint(@NonNull final StringBuilder builder,
                                       @Nullable final Stop stop) {
        if (stop == null) {
            builder.append('-');
            return;
        }
        final MapObject mapObject = stop.mapObject();
        builder.append(mapObject.isMyPosition() ? 'M' : 'P')
                .append(',')
                .append(normalizedDoubleBits(mapObject.getLat()))
                .append(',')
                .append(normalizedDoubleBits(mapObject.getLon()));
    }

    private static void appendDeliveryStop(@NonNull final StringBuilder builder,
                                           @NonNull final Stop stop) {
        final MapObject mapObject = stop.mapObject();
        builder.append(normalizedDoubleBits(mapObject.getLat()))
                .append(',')
                .append(normalizedDoubleBits(mapObject.getLon()))
                .append(',')
                .append(stop.stopOrder().name());
    }

    private static long normalizedDoubleBits(final double value) {
        return value == 0.0 ? 0L : Double.doubleToLongBits(value);
    }

    @NonNull
    private static String sha256Hex(@NonNull final String input) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            final char[] chars = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                final int unsigned = hash[i] & 0xFF;
                chars[i * 2] = HEX_DIGITS[unsigned >>> 4];
                chars[i * 2 + 1] = HEX_DIGITS[unsigned & 0x0F];
            }
            return new String(chars);
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
