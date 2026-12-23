package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Stop;

public final class RouteEntityMapper {

    private RouteEntityMapper() {
    }

    @NonNull
    public static List<RouteStopEntity> toEntities(@NonNull final Route route, final long routeId) {
        Objects.requireNonNull(route, "route");
        final List<Stop> stops = route.stops();
        final List<RouteStopEntity> entities = new ArrayList<>(stops.size());
        for (int i = 0; i < stops.size(); i++) {
            final Stop stop = stops.get(i);
            final MapObject mapObject = stop.mapObject();
            entities.add(
                    new RouteStopEntity(
                            routeId,
                            i,
                            mapObject.isMyPosition(),
                            nullToEmpty(mapObject.getTitle()),
                            nullToEmpty(mapObject.getSubtitle()),
                            nullToEmpty(mapObject.getAddress()),
                            mapObject.getLat(),
                            mapObject.getLon(),
                            stop.deliveryStatus()));
        }
        return entities;
    }

    @NonNull
    public static Route toRoute(@Nullable final List<RouteStopEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return new Route(List.of());
        }
        final List<RouteStopEntity> sortedEntities = new ArrayList<>(entities);
        sortedEntities.sort(Comparator.comparingInt(entity -> entity.position));
        final List<Stop> stops = new ArrayList<>(sortedEntities.size());
        for (final RouteStopEntity entity : sortedEntities) {
            final MapObject mapObject =
                    new MapObject(
                            entity.isMyPosition ? MapObject.MY_POSITION : MapObject.SEARCH,
                            entity.title,
                            "",
                            entity.subtitle,
                            entity.address,
                            entity.lat,
                            entity.lon,
                            "",
                            null,
                            MapObject.OPENING_MODE_PREVIEW,
                            "",
                            "",
                            RoadWarningMarkType.UNKNOWN.ordinal(),
                            new String[0]);
            stops.add(new Stop(mapObject, entity.deliveryStatus));
        }
        return new Route(List.copyOf(stops));
    }

    @NonNull
    private static String nullToEmpty(@Nullable final String value) {
        return value != null ? value : "";
    }
}
