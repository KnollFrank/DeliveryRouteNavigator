package de.deliveryroutenavigator.organicmaps.routing;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.Router;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationListener;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.routing.CarDirection;
import app.organicmaps.sdk.routing.JunctionInfo;
import app.organicmaps.sdk.routing.PedestrianDirection;
import app.organicmaps.sdk.routing.RouteMarkData;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;
import app.organicmaps.sdk.routing.RoutingInfo;
import app.organicmaps.sdk.util.Distance;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.WindowUtils;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadPromptDialogFragment;
import de.deliveryroutenavigator.settings.ExternalNavigationLauncher;
import de.deliveryroutenavigator.settings.NavigationAppSelection;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class NavigationUiController implements DefaultLifecycleObserver {

    // RouteSimulationProvider emits 1 point per second: 15 m/s corresponds to 54 km/h.
    private static final double SIMULATION_MAX_DIST_METERS = 15.0;
    private static final float ARRIVAL_RADIUS_METERS = 15.0f;

    private final FragmentActivity activity;
    private final Context context;
    private final ActivityMainBinding binding;
    private final LocationHelper locationHelper;
    private final RoutingStateViewModel routingStateViewModel;
    private final Runnable onOverlayVisibilityChanged;
    private final StopArrivalListener stopArrivalListener;
    private final IntConsumer onMyPositionModeChanged;
    private final VoiceGuidanceController voiceGuidanceController;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable navigationTickRunnable = this::handleNavigationTick;
    private final Runnable restoreFullRouteRunnable = this::restoreFullRouteIfIdle;
    private Location currentLocation;
    private boolean isNavigationVisible;
    private boolean keepVoiceOnNextCancel;
    private boolean suppressFullRouteRestoreOnNextCancel;
    private boolean restoreFullRouteOnNextPlanningCancel;
    private int singleStopRequestGeneration;
    private int currentMyPositionMode = LocationState.PENDING_POSITION;

    private final LocationState.ModeChangeListener myPositionModeListener =
            new LocationState.ModeChangeListener() {

                @Override
                public void onMyPositionModeChanged(final int newMode) {
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        handleMyPositionModeChanged(newMode);
                    } else {
                        mainHandler.post(() -> handleMyPositionModeChanged(newMode));
                    }
                }
            };

    // LocationHelper notifies listeners before calling LocationState.nativeLocationUpdated(),
    // so defer reading native state until after the current fix has been processed.
    private final LocationListener locationListener =
            new LocationListener() {

                @Override
                public void onLocationUpdated(@NonNull final Location location) {
                    if (!RoutingController.get().isNavigating()) {
                        return;
                    }
                    currentLocation = location;
                    mainHandler.removeCallbacks(navigationTickRunnable);
                    mainHandler.post(navigationTickRunnable);
                }
            };

    private final RoutingController.Container routingContainer =
            new RoutingController.Container() {

                @Override
                public void showNavigation(final boolean show) {
                    isNavigationVisible = show;
                    binding.navigationBanner.setVisibility(show ? View.VISIBLE : View.GONE);
                    binding.navigationPanel.setVisibility(show ? View.VISIBLE : View.GONE);
                    binding.btnBurgerMenu.setVisibility(show ? View.GONE : View.VISIBLE);
                    binding.mapButtons.setVisibility(show ? View.GONE : View.VISIBLE);
                    keepScreen(show ? WindowUtils.ScreenState.ON : WindowUtils.ScreenState.OFF);
                    syncMyPositionMode();
                    updateRecenterButtonVisibility();
                    if (show) {
                        updateNavigationInfo();
                    }
                    binding.main.post(onOverlayVisibilityChanged);
                }

                @Override
                public void updateMenu() {
                    updateRouteState();
                }

                @Override
                public void onStartRouteBuilding() {
                    updateRouteState();
                }

                @Override
                public void onBuiltRoute() {
                    updateRouteState();
                    maybeStartPendingSingleStopNavigation();
                }

                @Override
                public void onPlanningCancelled() {
                    final SingleStopNavigationSession session =
                            routingStateViewModel.getSingleStopNavigationSession();
                    final boolean shouldRestore =
                            restoreFullRouteOnNextPlanningCancel
                                    || (session != null && session.isAwaitingBuild());
                    restoreFullRouteOnNextPlanningCancel = false;
                    if (session != null && session.isAwaitingBuild()) {
                        routingStateViewModel.clearSingleStopNavigation();
                    }
                    routingStateViewModel.clearNotifiedStops();
                    updateRouteState();
                    if (shouldRestore) {
                        scheduleRestoreFullRouteIfIdle();
                    }
                }

                @Override
                public void onNavigationStarted() {
                    keepScreen(WindowUtils.ScreenState.ON);
                    updateRouteState();
                }

                @Override
                public void onNavigationCancelled() {
                    keepScreen(WindowUtils.ScreenState.OFF);
                    if (!keepVoiceOnNextCancel) {
                        voiceGuidanceController.stopSpeaking();
                    }
                    mainHandler.removeCallbacks(navigationTickRunnable);
                    stopSimulationIfRunning();
                    routingStateViewModel.clearNotifiedStops();
                    routingStateViewModel.clearSingleStopNavigation();
                    updateRouteState();
                    if (!suppressFullRouteRestoreOnNextCancel) {
                        scheduleRestoreFullRouteIfIdle();
                    }
                }

                @Override
                public void onResetToPlanningState() {
                    keepScreen(WindowUtils.ScreenState.OFF);
                    updateRouteState();
                }

                @Override
                public void onCommonBuildError(final int lastResultCode, @NonNull final String[] lastMissingMaps) {
                    final SingleStopNavigationSession session =
                            routingStateViewModel.getSingleStopNavigationSession();
                    if (session != null && session.isAwaitingBuild() && !RoutingController.get().isBuilt()) {
                        routingStateViewModel.clearSingleStopNavigation();
                        restoreFullRouteOnNextPlanningCancel = true;
                    }
                    updateRouteState();
                    final FragmentManager fragmentManager = activity.getSupportFragmentManager();
                    if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed()) {
                        return;
                    }
                    if (fragmentManager.findFragmentByTag(MapDownloadPromptDialogFragment.TAG) != null) {
                        return;
                    }
                    final MapDownloadPromptDialogFragment fragment =
                            MapDownloadPromptDialogFragment.forRoutingError(
                                    fragmentManager.getFragmentFactory(),
                                    activity.getApplicationContext(),
                                    lastResultCode,
                                    lastMissingMaps,
                                    locationHelper.isActive());
                    fragment.show(fragmentManager, MapDownloadPromptDialogFragment.TAG);
                }

                @Override
                public void onDrivingOptionsBuildError() {
                    final SingleStopNavigationSession session =
                            routingStateViewModel.getSingleStopNavigationSession();
                    if (session != null && session.isAwaitingBuild()) {
                        routingStateViewModel.clearSingleStopNavigation();
                        scheduleRestoreFullRouteIfIdle();
                    }
                    updateRouteState();
                    Toast
                            .makeText(context, context.getString(R.string.navigation_build_error, -1), Toast.LENGTH_LONG)
                            .show();
                }
            };

    public NavigationUiController(final FragmentActivity activity,
                                  final ActivityMainBinding binding,
                                  final LocationHelper locationHelper,
                                  final RoutingStateViewModel routingStateViewModel,
                                  final Runnable onOverlayVisibilityChanged,
                                  final StopArrivalListener stopArrivalListener,
                                  final IntConsumer onMyPositionModeChanged) {
        this.activity = activity;
        this.context = activity;
        this.binding = binding;
        this.locationHelper = locationHelper;
        this.routingStateViewModel = routingStateViewModel;
        this.onOverlayVisibilityChanged = onOverlayVisibilityChanged;
        this.stopArrivalListener = stopArrivalListener;
        this.onMyPositionModeChanged = onMyPositionModeChanged;
        this.voiceGuidanceController = new VoiceGuidanceController(context, binding.btnToggleVoice);
        binding.btnStopNavigation.setOnClickListener(_view -> stopNavigation());
        binding.btnRecenter.setOnClickListener(_view -> recenterMap());
    }

    @Override
    public void onStart(@NonNull final LifecycleOwner owner) {
        LocationState.nativeSetListener(myPositionModeListener);
        syncMyPositionMode();
        voiceGuidanceController.start();
        RoutingController.get().attach(routingContainer);
        RoutingController.get().restore();
        keepScreen(RoutingController.get().isNavigating() ? WindowUtils.ScreenState.ON : WindowUtils.ScreenState.OFF);
        updateRecenterButtonVisibility();
        final SingleStopNavigationSession session = routingStateViewModel.getSingleStopNavigationSession();
        if (session != null && session.isAwaitingBuild() && RoutingController.get().isErrorEncountered()) {
            routingStateViewModel.clearSingleStopNavigation();
            scheduleRestoreFullRouteIfIdle();
        } else {
            maybeStartPendingSingleStopNavigation();
        }
    }

    @Override
    public void onResume(@NonNull final LifecycleOwner owner) {
        locationHelper.addListener(locationListener);
    }

    @Override
    public void onPause(@NonNull final LifecycleOwner owner) {
        mainHandler.removeCallbacks(navigationTickRunnable);
        locationHelper.removeListener(locationListener);
    }

    @Override
    public void onStop(@NonNull final LifecycleOwner owner) {
        keepScreen(WindowUtils.ScreenState.OFF);
        voiceGuidanceController.stop();
        LocationState.nativeRemoveListener();
        RoutingController.get().detach(routingContainer);
    }

    private void keepScreen(final WindowUtils.ScreenState screenState) {
        Optional
                .ofNullable(activity.getWindow())
                .map(WindowUtils::of)
                .ifPresent(windowUtils -> windowUtils.keepScreen(screenState));
    }

    private void handleMyPositionModeChanged(final int newMode) {
        currentMyPositionMode = newMode;
        updateRecenterButtonVisibility();
        onMyPositionModeChanged.accept(newMode);
    }

    private void syncMyPositionMode() {
        if (Map.isEngineCreated()) {
            currentMyPositionMode = LocationState.getMode();
        }
    }

    private void updateRecenterButtonVisibility() {
        final boolean showRecenter = isNavigationVisible && currentMyPositionMode == LocationState.NOT_FOLLOW;
        binding.btnRecenter.setVisibility(showRecenter ? View.VISIBLE : View.GONE);
    }

    private void recenterMap() {
        if (Map.isEngineCreated() && LocationState.getMode() == LocationState.NOT_FOLLOW) {
            LocationState.nativeSwitchToNextMode();
        }
    }

    public void cleanupOnFinish() {
        ++singleStopRequestGeneration;
        voiceGuidanceController.stopSpeaking();
        mainHandler.removeCallbacks(navigationTickRunnable);
        mainHandler.removeCallbacks(restoreFullRouteRunnable);
        stopSimulationIfRunning();
    }

    public void startNavigation() {
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isPlanning() || !routingController.isBuilt()) {
            return;
        }
        routingStateViewModel.clearSingleStopNavigation();
        beginRealNavigation();
    }

    public void startSimulatedNavigation() {
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isPlanning() || !routingController.isBuilt()) {
            return;
        }
        routingStateViewModel.clearSingleStopNavigation();
        beginSimulatedNavigation();
    }

    public void startNavigationToStop(final int stopIndex) {
        final NavigationAppSelection selection =
                SettingsPreferences.of(context).getSingleStopNavigationApp();
        if (selection.isExternal()) {
            startExternalNavigationToStop(stopIndex, selection);
            return;
        }
        startNavigationToStop(stopIndex, false);
    }

    public void startSimulatedNavigationToStop(final int stopIndex) {
        if (SettingsPreferences.of(context).getSingleStopNavigationApp().isExternal()) {
            return;
        }
        startNavigationToStop(stopIndex, true);
    }

    private void startExternalNavigationToStop(final int stopIndex,
                                               @NonNull final NavigationAppSelection selection) {
        final Route currentRoute = routingStateViewModel.getCurrentRoute();
        if (currentRoute == null || stopIndex < 0 || stopIndex >= currentRoute.stops().size()) {
            return;
        }
        final Stop targetStop = currentRoute.stops().get(stopIndex);
        if (targetStop.mapObject().isMyPosition()) {
            return;
        }
        cancelPendingStopNavigation();
        ExternalNavigationLauncher.launch(activity, selection, targetStop.mapObject());
    }

    public void cancelPendingStopNavigation() {
        final SingleStopNavigationSession session = routingStateViewModel.getSingleStopNavigationSession();
        if (session == null || !session.isPreparing()) {
            return;
        }
        ++singleStopRequestGeneration;
        restoreFullRouteOnNextPlanningCancel = false;
        final boolean wasAwaitingBuild = session.isAwaitingBuild();
        routingStateViewModel.clearSingleStopNavigation();
        if (wasAwaitingBuild && Map.isEngineCreated()) {
            final RoutingController routingController = RoutingController.get();
            if (routingController.isPlanning()) {
                routingController.cancel();
            }
            scheduleRestoreFullRouteIfIdle();
        }
    }

    private void startNavigationToStop(final int stopIndex, final boolean simulated) {
        if (!Map.isEngineCreated()) {
            return;
        }
        final Route currentRoute = routingStateViewModel.getCurrentRoute();
        if (currentRoute == null || stopIndex < 0 || stopIndex >= currentRoute.stops().size()) {
            return;
        }
        final Stop targetStop = currentRoute.stops().get(stopIndex);
        if (targetStop.mapObject().isMyPosition()) {
            return;
        }

        final int generation = ++singleStopRequestGeneration;
        restoreFullRouteOnNextPlanningCancel = false;
        final MapObject myPosition = locationHelper.getMyPosition();
        if (myPosition != null) {
            buildDirectRouteForStop(stopIndex, targetStop, simulated, myPosition);
            return;
        }

        routingStateViewModel.setSingleStopNavigationSession(
                SingleStopNavigationSession.awaitingLocation(stopIndex, targetStop, simulated));
        fetchCurrentLocationForStop(generation, stopIndex, targetStop, simulated);
    }

    @SuppressLint("MissingPermission")
    private void fetchCurrentLocationForStop(final int generation,
                                             final int stopIndex,
                                             @NonNull final Stop targetStop,
                                             final boolean simulated) {
        LocationProvider
                .of(context.getApplicationContext())
                .fetchCurrentLocation(locationOptional -> {
                    if (generation != singleStopRequestGeneration
                            || activity.isFinishing()
                            || activity.isDestroyed()) {
                        return;
                    }
                    if (locationOptional.isEmpty()) {
                        routingStateViewModel.clearSingleStopNavigation();
                        Toast
                                .makeText(context, R.string.navigation_location_unavailable, Toast.LENGTH_SHORT)
                                .show();
                        return;
                    }
                    final Location location = locationOptional.orElseThrow();
                    final MapObject start =
                            MapObject.createMapObject(
                                    MapObject.MY_POSITION,
                                    context.getString(R.string.my_position),
                                    "",
                                    location.getLatitude(),
                                    location.getLongitude());
                    buildDirectRouteForStop(stopIndex, targetStop, simulated, start);
                });
    }

    private void buildDirectRouteForStop(final int stopIndex,
                                         @NonNull final Stop targetStop,
                                         final boolean simulated,
                                         @NonNull final MapObject start) {
        if (!Map.isEngineCreated()) {
            routingStateViewModel.clearSingleStopNavigation();
            return;
        }
        final RoutingController routingController = RoutingController.get();
        if (routingController.isNavigating()) {
            suppressFullRouteRestoreOnNextCancel = true;
            try {
                stopNavigation(true);
            } finally {
                suppressFullRouteRestoreOnNextCancel = false;
            }
        }
        routingStateViewModel.setSingleStopNavigationSession(
                SingleStopNavigationSession.awaitingBuild(stopIndex, targetStop, simulated));
        Routes.setDirectNavigationRouteOnMap(start, targetStop.mapObject());
    }

    private void maybeStartPendingSingleStopNavigation() {
        final SingleStopNavigationSession session = routingStateViewModel.getSingleStopNavigationSession();
        if (session == null || !session.isAwaitingBuild()) {
            return;
        }
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isPlanning() || !routingController.isBuilt()) {
            return;
        }
        routingStateViewModel.setSingleStopNavigationSession(session.asNavigating());
        if (session.simulated()) {
            beginSimulatedNavigation();
        } else {
            beginRealNavigation();
        }
    }

    private void beginRealNavigation() {
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isPlanning() || !routingController.isBuilt()) {
            return;
        }
        routingStateViewModel.clearNotifiedStops();
        stopSimulationIfRunning();
        routingController.start();
        if (routingController.isNavigating()) {
            collapseBottomSheet();
            updateNavigationInfo();
        }
    }

    private void beginSimulatedNavigation() {
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isPlanning() || !routingController.isBuilt()) {
            return;
        }
        routingStateViewModel.clearNotifiedStops();
        routingController.start();
        if (!routingController.isNavigating()) {
            return;
        }
        final JunctionInfo[] points = Framework.nativeGetRouteJunctionPoints(SIMULATION_MAX_DIST_METERS);
        if (points == null || points.length == 0) {
            Toast
                    .makeText(context, R.string.navigation_no_route_points, Toast.LENGTH_SHORT)
                    .show();
            stopNavigation();
            return;
        }
        startSimulation(points);
        collapseBottomSheet();
        updateNavigationInfo();
    }

    private void scheduleRestoreFullRouteIfIdle() {
        mainHandler.removeCallbacks(restoreFullRouteRunnable);
        mainHandler.post(restoreFullRouteRunnable);
    }

    private void restoreFullRouteIfIdle() {
        if (activity.isFinishing() || activity.isDestroyed() || !Map.isEngineCreated()) {
            return;
        }
        if (routingStateViewModel.hasActiveSingleStopNavigation()) {
            return;
        }
        final RoutingController routingController = RoutingController.get();
        if (routingController.isNavigating() || routingController.isPlanning()) {
            return;
        }
        final Route fullRoute = routingStateViewModel.getCurrentRoute();
        if (fullRoute != null && !fullRoute.stops().isEmpty()) {
            Routes.setRouteOnMap(fullRoute);
        }
    }

    private void collapseBottomSheet() {
        BottomSheetBehavior.from(binding.bottomSheet).setState(BottomSheetBehavior.STATE_COLLAPSED);
    }

    private void handleNavigationTick() {
        if (!RoutingController.get().isNavigating()) {
            return;
        }
        voiceGuidanceController.playPendingNotifications();
        final RoutingInfo info = Framework.nativeGetRouteFollowingInfo();
        final boolean arrived = updateNavigationInfo(Optional.ofNullable(info));

        final Route route = routingStateViewModel.getCurrentRoute();
        final RouteMarkData[] routePoints = Framework.nativeGetRoutePoints();
        final SingleStopNavigationSession singleStopSession =
                routingStateViewModel.getSingleStopNavigationSession();
        if (singleStopSession != null && singleStopSession.isNavigating()) {
            handleSingleStopNavigationTick(singleStopSession, route, info, routePoints, arrived);
            return;
        }

        if (route != null && currentLocation != null) {
            checkStopArrivals(route.stops());
        }

        notifyPassedStops(routePoints);

        if (arrived || isDestinationReached(info, routePoints)) {
            notifyDestinationIfPending(routePoints);
            stopNavigation(false);
        }
    }

    private void handleSingleStopNavigationTick(
            @NonNull final SingleStopNavigationSession singleStopSession,
            @Nullable final Route fullRoute,
            @Nullable final RoutingInfo info,
            @Nullable final RouteMarkData[] routePoints,
            final boolean arrivedFromInfo) {
        final MapObject targetMapObject = singleStopSession.stop().mapObject();
        if (arrivedFromInfo || isSingleStopDestinationReached(targetMapObject, info, routePoints)) {
            notifySingleStopArrivalIfPending(singleStopSession, fullRoute);
            stopNavigation(false);
        }
    }

    private boolean isSingleStopDestinationReached(@NonNull final MapObject targetMapObject,
                                                   @Nullable final RoutingInfo info,
                                                   @Nullable final RouteMarkData[] routePoints) {
        if (isRoutingInfoReachedDestination(info)) {
            return true;
        }
        if (isLocationWithinArrivalRadius(targetMapObject)) {
            return true;
        }
        if (routePoints != null) {
            for (final RouteMarkData point : routePoints) {
                if (point.mPointType == RouteMarkType.Finish && isPointPassed(point)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void notifySingleStopArrivalIfPending(
            @NonNull final SingleStopNavigationSession singleStopSession,
            @Nullable final Route fullRoute) {
        final int resolvedStopIndex = singleStopSession.resolveStopIndex(fullRoute);
        if (!routingStateViewModel.markStopNotified(resolvedStopIndex)) {
            return;
        }
        final MapObject mapObject = singleStopSession.stop().mapObject();
        final boolean isDestination = singleStopSession.isConsideredDestination(resolvedStopIndex, fullRoute);
        final RouteMarkData routeMarkData =
                new RouteMarkData(
                        mapObject.getTitle(),
                        mapObject.getSubtitle(),
                        RouteMarkType.Finish,
                        resolvedStopIndex,
                        true,
                        mapObject.isMyPosition(),
                        true,
                        mapObject.getLat(),
                        mapObject.getLon());
        stopArrivalListener.onStopArrived(
                new StopArrivalEvent(resolvedStopIndex, routeMarkData, isDestination));
    }

    private void checkStopArrivals(@NonNull final List<Stop> stops) {
        for (int i = 0; i < stops.size(); i++) {
            if (i == 0 && stops.size() > 1) {
                continue;
            }
            final Stop stop = stops.get(i);
            final MapObject mapObject = stop.mapObject();
            final boolean isFinish = (i == stops.size() - 1);

            if (isLocationWithinArrivalRadius(mapObject)) {
                if (routingStateViewModel.markStopNotified(i)) {
                    final RouteMarkData routeMarkData =
                            new RouteMarkData(
                                    mapObject.getTitle(),
                                    mapObject.getSubtitle(),
                                    isFinish ? RouteMarkType.Finish : RouteMarkType.Intermediate,
                                    i,
                                    true,
                                    mapObject.isMyPosition(),
                                    true,
                                    mapObject.getLat(),
                                    mapObject.getLon());
                    stopArrivalListener.onStopArrived(
                            new StopArrivalEvent(i, routeMarkData, isFinish));
                }
            }
        }
    }

    private boolean isDestinationReached(final RoutingInfo info, final RouteMarkData[] routePoints) {
        if (isRoutingInfoReachedDestination(info)) {
            return true;
        }
        final Route route = routingStateViewModel.getCurrentRoute();
        if (route != null && !route.stops().isEmpty()) {
            final Stop lastStop = route.stops().get(route.stops().size() - 1);
            if (isLocationWithinArrivalRadius(lastStop.mapObject())) {
                return true;
            }
        }
        if (routePoints != null) {
            for (final RouteMarkData point : routePoints) {
                if (point.mPointType == RouteMarkType.Finish && isPointPassed(point)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean isRoutingInfoReachedDestination(@Nullable final RoutingInfo info) {
        if (Framework.nativeIsRouteFinished()) {
            return true;
        }
        if (info != null) {
            final boolean isPedestrian = Router.getRender() == Router.Pedestrian;
            final boolean reachedDir =
                    isPedestrian ?
                            info.pedestrianDirection == PedestrianDirection.ReachedYourDestination :
                            info.carDirection == CarDirection.ReachedYourDestination;
            if (reachedDir) {
                return true;
            }
            if (info.distToTarget != null && info.distToTarget.isValid()) {
                return (info.distToTarget.mUnits == Distance.Units.Meters
                        && info.distToTarget.mDistance <= ARRIVAL_RADIUS_METERS)
                        || (info.distToTarget.mUnits == Distance.Units.Kilometers
                        && info.distToTarget.mDistance <= 0.015);
            }
        }
        return false;
    }

    private boolean isLocationWithinArrivalRadius(@NonNull final MapObject mapObject) {
        if (currentLocation == null) {
            return false;
        }
        final float[] results = new float[1];
        Location.distanceBetween(
                currentLocation.getLatitude(),
                currentLocation.getLongitude(),
                mapObject.getLat(),
                mapObject.getLon(),
                results);
        return results[0] <= ARRIVAL_RADIUS_METERS;
    }

    private boolean isPointPassed(final RouteMarkData point) {
        if (point.mIsPassed) {
            return true;
        }
        if (currentLocation == null) {
            return false;
        }
        final float[] results = new float[1];
        Location.distanceBetween(
                currentLocation.getLatitude(),
                currentLocation.getLongitude(),
                point.mLat,
                point.mLon,
                results);
        return results[0] <= ARRIVAL_RADIUS_METERS;
    }

    private void notifyPassedStops(@NonNull final RouteMarkData[] routePoints) {
        for (int i = 0; i < routePoints.length; i++) {
            final RouteMarkData point = routePoints[i];
            if (point.mPointType == RouteMarkType.Start || !isPointPassed(point)) {
                continue;
            }
            if (routingStateViewModel.markStopNotified(i)) {
                stopArrivalListener.onStopArrived(
                        new StopArrivalEvent(
                                i,
                                point,
                                point.mPointType == RouteMarkType.Finish));
            }
        }
    }

    private void notifyDestinationIfPending(final RouteMarkData[] routePoints) {
        final Route route = routingStateViewModel.getCurrentRoute();
        if (route != null && !route.stops().isEmpty()) {
            final int finishIndex = route.stops().size() - 1;
            final Stop finishStop = route.stops().get(finishIndex);
            final MapObject mapObject = finishStop.mapObject();
            if (routingStateViewModel.markStopNotified(finishIndex)) {
                final RouteMarkData routeMarkData =
                        new RouteMarkData(
                                mapObject.getTitle(),
                                mapObject.getSubtitle(),
                                RouteMarkType.Finish,
                                finishIndex,
                                true,
                                mapObject.isMyPosition(),
                                true,
                                mapObject.getLat(),
                                mapObject.getLon());
                stopArrivalListener.onStopArrived(new StopArrivalEvent(finishIndex, routeMarkData, true));
            }
            return;
        }
        for (int i = routePoints.length - 1; i >= 0; i--) {
            final RouteMarkData point = routePoints[i];
            if (point.mPointType == RouteMarkType.Finish) {
                if (routingStateViewModel.markStopNotified(i)) {
                    stopArrivalListener.onStopArrived(new StopArrivalEvent(i, point, true));
                }
                return;
            }
        }
    }

    private void stopNavigation() {
        stopNavigation(true);
    }

    private void stopNavigation(final boolean stopVoice) {
        if (stopVoice) {
            voiceGuidanceController.stopSpeaking();
        }
        keepVoiceOnNextCancel = !stopVoice;
        mainHandler.removeCallbacks(navigationTickRunnable);
        stopSimulationIfRunning();
        routingStateViewModel.clearNotifiedStops();
        RoutingController.get().cancel();
        keepVoiceOnNextCancel = false;
    }

    private void startSimulation(final JunctionInfo[] points) {
        if (routingStateViewModel.isSimulating()) {
            locationHelper.stopNavigationSimulation();
        }
        locationHelper.startNavigationSimulation(points);
        routingStateViewModel.setSimulating(true);
    }

    private void stopSimulationIfRunning() {
        if (!routingStateViewModel.isSimulating()) {
            return;
        }
        routingStateViewModel.setSimulating(false);
        locationHelper.stopNavigationSimulation();
    }

    private void updateRouteState() {
        final RoutingController routingController = RoutingController.get();
        final boolean singleStopActive = routingStateViewModel.hasActiveSingleStopNavigation();
        routingStateViewModel.setRouteReadyForNavigation(
                !singleStopActive && routingController.isPlanning() && routingController.isBuilt());
        routingStateViewModel.setRouteBuilding(!singleStopActive && routingController.isBuilding());
        if (!singleStopActive) {
            routingStateViewModel.setRouteDistanceKm(extractRouteDistanceKm(routingController));
        }
    }

    @Nullable
    private static Double extractRouteDistanceKm(@NonNull final RoutingController routingController) {
        if (!routingController.isBuilt()
                || (!routingController.isPlanning() && !routingController.isNavigating())) {
            return null;
        }
        RoutingInfo info = routingController.getCachedRoutingInfo();
        if (info == null && routingController.isPlanning()) {
            info = Framework.nativeGetRouteFollowingInfo();
        }
        return info != null ? RouteDistanceFormatter.toKilometers(info.distToTarget) : null;
    }

    private boolean updateNavigationInfo() {
        return updateNavigationInfo(Optional.ofNullable(Framework.nativeGetRouteFollowingInfo()));
    }

    private boolean updateNavigationInfo(final Optional<RoutingInfo> info) {
        if (info.isEmpty()) {
            return false;
        }
        return updateNavigationInfo(info.orElseThrow());
    }

    private boolean updateNavigationInfo(final RoutingInfo info) {
        final boolean isPedestrian = Router.getRender() == Router.Pedestrian;
        final int turnRes =
                isPedestrian ?
                        info.pedestrianDirection.getTurnRes() :
                        info.carDirection.getTurnRes(info.exitNum);
        binding.ivTurnDirection.setImageResource(turnRes);

        final boolean arrived =
                isPedestrian ?
                        info.pedestrianDirection == PedestrianDirection.ReachedYourDestination :
                        info.carDirection == CarDirection.ReachedYourDestination;

        if (arrived) {
            binding.tvDistToTurn.setText(R.string.navigation_arrived);
            binding.tvNextStreet.setText("");
        } else {
            binding.tvDistToTurn.setText(
                    info.distToTurn != null && info.distToTurn.isValid() ?
                            info.distToTurn.toString(context) :
                            "");
            final String street = !TextUtils.isEmpty(info.nextStreet) ? info.nextStreet : info.currentStreet;
            binding.tvNextStreet.setText(street != null ? street : "");
        }

        final String remainingDistance =
                info.distToTarget != null && info.distToTarget.isValid() ?
                        info.distToTarget.toString(context) :
                        "";
        final String remainingDuration = formatDuration(info.totalTimeInSeconds);
        binding.tvNavRemaining.setText(
                context.getString(
                        R.string.navigation_remaining_format,
                        remainingDuration,
                        remainingDistance));

        return arrived;
    }

    private String formatDuration(final int totalSeconds) {
        final int safeSeconds = Math.max(0, totalSeconds);
        if (safeSeconds < 60) {
            return context.getString(R.string.navigation_duration_under_minute);
        }
        final int totalMinutes = (safeSeconds + 30) / 60;
        if (totalMinutes < 60) {
            return context.getString(R.string.navigation_duration_minutes, totalMinutes);
        }
        return context.getString(
                R.string.navigation_duration_hours_minutes,
                totalMinutes / 60,
                totalMinutes % 60);
    }
}
