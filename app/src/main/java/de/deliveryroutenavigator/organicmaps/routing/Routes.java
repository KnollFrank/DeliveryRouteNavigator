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
        Framework.nativeRemoveRoutePoints();
        nativeAddRoutePoints(stops);
        if (stops.size() >= 2) {
            RoutingController.get().setRouterType(Router.Vehicle);
            RoutingController.get().launchPlanning();
        }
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
