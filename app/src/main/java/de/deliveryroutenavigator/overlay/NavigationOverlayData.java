package de.deliveryroutenavigator.overlay;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.organicmaps.places.detail.StopAddressFormatter;
import de.deliveryroutenavigator.organicmaps.places.overview.StopIndexFormatter;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

public record NavigationOverlayData(
        int stopIndex,
        @NonNull StopRole stopRole,
        @NonNull String stopBadge,
        @NonNull String primaryTitle,
        @NonNull String subtitle) {

    public NavigationOverlayData {
        Objects.requireNonNull(stopRole, "stopRole");
        stopBadge = Objects.requireNonNullElse(stopBadge, "").trim();
        primaryTitle = Objects.requireNonNullElse(primaryTitle, "").trim();
        subtitle = Objects.requireNonNullElse(subtitle, "").trim();
    }

    @NonNull
    public static NavigationOverlayData fromRoute(@NonNull final Route route,
                                                  final int stopIndex,
                                                  @Nullable final String resolvedAddress) {
        Objects.requireNonNull(route, "route");
        if (stopIndex < 0 || stopIndex >= route.stops().size()) {
            throw new IllegalArgumentException("Invalid stopIndex: " + stopIndex);
        }

        final Stop stop = route.stops().get(stopIndex);
        final StopRole role;
        final String badge;
        if (route.isStartIndex(stopIndex)) {
            role = StopRole.START;
            badge = "";
        } else if (route.isEndIndex(stopIndex)) {
            role = StopRole.END;
            badge = "";
        } else {
            role = StopRole.STOP;
            final int deliveryIndex = route.deliveryStopIndexForRouteStopIndex(stopIndex);
            badge = StopIndexFormatter.getIndexLetter(Math.max(0, deliveryIndex));
        }

        final MapObject mapObject = stop.mapObject();
        final StopAddressFormatter.FormattedStopAddress formatted =
                StopAddressFormatter.format(
                        mapObject.getTitle(),
                        mapObject.getSubtitle(),
                        mapObject.getAddress(),
                        resolvedAddress);

        final String primaryTitle = formatted.primaryTitle().isEmpty()
                ? String.format(Locale.US, "%.5f, %.5f", mapObject.getLat(), mapObject.getLon())
                : formatted.primaryTitle();
        final String subtitle = !formatted.detailedAddress().isEmpty()
                ? formatted.detailedAddress()
                : formatted.subtitle();

        return new NavigationOverlayData(stopIndex, role, badge, primaryTitle, subtitle);
    }

    @NonNull
    public static NavigationOverlayData fromComponents(final int stopIndex,
                                                       @NonNull final StopRole stopRole,
                                                       @Nullable final String stopBadge,
                                                       @Nullable final String title,
                                                       @Nullable final String subtitle,
                                                       @Nullable final String storedAddress,
                                                       @Nullable final String resolvedAddress,
                                                       final double lat,
                                                       final double lon) {
        final StopAddressFormatter.FormattedStopAddress formatted =
                StopAddressFormatter.format(title, subtitle, storedAddress, resolvedAddress);

        final String primaryTitle = formatted.primaryTitle().isEmpty()
                ? String.format(Locale.US, "%.5f, %.5f", lat, lon)
                : formatted.primaryTitle();
        final String formattedSubtitle = !formatted.detailedAddress().isEmpty()
                ? formatted.detailedAddress()
                : formatted.subtitle();

        return new NavigationOverlayData(
                stopIndex,
                stopRole,
                stopBadge != null ? stopBadge : "",
                primaryTitle,
                formattedSubtitle);
    }
}
