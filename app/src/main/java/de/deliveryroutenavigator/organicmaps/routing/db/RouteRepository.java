package de.deliveryroutenavigator.organicmaps.routing.db;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteSummary;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;

public class RouteRepository {

    public interface ActiveRouteStopDeliveryStatusListener {

        void onStopDeliveryStatusUpdated(int stopIndex, @NonNull DeliveryStatus deliveryStatus);
    }

    public record LoadedRoute(
            @NonNull Route route,
            @Nullable String sortedSignature) {
    }

    public record DeleteRouteResult(
            boolean activeRouteChanged,
            @NonNull Route activeRoute,
            @Nullable String activeSortedSignature) {
    }

    private final RouteDao routeDao;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Set<ActiveRouteStopDeliveryStatusListener> stopDeliveryStatusListeners =
            new CopyOnWriteArraySet<>();
    private final LiveData<RouteEntity> activeRouteLiveData;
    private final MediatorLiveData<List<RouteSummary>> routeSummariesLiveData = new MediatorLiveData<>();

    public RouteRepository(@NonNull final RouteDatabase database) {
        Objects.requireNonNull(database, "database");
        this.routeDao = database.routeDao();
        this.activeRouteLiveData = routeDao.observeActiveRoute();
        routeSummariesLiveData.addSource(
                routeDao.observeAllRoutesWithStops(),
                routesWithStops -> {
                    final List<RouteSummary> summaries = new ArrayList<>();
                    if (routesWithStops != null) {
                        for (final RouteWithStops item : routesWithStops) {
                            summaries.add(RouteSummary.from(item));
                        }
                    }
                    routeSummariesLiveData.setValue(List.copyOf(summaries));
                });
    }

    @NonNull
    public LiveData<RouteEntity> observeActiveRoute() {
        return activeRouteLiveData;
    }

    @NonNull
    public LiveData<List<RouteSummary>> observeRouteSummaries() {
        return routeSummariesLiveData;
    }

    public void loadActiveRoute(@NonNull final Consumer<LoadedRoute> onLoaded) {
        Objects.requireNonNull(onLoaded, "onLoaded");
        dbExecutor.execute(() -> {
            final RouteDao.ActiveRouteSnapshot snapshot = routeDao.getActiveRouteSnapshot();
            final LoadedRoute loaded = new LoadedRoute(
                    RouteEntityMapper.toRoute(snapshot.stops(), snapshot.plannedStartMinuteOfDay()),
                    snapshot.sortedSignature());
            mainHandler.post(() -> onLoaded.accept(loaded));
        });
    }

