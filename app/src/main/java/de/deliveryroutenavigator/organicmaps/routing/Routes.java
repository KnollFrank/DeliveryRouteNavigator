package de.deliveryroutenavigator.organicmaps.routing;

import java.util.List;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;

public class Routes {

    private Routes() {
    }

    // FK-TODO: refactor
    public static void setRouteOnMap(final List<MapObject> stops) {
        Framework.nativeRemoveRoutePoints();
        for (int i = 0; i < stops.size(); i++) {
            final MapObject stop = stops.get(i);
            Framework.nativeAddRoutePoint(
                    stop.getTitle(),
                    stop.getSubtitle(),
                    getType(i, stops.size()),
                    stop.isMyPosition(),
                    stop.getLat(),
                    stop.getLon(),
                    false);
        }
        if (stops.size() >= 2) {
            RoutingController.get().launchPlanning();
            RoutingController.get().checkAndBuildRoute();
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
