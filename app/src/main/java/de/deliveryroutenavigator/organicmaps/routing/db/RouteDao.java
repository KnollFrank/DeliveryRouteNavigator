package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.ArrayList;
import java.util.List;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

@Dao
public interface RouteDao {

    record ActiveRouteSnapshot(
            @NonNull List<RouteStopEntity> stops,
            @Nullable String sortedSignature) {
    }

    record DeleteRouteOutcome(
            boolean activeRouteChanged,
            @NonNull List<RouteStopEntity> activeStops,
            @Nullable String activeSortedSignature) {
    }

    @Nullable
    @Query("SELECT * FROM routes WHERE is_active = 1 ORDER BY updated_at DESC LIMIT 1")
    RouteEntity getActiveRoute();

    @NonNull
    @Query("SELECT * FROM routes WHERE is_active = 1 ORDER BY updated_at DESC LIMIT 1")
    LiveData<RouteEntity> observeActiveRoute();

    @Nullable
    @Query("SELECT * FROM routes WHERE id = :routeId LIMIT 1")
    RouteEntity getRouteById(long routeId);

    @Nullable
    @Query("SELECT * FROM routes ORDER BY updated_at DESC LIMIT 1")
    RouteEntity getMostRecentRoute();

    @NonNull
    @Query("SELECT * FROM routes ORDER BY updated_at DESC")
    List<RouteEntity> getAllRoutes();

    @NonNull
    @Transaction
    @Query("SELECT * FROM routes ORDER BY updated_at DESC")
    List<RouteWithStops> getAllRoutesWithStops();

    @NonNull
    @Transaction
    @Query("SELECT * FROM routes ORDER BY updated_at DESC")
    LiveData<List<RouteWithStops>> observeAllRoutesWithStops();

    @Nullable
    @Transaction
    @Query("SELECT * FROM routes WHERE id = :routeId")
    RouteWithStops getRouteWithStops(long routeId);

    @NonNull
    @Query("SELECT * FROM route_stops WHERE route_id = :routeId ORDER BY position ASC")
    List<RouteStopEntity> getStopsForRoute(long routeId);

    @Insert
    long insertRoute(@NonNull RouteEntity route);

    @Query("UPDATE routes SET updated_at = :updatedAt WHERE id = :routeId")
    void updateRouteTimestamp(long routeId, long updatedAt);

    @Query("UPDATE routes SET name = :name, updated_at = :updatedAt WHERE id = :routeId")
    void updateRouteName(long routeId, @NonNull String name, long updatedAt);

    @Query("UPDATE routes SET sorted_signature = :sortedSignature, updated_at = :updatedAt WHERE id = :routeId")
    void updateRouteSortedSignature(long routeId, @Nullable String sortedSignature, long updatedAt);

    @Query("UPDATE routes SET is_active = 0 WHERE is_active = 1")
    void deactivateAllRoutes();

    @Query("UPDATE routes SET is_active = 1, updated_at = :updatedAt WHERE id = :routeId")
    void activateRoute(long routeId, long updatedAt);

    @Query("DELETE FROM routes WHERE id = :routeId")
    void deleteRouteById(long routeId);

    @Query("DELETE FROM route_stops WHERE route_id = :routeId")
    void deleteStopsForRoute(long routeId);

    @Insert
    void insertStops(@NonNull List<RouteStopEntity> stops);

    @Query("UPDATE route_stops SET delivery_status = :status WHERE route_id = :routeId AND position = :position")
    void updateStopDeliveryStatus(long routeId, int position, @NonNull DeliveryStatus status);

    @Query("UPDATE route_stops SET stop_order = :stopOrder WHERE route_id = :routeId AND position = :position")
    void updateStopOrder(long routeId, int position, @NonNull StopOrder stopOrder);

    @NonNull
    @Transaction
    default List<RouteStopEntity> getActiveRouteStops() {
        final RouteEntity activeRoute = getActiveRoute();
        if (activeRoute == null) {
            return List.of();
        }
        return getStopsForRoute(activeRoute.id);
    }

    @NonNull
    @Transaction
    default ActiveRouteSnapshot getActiveRouteSnapshot() {
        final RouteEntity activeRoute = getActiveRoute();
        if (activeRoute == null) {
            return new ActiveRouteSnapshot(List.of(), null);
        }
        return new ActiveRouteSnapshot(getStopsForRoute(activeRoute.id), activeRoute.sortedSignature);
    }

    @NonNull
    @Transaction
    default ActiveRouteSnapshot getRouteSnapshot(final long routeId) {
        final RouteEntity route = getRouteById(routeId);
        if (route == null) {
            return getActiveRouteSnapshot();
        }
        return new ActiveRouteSnapshot(getStopsForRoute(routeId), route.sortedSignature);
    }

    @Transaction
    default long createRoute(@NonNull final String name, final long nowMillis) {
        deactivateAllRoutes();
        return insertRoute(new RouteEntity(name, nowMillis, nowMillis, true));
    }

    @Transaction
    default void setActiveRoute(final long routeId, final long nowMillis) {
        deactivateAllRoutes();
        activateRoute(routeId, nowMillis);
    }

    @NonNull
    @Transaction
    default List<RouteStopEntity> switchActiveRoute(final long routeId, final long nowMillis) {
        return switchActiveRouteSnapshot(routeId, nowMillis).stops();
    }

    @NonNull
    @Transaction
    default ActiveRouteSnapshot switchActiveRouteSnapshot(final long routeId, final long nowMillis) {
        final RouteEntity target = getRouteById(routeId);
        if (target == null) {
            return getActiveRouteSnapshot();
        }
        deactivateAllRoutes();
        activateRoute(routeId, nowMillis);
        return new ActiveRouteSnapshot(getStopsForRoute(routeId), target.sortedSignature);
    }

