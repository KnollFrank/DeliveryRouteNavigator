package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.room.Embedded;
import androidx.room.Relation;

import java.util.List;

public class RouteWithStops {

    @Embedded
    @NonNull
    public RouteEntity route;

    @Relation(parentColumn = "id", entityColumn = "route_id")
    @NonNull
    public List<RouteStopEntity> stops;

    public RouteWithStops(@NonNull final RouteEntity route,
                          @NonNull final List<RouteStopEntity> stops) {
        this.route = route;
        this.stops = stops;
    }
}
