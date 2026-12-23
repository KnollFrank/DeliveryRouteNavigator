package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;

@Dao
public interface RouteDao {

    @Nullable
    @Query("SELECT * FROM routes WHERE is_active = 1 ORDER BY updated_at DESC LIMIT 1")
    RouteEntity getActiveRoute();

    @NonNull
    @Query("SELECT * FROM routes ORDER BY updated_at DESC")
    List<RouteEntity> getAllRoutes();

    @NonNull
    @Transaction
    @Query("SELECT * FROM routes ORDER BY updated_at DESC")
    List<RouteWithStops> getAllRoutesWithStops();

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

    @NonNull
    @Transaction
    default List<RouteStopEntity> getActiveRouteStops() {
        final RouteEntity activeRoute = getActiveRoute();
        if (activeRoute == null) {
            return List.of();
        }
        return getStopsForRoute(activeRoute.id);
    }

    @Transaction
    default void setActiveRoute(final long routeId, final long nowMillis) {
        deactivateAllRoutes();
        activateRoute(routeId, nowMillis);
    }

    @Transaction
    default void saveActiveRoute(@NonNull final List<RouteStopEntity> stops, final long nowMillis) {
        final RouteEntity activeRoute = getActiveRoute();
        if (stops.isEmpty()) {
            if (activeRoute != null) {
                deleteRouteById(activeRoute.id);
            }
            return;
        }
        final long routeId;
        if (activeRoute != null) {
            routeId = activeRoute.id;
            updateRouteTimestamp(routeId, nowMillis);
        } else {
            deactivateAllRoutes();
            routeId = insertRoute(new RouteEntity("", nowMillis, nowMillis, true));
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
}