    @Transaction
    default long duplicateRoute(final long sourceRouteId,
                                @NonNull final String newName,
                                final boolean onlyOpenStops,
                                final long nowMillis) {
        final RouteEntity source = getRouteById(sourceRouteId);
        if (source == null) {
            return -1L;
        }
        final List<RouteStopEntity> sourceStops = getStopsForRoute(sourceRouteId);
        final String copiedSortedSignature = onlyOpenStops ? null : source.sortedSignature;
        deactivateAllRoutes();
        final long newRouteId = insertRoute(
                new RouteEntity(newName, nowMillis, nowMillis, true, copiedSortedSignature));
        final List<RouteStopEntity> copiedStops = new ArrayList<>(sourceStops.size());
        int position = 0;
        for (final RouteStopEntity stop : sourceStops) {
            if (onlyOpenStops
                    && stop.stopRole == StopRole.STOP
                    && stop.deliveryStatus == DeliveryStatus.DELIVERED) {
                continue;
            }
            copiedStops.add(new RouteStopEntity(
                    newRouteId,
                    position++,
                    stop.isMyPosition,
                    stop.title,
                    stop.subtitle,
                    stop.address,
                    stop.lat,
                    stop.lon,
                    DeliveryStatus.PENDING,
                    stop.stopRole,
                    stop.stopOrder));
        }
        if (!copiedStops.isEmpty()) {
            insertStops(copiedStops);
        }
        return newRouteId;
    }

    @NonNull
    @Transaction
    default DeleteRouteOutcome deleteRouteAndEnsureActive(final long routeId, final long nowMillis) {
        final RouteEntity target = getRouteById(routeId);
        if (target == null) {
            final ActiveRouteSnapshot snapshot = getActiveRouteSnapshot();
            return new DeleteRouteOutcome(false, snapshot.stops(), snapshot.sortedSignature());
        }
        final boolean wasActive = target.isActive;
        deleteRouteById(routeId);
        if (wasActive) {
            final RouteEntity fallback = getMostRecentRoute();
            if (fallback != null) {
                activateRoute(fallback.id, nowMillis);
                return new DeleteRouteOutcome(
                        true,
                        getStopsForRoute(fallback.id),
                        fallback.sortedSignature);
            }
            return new DeleteRouteOutcome(true, List.of(), null);
        }
        final ActiveRouteSnapshot snapshot = getActiveRouteSnapshot();
        return new DeleteRouteOutcome(false, snapshot.stops(), snapshot.sortedSignature());
    }

    @Transaction
    default void saveActiveRoute(@NonNull final List<RouteStopEntity> stops, final long nowMillis) {
        saveActiveRoute(stops, "", nowMillis);
    }

    @Transaction
    default void saveActiveRoute(@NonNull final List<RouteStopEntity> stops,
                                 @NonNull final String defaultName,
                                 final long nowMillis) {
        final RouteEntity activeRoute = getActiveRoute();
        if (stops.isEmpty()) {
            if (activeRoute != null) {
                deleteStopsForRoute(activeRoute.id);
                updateRouteSortedSignature(activeRoute.id, null, nowMillis);
            }
            return;
        }
        final long routeId;
        if (activeRoute != null) {
            routeId = activeRoute.id;
            updateRouteTimestamp(routeId, nowMillis);
        } else {
            deactivateAllRoutes();
            routeId = insertRoute(new RouteEntity(defaultName, nowMillis, nowMillis, true));
        }
        deleteStopsForRoute(routeId);
        for (final RouteStopEntity stop : stops) {
            stop.routeId = routeId;
        }
        insertStops(stops);
    }

    @Transaction
    default void saveSortedActiveRoute(@NonNull final List<RouteStopEntity> stops,
                                       @NonNull final String defaultName,
                                       @Nullable final String sortedSignature,
                                       final long nowMillis) {
        final RouteEntity activeRoute = getActiveRoute();
        if (stops.isEmpty()) {
            if (activeRoute != null) {
                deleteStopsForRoute(activeRoute.id);
                updateRouteSortedSignature(activeRoute.id, null, nowMillis);
            }
            return;
        }
        final long routeId;
        if (activeRoute != null) {
            routeId = activeRoute.id;
            updateRouteSortedSignature(routeId, sortedSignature, nowMillis);
        } else {
            deactivateAllRoutes();
            routeId = insertRoute(
                    new RouteEntity(defaultName, nowMillis, nowMillis, true, sortedSignature));
        }
        deleteStopsForRoute(routeId);
        for (final RouteStopEntity stop : stops) {
            stop.routeId = routeId;
        }
        insertStops(stops);
    }

    @Transaction
    default void updateActiveRouteStopDeliveryStatus(final int position,
                                                     @NonNull final DeliveryStatus status,
                                                     final long nowMillis) {
        final RouteEntity activeRoute = getActiveRoute();
        if (activeRoute == null) {
            return;
        }
        updateStopDeliveryStatus(activeRoute.id, position, status);
        updateRouteTimestamp(activeRoute.id, nowMillis);
    }

    @Transaction
    default void updateActiveRouteStopOrder(final int position,
                                            @NonNull final StopOrder stopOrder,
                                            final long nowMillis) {
        final RouteEntity activeRoute = getActiveRoute();
        if (activeRoute == null) {
            return;
        }
        updateStopOrder(activeRoute.id, position, stopOrder);
        updateRouteTimestamp(activeRoute.id, nowMillis);
    }
}