    public void saveActiveRoute(@NonNull final Route route, @NonNull final String defaultName) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(defaultName, "defaultName");
        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(route, 0L);
        final Integer plannedStart = route.plannedStartMinuteOfDay();
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.saveActiveRoute(entities, defaultName, plannedStart, nowMillis));
    }

    public void saveSortedActiveRoute(@NonNull final Route route,
                                      @NonNull final String defaultName,
                                      @Nullable final String sortedSignature) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(defaultName, "defaultName");
        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(route, 0L);
        final Integer plannedStart = route.plannedStartMinuteOfDay();
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.saveSortedActiveRoute(
                entities, defaultName, sortedSignature, plannedStart, nowMillis));
    }

    public void addStopDeliveryStatusListener(
            @NonNull final ActiveRouteStopDeliveryStatusListener listener) {
        stopDeliveryStatusListeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void removeStopDeliveryStatusListener(
            @NonNull final ActiveRouteStopDeliveryStatusListener listener) {
        stopDeliveryStatusListeners.remove(Objects.requireNonNull(listener, "listener"));
    }

    public void updateActiveRouteStopDeliveryStatus(final int stopIndex,
                                                    @NonNull final DeliveryStatus deliveryStatus) {
        Objects.requireNonNull(deliveryStatus, "deliveryStatus");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> {
            routeDao.updateActiveRouteStopDeliveryStatus(stopIndex, deliveryStatus, nowMillis);
            mainHandler.post(() -> {
                for (final ActiveRouteStopDeliveryStatusListener listener : stopDeliveryStatusListeners) {
                    listener.onStopDeliveryStatusUpdated(stopIndex, deliveryStatus);
                }
            });
        });
    }

    public void updateActiveRouteStopOrder(final int stopIndex,
                                           @NonNull final StopOrder stopOrder) {
        Objects.requireNonNull(stopOrder, "stopOrder");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.updateActiveRouteStopOrder(stopIndex, stopOrder, nowMillis));
    }

    public void updateActiveRouteStopTimeWindow(final int stopIndex,
                                                @Nullable final Integer earliestMinuteOfDay,
                                                @Nullable final Integer latestMinuteOfDay) {
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.updateActiveRouteStopTimeWindow(
                stopIndex, earliestMinuteOfDay, latestMinuteOfDay, nowMillis));
    }

    public void updateActiveRouteStopServiceDuration(final int stopIndex,
                                                     @Nullable final Integer serviceDurationSeconds) {
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.updateActiveRouteStopServiceDuration(
                stopIndex, serviceDurationSeconds, nowMillis));
    }

    public void updateActiveRoutePlannedStartMinuteOfDay(@Nullable final Integer plannedStartMinuteOfDay,
                                                         @NonNull final String defaultName) {
        Objects.requireNonNull(defaultName, "defaultName");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.updateActiveRoutePlannedStartMinuteOfDay(
                plannedStartMinuteOfDay, defaultName, nowMillis));
    }

    public void createRoute(@NonNull final String name, @NonNull final Consumer<LoadedRoute> onCreated) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(onCreated, "onCreated");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> {
            routeDao.createRoute(name, nowMillis);
            mainHandler.post(() -> onCreated.accept(new LoadedRoute(Route.empty(), null)));
        });
    }

    public void switchActiveRoute(final long routeId, @NonNull final Consumer<LoadedRoute> onSwitched) {
        Objects.requireNonNull(onSwitched, "onSwitched");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> {
            final RouteDao.ActiveRouteSnapshot snapshot =
                    routeDao.switchActiveRouteSnapshot(routeId, nowMillis);
            final LoadedRoute loaded = new LoadedRoute(
                    RouteEntityMapper.toRoute(snapshot.stops(), snapshot.plannedStartMinuteOfDay()),
                    snapshot.sortedSignature());
            mainHandler.post(() -> onSwitched.accept(loaded));
        });
    }

    public void renameRoute(final long routeId, @NonNull final String newName) {
        Objects.requireNonNull(newName, "newName");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> routeDao.updateRouteName(routeId, newName, nowMillis));
    }

    public void duplicateRoute(final long sourceRouteId,
                               @NonNull final String newName,
                               final boolean onlyOpenStops,
                               @NonNull final Consumer<LoadedRoute> onDuplicated) {
        Objects.requireNonNull(newName, "newName");
        Objects.requireNonNull(onDuplicated, "onDuplicated");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> {
            final long newRouteId =
                    routeDao.duplicateRoute(sourceRouteId, newName, onlyOpenStops, nowMillis);
            final RouteDao.ActiveRouteSnapshot snapshot =
                    newRouteId > 0L
                            ? routeDao.getRouteSnapshot(newRouteId)
                            : routeDao.getActiveRouteSnapshot();
            final LoadedRoute loaded = new LoadedRoute(
                    RouteEntityMapper.toRoute(snapshot.stops(), snapshot.plannedStartMinuteOfDay()),
                    snapshot.sortedSignature());
            mainHandler.post(() -> onDuplicated.accept(loaded));
        });
    }

    public void deleteRoute(final long routeId,
                            @NonNull final Consumer<DeleteRouteResult> onDeleted) {
        Objects.requireNonNull(onDeleted, "onDeleted");
        final long nowMillis = System.currentTimeMillis();
        dbExecutor.execute(() -> {
            final RouteDao.DeleteRouteOutcome outcome =
                    routeDao.deleteRouteAndEnsureActive(routeId, nowMillis);
            final Route activeRoute = RouteEntityMapper.toRoute(
                    outcome.activeStops(), outcome.activePlannedStartMinuteOfDay());
            mainHandler.post(() -> onDeleted.accept(
                    new DeleteRouteResult(
                            outcome.activeRouteChanged(),
                            activeRoute,
                            outcome.activeSortedSignature())));
        });
    }
}
