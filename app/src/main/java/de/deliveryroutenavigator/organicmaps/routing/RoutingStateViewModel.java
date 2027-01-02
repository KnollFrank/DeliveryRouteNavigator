package de.deliveryroutenavigator.organicmaps.routing;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.Router;
import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.routing.RoutingController;
import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteEntity;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteRepository;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class RoutingStateViewModel extends AndroidViewModel {

    private static final double METERS_PER_KILOMETER = 1000.0;

    public record RoadPathFailure(
            int generation,
            @NonNull Route route,
            @NonNull List<List<LatLon>> legPolylines) {
    }

    private final RouteRepository routeRepository;
    private final RoadLegCacheRepository roadLegCacheRepository;
    private final SettingsPreferences settingsPreferences;
    private final ExecutorService distanceCalculationExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<Boolean> routeBuilding = new MutableLiveData<>(false);
    private final MutableLiveData<Double> routeDistanceKm = new MutableLiveData<>(null);
    private final MutableLiveData<List<List<LatLon>>> routeLegPolylines = new MutableLiveData<>(List.of());
    private final MutableLiveData<RouteSchedule> routeSchedule = new MutableLiveData<>(null);
    private final MutableLiveData<RoadPathFailure> roadPathFailure = new MutableLiveData<>(null);
    private final MutableLiveData<Route> currentRoute = new MutableLiveData<>();
    private final MutableLiveData<RouteSortState> routeSortState = new MutableLiveData<>(RouteSortState.UNSORTED);
    private final MutableLiveData<SingleStopNavigationSession> singleStopNavigationSession = new MutableLiveData<>(null);
    private final MutableLiveData<StopArrivalEvent> activeArrivalConfirmation = new MutableLiveData<>(null);
    private final Set<Integer> notifiedPassedStopIndices = new HashSet<>();
    private final Set<String> dismissedMissingMapIds = new HashSet<>();
    private final AtomicInteger distanceCalculationGeneration = new AtomicInteger();
    private boolean routeEditedBeforeInitialLoad;
    private boolean simulating;
    @Nullable
    private String activeRouteSortedSignature;
    @Nullable
    private List<LatLon> lastCalculatedCoordinates;
    @Nullable
    private List<Double> lastLegDurationsSeconds;
    private boolean lastCalculationSucceeded;

    private final RouteRepository.ActiveRouteStopDeliveryStatusListener externalStopStatusListener =
            this::applyExternalStopDeliveryStatusUpdate;

    private final Runnable roadLegCacheInvalidationListener =
            () -> mainHandler.post(this::handleRoadLegCacheInvalidated);

    public RoutingStateViewModel(@NonNull final Application application) {
        super(application);
        final DeliveryRouteNavigatorApplication app =
                DeliveryRouteNavigatorApplication.getInstance(application);
        this.routeRepository = app.getRouteRepository();
        this.roadLegCacheRepository = app.getRoadLegCacheRepository();
        this.settingsPreferences = SettingsPreferences.of(application);
        this.routeRepository.addStopDeliveryStatusListener(externalStopStatusListener);
        this.roadLegCacheRepository.addInvalidationListener(roadLegCacheInvalidationListener);
        this.routeRepository.loadActiveRoute(loadedRoute -> {
            if (!routeEditedBeforeInitialLoad) {
                activeRouteSortedSignature = loadedRoute.sortedSignature();
                currentRoute.setValue(loadedRoute.route());
                updateRouteSortState(loadedRoute.route());
                recalculateRouteDistanceIfNeeded();
            }
        });
    }

    public static RoutingStateViewModel of(final FragmentActivity activity) {
        return new ViewModelProvider(activity).get(RoutingStateViewModel.class);
    }

    @Override
    protected void onCleared() {
        super.onCleared();
        routeRepository.removeStopDeliveryStatusListener(externalStopStatusListener);
        roadLegCacheRepository.removeInvalidationListener(roadLegCacheInvalidationListener);
        distanceCalculationGeneration.incrementAndGet();
        mainHandler.removeCallbacksAndMessages(null);
        distanceCalculationExecutor.shutdownNow();
    }

    private void handleRoadLegCacheInvalidated() {
        lastCalculatedCoordinates = null;
        lastLegDurationsSeconds = null;
        lastCalculationSucceeded = false;
        recalculateRouteDistanceIfNeeded();
    }

    private void applyExternalStopDeliveryStatusUpdate(final int stopIndex,
                                                       @NonNull final DeliveryStatus deliveryStatus) {
        final Route route = currentRoute.getValue();
        if (route == null || stopIndex < 0 || stopIndex >= route.stops().size()) {
            return;
        }
        if (route.stops().get(stopIndex).deliveryStatus() == deliveryStatus) {
            return;
        }
        routeEditedBeforeInitialLoad = true;
        final Route updatedRoute = route.withStopDeliveryStatus(stopIndex, deliveryStatus);
        currentRoute.setValue(updatedRoute);
        recomputeRouteSchedule(updatedRoute);
        clearActiveArrivalConfirmationIfMatches(stopIndex);
    }

    public void setRouteBuilding(final boolean building) {
        final Boolean current = routeBuilding.getValue();
        if (current == null || current != building) {
            routeBuilding.setValue(building);
        }
    }

    public LiveData<Boolean> isRouteBuilding() {
        return routeBuilding;
    }

    public void setRouteDistanceKm(@Nullable final Double distanceKm) {
        if (!Objects.equals(routeDistanceKm.getValue(), distanceKm)) {
            routeDistanceKm.setValue(distanceKm);
        }
    }

    public LiveData<Double> getRouteDistanceKm() {
        return routeDistanceKm;
    }

    public LiveData<List<List<LatLon>>> getRouteLegPolylines() {
        return routeLegPolylines;
    }

    @NonNull
    public LiveData<RouteSchedule> getRouteSchedule() {
        return routeSchedule;
    }

    @Nullable
    public RouteSchedule getCurrentRouteSchedule() {
        return routeSchedule.getValue();
    }

    public int getDefaultStopServiceDurationSeconds() {
        return settingsPreferences.getDefaultStopServiceDurationSeconds();
    }

    public LiveData<RoadPathFailure> getRoadPathFailure() {
        return roadPathFailure;
    }

    private void setRouteLegPolylines(@NonNull final List<List<LatLon>> polylines) {
        if (!Objects.equals(routeLegPolylines.getValue(), polylines)) {
            routeLegPolylines.setValue(polylines);
        }
    }

    private void setRouteSchedule(@Nullable final RouteSchedule schedule) {
        if (!Objects.equals(routeSchedule.getValue(), schedule)) {
            routeSchedule.setValue(schedule);
        }
    }

    public void refreshScheduleAndSettingsState() {
        final Route route = currentRoute.getValue();
        if (route == null) {
            setRouteSchedule(null);
            return;
        }
        updateRouteSortState(route);
        recomputeRouteSchedule(route);
    }

    private void recomputeRouteSchedule(@Nullable final Route route) {
        if (route == null || route.isEmpty()) {
            setRouteSchedule(null);
            return;
        }
        final List<Double> legDurations = route.size() < 2 ? List.of() : lastLegDurationsSeconds;
        final RouteSchedule schedule = RouteScheduleCalculator.calculate(
                route,
                legDurations,
                settingsPreferences.getDefaultStopServiceDurationSeconds(),
                TimeWindowFormatter.currentSecondsOfDay());
        setRouteSchedule(schedule);
    }

    public void recalculateRouteDistanceIfNeeded() {
        final Route route = currentRoute.getValue();
        if (route == null || route.size() < 2) {
            distanceCalculationGeneration.incrementAndGet();
            lastCalculatedCoordinates = null;
            lastLegDurationsSeconds = List.of();
            lastCalculationSucceeded = false;
            setRouteBuilding(false);
            setRouteDistanceKm(null);
            setRouteLegPolylines(List.of());
            roadPathFailure.setValue(null);
            recomputeRouteSchedule(route);
            return;
        }
        if (!Map.isEngineCreated()) {
            return;
        }
        final List<LatLon> coordinates = toCoordinates(route);
        if (coordinates.equals(lastCalculatedCoordinates)
                && (lastCalculationSucceeded || Boolean.TRUE.equals(routeBuilding.getValue()))) {
            if (lastCalculationSucceeded) {
                recomputeRouteSchedule(route);
            }
            return;
        }
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isNavigating()
                && !routingController.isPlanning()
                && Router.get() != Router.Vehicle) {
            Router.set(Router.Vehicle);
        }
        final int generation = distanceCalculationGeneration.incrementAndGet();
        lastCalculatedCoordinates = coordinates;
        lastLegDurationsSeconds = null;
        lastCalculationSucceeded = false;
        setRouteBuilding(true);
        setRouteDistanceKm(null);
        setRouteLegPolylines(List.of());
        setRouteSchedule(null);
        roadPathFailure.setValue(null);

        final BooleanSupplier isCanceled = () -> generation != distanceCalculationGeneration.get();
        distanceCalculationExecutor.execute(() -> {
            final RoadPathCalculator.CalculatedRoadPath result =
                    calculateRoadPathSafely(coordinates, roadLegCacheRepository, isCanceled);
            mainHandler.post(() -> {
                if (generation != distanceCalculationGeneration.get()) {
                    return;
                }
                setRouteBuilding(false);
                if (result != null
                        && result.isComplete()
                        && Double.isFinite(result.totalDistanceMeters())
                        && result.totalDistanceMeters() >= 0.0) {
                    lastCalculationSucceeded = true;
                    lastLegDurationsSeconds = result.legDurationsSeconds();
                    setRouteDistanceKm(result.totalDistanceMeters() / METERS_PER_KILOMETER);
                    setRouteLegPolylines(result.legPolylines());
                    roadPathFailure.setValue(null);
                    recomputeRouteSchedule(currentRoute.getValue());
                } else {
                    lastCalculationSucceeded = false;
                    lastLegDurationsSeconds = null;
                    setRouteDistanceKm(null);
                    setRouteLegPolylines(List.of());
                    setRouteSchedule(null);
                    final List<List<LatLon>> partialLegs =
                            result != null ? result.legPolylines() : List.of();
                    roadPathFailure.setValue(new RoadPathFailure(generation, route, partialLegs));
                }
            });
        });
    }

    @NonNull
    private static List<LatLon> toCoordinates(@NonNull final Route route) {
        final List<Stop> stops = route.stops();
        final List<LatLon> coordinates = new ArrayList<>(stops.size());
        for (final Stop stop : stops) {
            coordinates.add(new LatLon(stop.mapObject().getLat(), stop.mapObject().getLon()));
        }
        return coordinates;
    }

    @Nullable
    private static RoadPathCalculator.CalculatedRoadPath calculateRoadPathSafely(
            @NonNull final List<LatLon> coordinates,
            @NonNull final RoadLegCacheRepository cacheRepository,
            @NonNull final BooleanSupplier isCanceled) {
        try {
            return RoadPathCalculator.calculateDetailed(coordinates, cacheRepository, isCanceled);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    public boolean isSimulating() {
        return simulating;
    }

    public void setSimulating(final boolean simulating) {
        this.simulating = simulating;
    }

    public boolean markStopNotified(final int stopIndex) {
        return notifiedPassedStopIndices.add(stopIndex);
    }

    public void clearNotifiedStops() {
        notifiedPassedStopIndices.clear();
    }

    public void setCurrentRoute(@Nullable final Route route) {
        updateActiveRoute(route, false);
    }

    public void setSortedCurrentRoute(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        updateActiveRoute(route, true);
    }

    private void updateActiveRoute(@Nullable final Route route, final boolean markAsSorted) {
        routeEditedBeforeInitialLoad = true;
        final Route safeRoute = route != null ? route : Route.empty();
        if (safeRoute.isEmpty()) {
            activeRouteSortedSignature = null;
            dismissedMissingMapIds.clear();
            clearActiveArrivalConfirmation();
        } else {
            if (markAsSorted) {
                activeRouteSortedSignature = RouteSortFingerprint.of(
                        safeRoute,
                        settingsPreferences.getDefaultStopServiceDurationSeconds());
            }
            final StopArrivalEvent currentArrival = activeArrivalConfirmation.getValue();
            if (currentArrival != null
                    && (currentArrival.stopIndex() < 0
                    || currentArrival.stopIndex() >= safeRoute.stops().size())) {
                clearActiveArrivalConfirmation();
            }
        }
        currentRoute.setValue(safeRoute);
        updateRouteSortState(safeRoute);
        final String defaultName = RouteNameFormatter.defaultRouteName(System.currentTimeMillis());
        if (markAsSorted) {
            routeRepository.saveSortedActiveRoute(safeRoute, defaultName, activeRouteSortedSignature);
        } else {
            routeRepository.saveActiveRoute(safeRoute, defaultName);
        }
        recalculateRouteDistanceIfNeeded();
    }

    @NonNull
    public LiveData<List<RouteSummary>> getSavedRoutesLiveData() {
        return routeRepository.observeRouteSummaries();
    }

    @NonNull
    public LiveData<RouteEntity> getActiveRouteMetaLiveData() {
        return routeRepository.observeActiveRoute();
    }

    public void createNewRoute(@NonNull final String name, @Nullable final Runnable onCreated) {
        final String normalizedName = normalizeRouteName(name);
        routeRepository.createRoute(
                normalizedName,
                createdRoute -> {
                    applySwitchedRoute(createdRoute.route(), createdRoute.sortedSignature());
                    if (onCreated != null) {
                        onCreated.run();
                    }
                });
    }

    public void switchRoute(final long routeId, @Nullable final Consumer<Route> onSwitched) {
        routeRepository.switchActiveRoute(
                routeId,
                switchedRoute -> {
                    applySwitchedRoute(switchedRoute.route(), switchedRoute.sortedSignature());
                    if (onSwitched != null) {
                        onSwitched.accept(switchedRoute.route());
                    }
                });
    }

    public void renameRoute(final long routeId, @NonNull final String newName) {
        routeRepository.renameRoute(routeId, normalizeRouteName(newName));
    }

    public void duplicateRoute(final long sourceRouteId,
                               @NonNull final String newName,
                               final boolean onlyOpenStops,
                               @Nullable final Consumer<Route> onDuplicated) {
        final String normalizedName = normalizeRouteName(newName);
        routeRepository.duplicateRoute(
                sourceRouteId,
                normalizedName,
                onlyOpenStops,
                duplicatedRoute -> {
                    applySwitchedRoute(duplicatedRoute.route(), duplicatedRoute.sortedSignature());
                    if (onDuplicated != null) {
                        onDuplicated.accept(duplicatedRoute.route());
                    }
                });
    }

    public void deleteRoute(final long routeId,
                            @Nullable final Consumer<RouteRepository.DeleteRouteResult> onDeleted) {
        routeRepository.deleteRoute(
                routeId,
                result -> {
                    if (result.activeRouteChanged()) {
                        applySwitchedRoute(result.activeRoute(), result.activeSortedSignature());
                    }
                    if (onDeleted != null) {
                        onDeleted.accept(result);
                    }
                });
    }

    private void applySwitchedRoute(@NonNull final Route route,
                                    @Nullable final String sortedSignature) {
        routeEditedBeforeInitialLoad = true;
        activeRouteSortedSignature = sortedSignature;
        dismissedMissingMapIds.clear();
        notifiedPassedStopIndices.clear();
        clearActiveArrivalConfirmation();
        clearSingleStopNavigation();
        distanceCalculationGeneration.incrementAndGet();
        lastCalculatedCoordinates = null;
        lastLegDurationsSeconds = null;
        lastCalculationSucceeded = false;
        setRouteSchedule(null);
        currentRoute.setValue(route);
        updateRouteSortState(route);
        recalculateRouteDistanceIfNeeded();
    }

    private void updateRouteSortState(@NonNull final Route route) {
        final RouteSortState nextState = RouteSortFingerprint.evaluate(
                route,
                activeRouteSortedSignature,
                settingsPreferences.getDefaultStopServiceDurationSeconds());
        if (routeSortState.getValue() != nextState) {
            routeSortState.setValue(nextState);
        }
    }

    @NonNull
    private static String normalizeRouteName(@Nullable final String rawName) {
        if (rawName != null) {
            final String trimmed = rawName.trim();
            if (!trimmed.isEmpty()) {
                return trimmed;
            }
        }
        return RouteNameFormatter.defaultRouteName(System.currentTimeMillis());
    }

    public void markMissingMapsDismissed(@NonNull final String[] countryIds) {
        for (final String countryId : countryIds) {
            if (countryId != null && !countryId.isEmpty()) {
                dismissedMissingMapIds.add(countryId);
            }
        }
    }

    public void clearDismissedMissingMap(@NonNull final String countryId) {
        dismissedMissingMapIds.remove(countryId);
    }

    public boolean hasUndismissedMissingMap(@NonNull final Collection<String> countryIds) {
        for (final String countryId : countryIds) {
            if (!dismissedMissingMapIds.contains(countryId)) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    public Route getCurrentRoute() {
        return currentRoute.getValue();
    }

    public LiveData<Route> getCurrentRouteLiveData() {
        return currentRoute;
    }

    @NonNull
    public LiveData<RouteSortState> getRouteSortStateLiveData() {
        return routeSortState;
    }

    public LiveData<SingleStopNavigationSession> getSingleStopNavigationSessionLiveData() {
        return singleStopNavigationSession;
    }

    @Nullable
    public SingleStopNavigationSession getSingleStopNavigationSession() {
        return singleStopNavigationSession.getValue();
    }

    public void setSingleStopNavigationSession(@Nullable final SingleStopNavigationSession session) {
        if (!Objects.equals(singleStopNavigationSession.getValue(), session)) {
            singleStopNavigationSession.setValue(session);
        }
    }

    public void clearSingleStopNavigation() {
        setSingleStopNavigationSession(null);
    }

    public void updateStopDeliveryStatus(final int stopIndex, @NonNull final DeliveryStatus deliveryStatus) {
        final Route route = currentRoute.getValue();
        if (route == null || stopIndex < 0 || stopIndex >= route.stops().size()) {
            return;
        }
        routeEditedBeforeInitialLoad = true;
        final Route updatedRoute = route.withStopDeliveryStatus(stopIndex, deliveryStatus);
        currentRoute.setValue(updatedRoute);
        recomputeRouteSchedule(updatedRoute);
        routeRepository.updateActiveRouteStopDeliveryStatus(stopIndex, deliveryStatus);
        clearActiveArrivalConfirmationIfMatches(stopIndex);
    }

    public void updateStopOrder(final int stopIndex, @NonNull final StopOrder stopOrder) {
        Objects.requireNonNull(stopOrder, "stopOrder");
        final Route route = currentRoute.getValue();
        if (route == null
                || stopIndex < 0
                || stopIndex >= route.stops().size()
                || route.isStartIndex(stopIndex)
                || route.isEndIndex(stopIndex)) {
            return;
        }
        if (route.stops().get(stopIndex).stopOrder() == stopOrder) {
            return;
        }
        routeEditedBeforeInitialLoad = true;
        final Route updatedRoute = route.withStopOrder(stopIndex, stopOrder);
        currentRoute.setValue(updatedRoute);
        updateRouteSortState(updatedRoute);
        routeRepository.updateActiveRouteStopOrder(stopIndex, stopOrder);
    }

    public void updateStopTimeWindow(final int stopIndex,
                                     @Nullable final Integer earliestArrivalMinuteOfDay,
                                     @Nullable final Integer latestArrivalMinuteOfDay) {
        final Route route = currentRoute.getValue();
        if (route == null
                || stopIndex < 0
                || stopIndex >= route.stops().size()
                || route.isStartIndex(stopIndex)
                || route.isEndIndex(stopIndex)) {
            return;
        }
        final Stop currentStop = route.stops().get(stopIndex);
        if (Objects.equals(currentStop.earliestArrivalMinuteOfDay(), earliestArrivalMinuteOfDay)
                && Objects.equals(currentStop.latestArrivalMinuteOfDay(), latestArrivalMinuteOfDay)) {
            return;
        }
        routeEditedBeforeInitialLoad = true;
        final Route updatedRoute =
                route.withStopTimeWindow(stopIndex, earliestArrivalMinuteOfDay, latestArrivalMinuteOfDay);
        currentRoute.setValue(updatedRoute);
        updateRouteSortState(updatedRoute);
        recomputeRouteSchedule(updatedRoute);
        routeRepository.updateActiveRouteStopTimeWindow(
                stopIndex, earliestArrivalMinuteOfDay, latestArrivalMinuteOfDay);
    }

    public void updateStopServiceDuration(final int stopIndex,
                                          @Nullable final Integer serviceDurationSeconds) {
        final Route route = currentRoute.getValue();
        if (route == null
                || stopIndex < 0
                || stopIndex >= route.stops().size()
                || route.isStartIndex(stopIndex)
                || route.isEndIndex(stopIndex)) {
            return;
        }
        final Stop currentStop = route.stops().get(stopIndex);
        if (Objects.equals(currentStop.serviceDurationSeconds(), serviceDurationSeconds)) {
            return;
        }
        routeEditedBeforeInitialLoad = true;
        final Route updatedRoute = route.withStopServiceDurationSeconds(stopIndex, serviceDurationSeconds);
        currentRoute.setValue(updatedRoute);
        updateRouteSortState(updatedRoute);
        recomputeRouteSchedule(updatedRoute);
        routeRepository.updateActiveRouteStopServiceDuration(stopIndex, serviceDurationSeconds);
    }

    public void updatePlannedStartMinuteOfDay(@Nullable final Integer plannedStartMinuteOfDay) {
        final Route route = currentRoute.getValue();
        if (route == null) {
            return;
        }
        if (Objects.equals(route.plannedStartMinuteOfDay(), plannedStartMinuteOfDay)) {
            return;
        }
        routeEditedBeforeInitialLoad = true;
        final Route updatedRoute = route.withPlannedStartMinuteOfDay(plannedStartMinuteOfDay);
        currentRoute.setValue(updatedRoute);
        updateRouteSortState(updatedRoute);
        recomputeRouteSchedule(updatedRoute);
        routeRepository.updateActiveRoutePlannedStartMinuteOfDay(
                plannedStartMinuteOfDay,
                RouteNameFormatter.defaultRouteName(System.currentTimeMillis()));
    }

    @NonNull
    public LiveData<StopArrivalEvent> getActiveArrivalConfirmationLiveData() {
        return activeArrivalConfirmation;
    }

    @Nullable
    public StopArrivalEvent getActiveArrivalConfirmation() {
        return activeArrivalConfirmation.getValue();
    }

    public void setActiveArrivalConfirmation(@Nullable final StopArrivalEvent event) {
        if (!Objects.equals(activeArrivalConfirmation.getValue(), event)) {
            activeArrivalConfirmation.setValue(event);
        }
    }

    public void clearActiveArrivalConfirmation() {
        setActiveArrivalConfirmation(null);
    }

    private void clearActiveArrivalConfirmationIfMatches(final int stopIndex) {
        final StopArrivalEvent currentArrival = activeArrivalConfirmation.getValue();
        if (currentArrival != null && currentArrival.stopIndex() == stopIndex) {
            clearActiveArrivalConfirmation();
        }
    }
}
