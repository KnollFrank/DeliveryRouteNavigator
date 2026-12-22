package de.deliveryroutenavigator.organicmaps.routing;

import java.util.List;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Router;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;

public class Routes {

    private Routes() {
    }

    public static void setRouteOnMap(final Route route) {
        setStopsOnMap(route.stops());
    }

    private static void setStopsOnMap(final List<Stop> stops) {
        Router.set(Router.Vehicle);
        if (stops.size() < 2) {
            final RoutingController routingController = RoutingController.get();
            if (routingController.isPlanning() || routingController.isNavigating()) {
                routingController.cancel();
            }
            Framework.nativeRemoveRoutePoints();
            nativeAddRoutePoints(stops);
            return;
        }
        Framework.nativeRemoveRoutePoints();
        nativeAddRoutePoints(stops);
        RoutingController.get().launchPlanning();
    }

    private static void nativeAddRoutePoints(final List<Stop> stops) {
        for (int i = 0; i < stops.size(); i++) {
            final MapObject stop = stops.get(i).mapObject();
            Framework.nativeAddRoutePoint(
                    stop.getTitle(),
                    stop.getSubtitle(),
                    getType(i, stops.size()),
                    stop.isMyPosition(),
                    stop.getLat(),
                    stop.getLon(),
                    false);
        }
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
