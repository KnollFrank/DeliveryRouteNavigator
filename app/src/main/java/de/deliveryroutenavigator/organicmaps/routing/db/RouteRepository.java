package de.deliveryroutenavigator.organicmaps.routing.db;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.Route;

public class RouteRepository {

    private final RouteDao routeDao;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public RouteRepository(@NonNull final RouteDatabase database) {
        Objects.requireNonNull(database, "database");
        this.routeDao = database.routeDao();
    }

    public void loadActiveRoute(@NonNull final Consumer<Route> onLoaded) {
        Objects.requireNonNull(onLoaded, "onLoaded");
        dbExecutor.execute(() -> {
            final List<RouteStopEntity> stopEntities = routeDao.getActiveRouteStops();
            final Route route = RouteEntityMapper.toRoute(stopEntities);
            mainHandler.post(() -> onLoaded.accept(route));
        });
    }

    public void saveActiveRoute(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(route, 0L);
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.saveActiveRoute(entities, nowMillis));
    }

    public void updateActiveRouteStopDeliveryStatus(final int stopIndex,
                                                    @NonNull final DeliveryStatus deliveryStatus) {
        Objects.requireNonNull(deliveryStatus, "deliveryStatus");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() ->
                routeDao.updateActiveRouteStopDeliveryStatus(stopIndex, deliveryStatus, nowMillis));
    }
}
