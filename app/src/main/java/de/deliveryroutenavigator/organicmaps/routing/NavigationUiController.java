package de.deliveryroutenavigator.organicmaps.routing;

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
import de.deliveryroutenavigator.common.ui.WindowUtils;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadPromptDialogFragment;

public class NavigationUiController implements DefaultLifecycleObserver {

    // RouteSimulationProvider emits 1 point per second: 15 m/s corresponds to 54 km/h.
    private static final double SIMULATION_MAX_DIST_METERS = 15.0;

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
    private Location currentLocation;
    private boolean isNavigationVisible;
    private boolean keepVoiceOnNextCancel;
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
                }

                @Override
                public void onPlanningCancelled() {
                    routingStateViewModel.clearNotifiedStops();
                    updateRouteState();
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
                    updateRouteState();
                }

                @Override
                public void onResetToPlanningState() {
                    keepScreen(WindowUtils.ScreenState.OFF);
                    updateRouteState();
                }

                @Override
                public void onCommonBuildError(final int lastResultCode, @NonNull final String[] lastMissingMaps) {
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
        voiceGuidanceController.stopSpeaking();
        mainHandler.removeCallbacks(navigationTickRunnable);
        stopSimulationIfRunning();
    }

    public void startNavigation() {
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

    public void startSimulatedNavigation() {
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
        if (route != null && currentLocation != null) {
            checkStopArrivals(route.stops());
        }

        final RouteMarkData[] routePoints = Framework.nativeGetRoutePoints();
        notifyPassedStops(routePoints);

        if (arrived || isDestinationReached(info, routePoints)) {
            notifyDestinationIfPending(routePoints);
            stopNavigation(false);
        }
    }

    private void checkStopArrivals(@NonNull final List<Stop> stops) {
        for (int i = 0; i < stops.size(); i++) {
            if (i == 0 && stops.size() > 1) {
                continue;
            }
            final Stop stop = stops.get(i);
            final MapObject mapObject = stop.mapObject();
            final boolean isFinish = (i == stops.size() - 1);

            final float[] results = new float[1];
            Location.distanceBetween(
                    currentLocation.getLatitude(),
                    currentLocation.getLongitude(),
                    mapObject.getLat(),
                    mapObject.getLon(),
                    results);

            if (results[0] <= 15.0f) {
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
                if (info.distToTarget.mUnits == Distance.Units.Meters && info.distToTarget.mDistance <= 15.0) {
                    return true;
                }
                if (info.distToTarget.mUnits == Distance.Units.Kilometers && info.distToTarget.mDistance <= 0.015) {
                    return true;
                }
            }
        }
        final Route route = routingStateViewModel.getCurrentRoute();
        if (route != null && !route.stops().isEmpty() && currentLocation != null) {
            final Stop lastStop = route.stops().get(route.stops().size() - 1);
            final MapObject finishObj = lastStop.mapObject();
            final float[] results = new float[1];
            Location.distanceBetween(
                    currentLocation.getLatitude(),
                    currentLocation.getLongitude(),
                    finishObj.getLat(),
                    finishObj.getLon(),
                    results);
            if (results[0] <= 15.0f) {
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
        return results[0] <= 15.0f;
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
        routingStateViewModel.setRouteReadyForNavigation(
                routingController.isPlanning() && routingController.isBuilt());
        routingStateViewModel.setRouteBuilding(routingController.isBuilding());
        routingStateViewModel.setRouteDistanceKm(extractRouteDistanceKm(routingController));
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
