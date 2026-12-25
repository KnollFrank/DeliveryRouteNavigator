package de.deliveryroutenavigator.organicmaps.routing;

import android.content.Context;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapPin;
import app.organicmaps.sdk.Router;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.organicmaps.places.overview.StopIndexFormatter;

public class Routes {

    private Routes() {
    }

    public static void showRouteStopsOnMap(@NonNull final Context context, @Nullable final Route route) {
        if (!Map.isEngineCreated()) {
            return;
        }
        if (route == null || route.isEmpty()) {
            Framework.clearCustomPins();
            return;
        }
        final int pendingColor = ContextCompat.getColor(context, R.color.map_pin_stop_pending);
        final int deliveredColor = ContextCompat.getColor(context, R.color.delivery_status_delivered);
        final int notDeliveredColor = ContextCompat.getColor(context, R.color.delivery_status_not_delivered);
        final List<MapPin> pins = buildCustomPins(route, pendingColor, deliveredColor, notDeliveredColor);
        Framework.setCustomPins(pins.toArray(new MapPin[0]));
    }

    @VisibleForTesting
    @NonNull
    static List<MapPin> buildCustomPins(@NonNull final Route route,
                                        @ColorInt final int pendingColor,
                                        @ColorInt final int deliveredColor,
                                        @ColorInt final int notDeliveredColor) {
        final List<MapPin> pins = new ArrayList<>(route.size());
        if (route.start() != null) {
            final MapObject start = route.start().mapObject();
            pins.add(MapPin.start(start.getLat(), start.getLon(), start.getTitle(), ""));
        }
        final List<Stop> deliveryStops = route.deliveryStops();
        for (int i = 0; i < deliveryStops.size(); i++) {
            final Stop stop = deliveryStops.get(i);
            final MapObject mapObject = stop.mapObject();
            final String badgeText = StopIndexFormatter.getIndexLetter(i);
            final int fillColor =
                    resolvePinFillColor(stop.deliveryStatus(), pendingColor, deliveredColor, notDeliveredColor);
            pins.add(MapPin.circle(
                    mapObject.getLat(),
                    mapObject.getLon(),
                    badgeText,
                    mapObject.getTitle(),
                    "",
                    fillColor,
                    MapPin.DEFAULT_OUTLINE_COLOR,
                    MapPin.DEFAULT_BADGE_TEXT_COLOR));
        }
        if (route.end() != null) {
            final MapObject end = route.end().mapObject();
            pins.add(MapPin.finish(end.getLat(), end.getLon(), end.getTitle(), ""));
        }
        return pins;
    }

    @ColorInt
    private static int resolvePinFillColor(@NonNull final DeliveryStatus status,
                                           @ColorInt final int pendingColor,
                                           @ColorInt final int deliveredColor,
                                           @ColorInt final int notDeliveredColor) {
        return switch (status) {
            case DELIVERED -> deliveredColor;
            case NOT_DELIVERED -> notDeliveredColor;
            case PENDING -> pendingColor;
        };
    }

    public static void setDirectNavigationRouteOnMap(@NonNull final MapObject start,
                                                     @NonNull final MapObject destination) {
        Router.set(Router.Vehicle);
        final RoutingController routingController = RoutingController.get();
        if (routingController.isNavigating()) {
            routingController.cancel();
        }
        Framework.nativeRemoveRoutePoints();
        final boolean useLiveMyPosition = hasNativePosition();
        Framework.nativeAddRoutePoint(
                start.getTitle(),
                start.getSubtitle(),
                RouteMarkType.Start,
                useLiveMyPosition && start.isMyPosition(),
                start.getLat(),
                start.getLon(),
                false);
        Framework.nativeAddRoutePoint(
                destination.getTitle(),
                destination.getSubtitle(),
                RouteMarkType.Finish,
                false,
                destination.getLat(),
                destination.getLon(),
                false);
        routingController.launchPlanning();
    }

    private static boolean hasNativePosition() {
        if (!Map.isEngineCreated()) {
            return false;
        }
        final int mode = LocationState.getMode();
        return mode == LocationState.NOT_FOLLOW
                || mode == LocationState.FOLLOW
                || mode == LocationState.FOLLOW_AND_ROTATE;
    }
}
