package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import java.util.List;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.Router;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;

public class Routes {

    private Routes() {
    }

    public static void setRouteOnMap(final Route route) {
        setStopsOnMap(route.stops(), hasNativePosition());
    }

    public static void setDirectNavigationRouteOnMap(@NonNull final MapObject start,
                                                     @NonNull final MapObject destination) {
        setStopsOnMap(List.of(new Stop(start), new Stop(destination)), hasNativePosition());
    }

    /**
     * Restores a persisted route onto the map using each stop's saved coordinates.
     * Passing {@code isMyPosition = true} before Drape's render thread has populated
     * native {@code MyPositionMark} causes {@code RouterResultCode.NoCurrentPosition}.
     */
    public static void restoreRouteOnMap(final Route route) {
        setStopsOnMap(route.stops(), false);
    }

    private static void setStopsOnMap(final List<Stop> stops, final boolean useLiveMyPosition) {
        Router.set(Router.Vehicle);
        final RoutingController routingController = RoutingController.get();
        if (stops.size() < 2) {
            if (routingController.isPlanning() || routingController.isNavigating()) {
                routingController.cancel();
            }
            Framework.nativeRemoveRoutePoints();
            nativeAddRoutePoints(stops, useLiveMyPosition);
            return;
        }
        if (routingController.isNavigating()) {
            routingController.cancel();
        }
        Framework.nativeRemoveRoutePoints();
        nativeAddRoutePoints(stops, useLiveMyPosition);
        routingController.launchPlanning();
    }

    private static void nativeAddRoutePoints(final List<Stop> stops, final boolean useLiveMyPosition) {
        for (int i = 0; i < stops.size(); i++) {
            final MapObject stop = stops.get(i).mapObject();
            Framework.nativeAddRoutePoint(
                    stop.getTitle(),
                    stop.getSubtitle(),
                    getType(i, stops.size()),
                    useLiveMyPosition && stop.isMyPosition(),
                    stop.getLat(),
                    stop.getLon(),
                    false);
        }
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

    private static RouteMarkType getType(final int index, final int size) {
        if (index == 0) {
            return RouteMarkType.Start;
        } else if (index == size - 1) {
            return RouteMarkType.Finish;
        } else {
            return RouteMarkType.Intermediate;
        }
    }
}
