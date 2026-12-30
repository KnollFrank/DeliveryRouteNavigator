package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteOptimizer;
import de.deliveryroutenavigator.organicmaps.routing.Stop;

final class RouteOptimizationStopLabelFormatter {

    private RouteOptimizationStopLabelFormatter() {
    }

    @Nullable
    static String format(@NonNull final Context context,
                         @NonNull final Route route,
                         final int stopIndex) {
        Objects.requireNonNull(context, "context");
        return format(
                route,
                stopIndex,
                context.getString(R.string.route_sort_stop_start),
                context.getString(R.string.route_sort_stop_current_location),
                context.getString(R.string.route_sort_stop_end),
                letter -> context.getString(R.string.route_sort_stop_delivery, letter),
                (role, name) -> context.getString(R.string.route_sort_stop_label, role, name));
    }

    @Nullable
    static String format(@NonNull final Route route,
                         final int stopIndex,
                         @NonNull final String startLabel,
                         @NonNull final String currentLocationLabel,
                         @NonNull final String endLabel,
                         @NonNull final Function<String, String> deliveryStopLabelFormatter,
                         @NonNull final BiFunction<String, String, String> roleAndNameCombiner) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(startLabel, "startLabel");
        Objects.requireNonNull(currentLocationLabel, "currentLocationLabel");
        Objects.requireNonNull(endLabel, "endLabel");
        Objects.requireNonNull(deliveryStopLabelFormatter, "deliveryStopLabelFormatter");
        Objects.requireNonNull(roleAndNameCombiner, "roleAndNameCombiner");

        if (stopIndex == RouteOptimizer.CURRENT_LOCATION_STOP_INDEX) {
            return currentLocationLabel;
        }

        final List<Stop> stops = route.stops();
        if (stopIndex < 0 || stopIndex >= stops.size()) {
            return null;
        }

        final String roleLabel = resolveRoleLabel(
                route,
                stopIndex,
                startLabel,
                endLabel,
                deliveryStopLabelFormatter);
        final String displayName = resolveDisplayName(stops.get(stopIndex).mapObject());
        if (displayName.isEmpty() || displayName.equalsIgnoreCase(roleLabel)) {
            return roleLabel;
        }
        return roleAndNameCombiner.apply(roleLabel, displayName);
    }

    @NonNull
    private static String resolveRoleLabel(
            @NonNull final Route route,
            final int stopIndex,
            @NonNull final String startLabel,
            @NonNull final String endLabel,
            @NonNull final Function<String, String> deliveryStopLabelFormatter) {
        if (route.isStartIndex(stopIndex)) {
            return startLabel;
        }
        if (route.isEndIndex(stopIndex)) {
            return endLabel;
        }
        final int deliveryIndex = route.deliveryStopIndexForRouteStopIndex(stopIndex);
        final String letter = StopIndexFormatter.getIndexLetter(Math.max(0, deliveryIndex));
        return deliveryStopLabelFormatter.apply(letter);
    }

    @NonNull
    private static String resolveDisplayName(@NonNull final MapObject mapObject) {
        final String title = trimToEmpty(mapObject.getTitle());
        if (!title.isEmpty()) {
            return title;
        }
        return trimToEmpty(mapObject.getAddress());
    }

    @NonNull
    private static String trimToEmpty(@Nullable final String value) {
        return value == null ? "" : value.trim();
    }
}
