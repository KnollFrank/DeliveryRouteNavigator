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
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

public final class RouteEntityMapper {

    private RouteEntityMapper() {
    }

    @NonNull
    public static List<RouteStopEntity> toEntities(@NonNull final Route route, final long routeId) {
        Objects.requireNonNull(route, "route");
        final List<RouteStopEntity> entities = new ArrayList<>(route.size());
        int position = 0;
        if (route.start() != null) {
            entities.add(toEntity(route.start(), routeId, position++, StopRole.START));
        }
        for (final Stop stop : route.deliveryStops()) {
            entities.add(toEntity(stop, routeId, position++, StopRole.STOP));
        }
        if (route.end() != null) {
            entities.add(toEntity(route.end(), routeId, position, StopRole.END));
        }
        return entities;
    }

    @NonNull
    public static Route toRoute(@Nullable final List<RouteStopEntity> entities) {
        return toRoute(entities, null);
    }

    @NonNull
    public static Route toRoute(@Nullable final List<RouteStopEntity> entities,
                                @Nullable final Integer plannedStartMinuteOfDay) {
        final Integer sanitizedPlannedStart = sanitizeMinuteOfDay(plannedStartMinuteOfDay);
        if (entities == null || entities.isEmpty()) {
            return new Route(null, List.of(), null, sanitizedPlannedStart);
        }
        final List<RouteStopEntity> sortedEntities = new ArrayList<>(entities);
        sortedEntities.sort(Comparator.comparingInt(entity -> entity.position));
        Stop start = null;
        final List<Stop> deliveryStops = new ArrayList<>(sortedEntities.size());
        Stop end = null;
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
            final Integer earliest = sanitizeMinuteOfDay(entity.earliestArrivalMinuteOfDay);
            Integer latest = sanitizeMinuteOfDay(entity.latestArrivalMinuteOfDay);
            if (earliest != null && latest != null && earliest > latest) {
                latest = earliest;
            }
            final Integer serviceDuration =
                    entity.serviceDurationSeconds != null && entity.serviceDurationSeconds >= 0
                            ? entity.serviceDurationSeconds
                            : null;
            final Stop stop = new Stop(
                    mapObject,
                    entity.deliveryStatus,
                    entity.stopOrder,
                    earliest,
                    latest,
                    serviceDuration);
            switch (entity.stopRole) {
                case START -> {
                    if (start == null) {
                        start = stop;
                    } else {
                        deliveryStops.add(stop);
                    }
                }
                case END -> {
                    if (end == null) {
                        end = stop;
                    } else {
                        deliveryStops.add(stop);
                    }
                }
                case STOP -> deliveryStops.add(stop);
            }
        }
        return new Route(start, deliveryStops, end, sanitizedPlannedStart);
    }

    @NonNull
    private static RouteStopEntity toEntity(@NonNull final Stop stop,
                                            final long routeId,
                                            final int position,
                                            @NonNull final StopRole stopRole) {
        final MapObject mapObject = stop.mapObject();
        return new RouteStopEntity(
                routeId,
                position,
                mapObject.isMyPosition(),
                nullToEmpty(mapObject.getTitle()),
                nullToEmpty(mapObject.getSubtitle()),
                nullToEmpty(mapObject.getAddress()),
                mapObject.getLat(),
                mapObject.getLon(),
                stop.deliveryStatus(),
                stopRole,
                stop.stopOrder(),
                stop.earliestArrivalMinuteOfDay(),
                stop.latestArrivalMinuteOfDay(),
                stop.serviceDurationSeconds());
    }

    @Nullable
    private static Integer sanitizeMinuteOfDay(@Nullable final Integer minuteOfDay) {
        if (minuteOfDay == null) {
            return null;
        }
        if (minuteOfDay < Stop.MIN_MINUTE_OF_DAY || minuteOfDay > Stop.MAX_MINUTE_OF_DAY) {
            return null;
        }
        return minuteOfDay;
    }

    @NonNull
    private static String nullToEmpty(@Nullable final String value) {
        return value != null ? value : "";
    }
}
