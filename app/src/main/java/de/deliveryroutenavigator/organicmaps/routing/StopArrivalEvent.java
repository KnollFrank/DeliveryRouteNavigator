package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.organicmaps.places.detail.StopAddressFormatter;
import de.deliveryroutenavigator.organicmaps.places.overview.StopIndexFormatter;

public record StopArrivalEvent(
        int stopIndex,
        @NonNull StopRole stopRole,
        @NonNull String stopBadge,
        @NonNull String title,
        @NonNull String subtitle,
        boolean isDestination) {

    public StopArrivalEvent {
        Objects.requireNonNull(stopRole, "stopRole");
        stopBadge = Objects.requireNonNullElse(stopBadge, "").trim();
        title = Objects.requireNonNullElse(title, "").trim();
        subtitle = Objects.requireNonNullElse(subtitle, "").trim();
    }

    @NonNull
    public static StopArrivalEvent fromStop(final int stopIndex,
                                            @NonNull final Stop stop,
                                            @Nullable final Route fullRoute,
                                            @Nullable final String resolvedAddress,
                                            final boolean isDestination) {
        Objects.requireNonNull(stop, "stop");
        final StopRole role;
        final String badge;
        if (fullRoute != null && fullRoute.isStartIndex(stopIndex)) {
            role = StopRole.START;
            badge = "";
        } else if (fullRoute != null && fullRoute.isEndIndex(stopIndex)) {
            role = StopRole.END;
            badge = "";
        } else {
            role = StopRole.STOP;
            final int deliveryIndex = fullRoute != null
                    ? fullRoute.deliveryStopIndexForRouteStopIndex(stopIndex)
                    : Math.max(0, stopIndex - 1);
            badge = StopIndexFormatter.getIndexLetter(Math.max(0, deliveryIndex));
        }

        final MapObject mapObject = stop.mapObject();
        return fromComponents(
                stopIndex,
                role,
                badge,
                mapObject.getTitle(),
                mapObject.getSubtitle(),
                mapObject.getAddress(),
                resolvedAddress,
                mapObject.getLat(),
                mapObject.getLon(),
                isDestination);
    }

    @NonNull
    public static StopArrivalEvent fromComponents(final int stopIndex,
                                                  @NonNull final StopRole stopRole,
                                                  @Nullable final String stopBadge,
                                                  @Nullable final String rawTitle,
                                                  @Nullable final String rawSubtitle,
                                                  @Nullable final String storedAddress,
                                                  @Nullable final String resolvedAddress,
                                                  final double lat,
                                                  final double lon,
                                                  final boolean isDestination) {
        final StopAddressFormatter.FormattedStopAddress formatted =
                StopAddressFormatter.format(rawTitle, rawSubtitle, storedAddress, resolvedAddress);

        final String primaryTitle = formatted.primaryTitle().isEmpty()
                ? String.format(Locale.US, "%.5f, %.5f", lat, lon)
                : formatted.primaryTitle();
        final String secondaryText = !formatted.detailedAddress().isEmpty()
                ? formatted.detailedAddress()
                : formatted.subtitle();
        final String cleanSubtitle = secondaryText.equals(primaryTitle) ? "" : secondaryText;

        return new StopArrivalEvent(
                stopIndex,
                stopRole,
                stopBadge != null ? stopBadge : "",
                primaryTitle,
                cleanSubtitle,
                isDestination);
    }
}
