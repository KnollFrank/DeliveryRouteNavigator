package de.deliveryroutenavigator.organicmaps.routing;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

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
import app.organicmaps.sdk.routing.RoutingController;
import app.organicmaps.sdk.routing.RoutingInfo;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.WindowUtils;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadProgressDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadPromptDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.RoutingResultCodesHelper;
import de.deliveryroutenavigator.overlay.NavigationOverlayData;
import de.deliveryroutenavigator.overlay.NavigationOverlayPermissionHelper;
import de.deliveryroutenavigator.overlay.NavigationOverlayService;
import de.deliveryroutenavigator.settings.ExternalNavigationLauncher;
import de.deliveryroutenavigator.settings.NavigationAppSelection;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class NavigationUiController implements DefaultLifecycleObserver {

    // RouteSimulationProvider emits 1 point per second: 15 m/s corresponds to 54 km/h.
    private static final double SIMULATION_MAX_DIST_METERS = 15.0;
    // Only used before starting turn-by-turn routing when the driver is already standing at the stop.
    // Once navigating, arrival is detected exclusively by OrganicMaps SDK's Framework.nativeIsRouteFinished().
    private static final float IMMEDIATE_ARRIVAL_RADIUS_METERS = 15.0f;

    record TurnBannerText(@NonNull String primaryText, @NonNull String secondaryText) {
    }

    private final FragmentActivity activity;
    private final Context context;
    private final ActivityMainBinding binding;
    private final LocationHelper locationHelper;
    private final RoutingStateViewModel routingStateViewModel;
    private final Runnable onOverlayVisibilityChanged;
    private final Runnable onNavigationStateChanged;
    private final StopArrivalListener stopArrivalListener;
    private final IntConsumer onMyPositionModeChanged;
    private final IntConsumer onRequestOverlayPermissionForStop;
    private final VoiceGuidanceController voiceGuidanceController;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable navigationTickRunnable = this::handleNavigationTick;
    private boolean isNavigationVisible;
    private boolean keepVoiceOnNextCancel;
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
                    onNavigationStateChanged.run();
                    onOverlayVisibilityChanged.run();
                    binding.main.post(onOverlayVisibilityChanged);
                }

                @Override
                public void onBuiltRoute() {
                    maybeStartPendingSingleStopNavigation();
                }

                @Override
                public void onPlanningCancelled() {
                    final SingleStopNavigationSession session =
                            routingStateViewModel.getSingleStopNavigationSession();
                    if (session != null && session.isAwaitingBuild()) {
                        routingStateViewModel.clearSingleStopNavigation();
                    }
                    routingStateViewModel.clearNotifiedStops();
                    clearTemporarySdkRoutePoints();
                }

                @Override
                public void onNavigationStarted() {
                    keepScreen(WindowUtils.ScreenState.ON);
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
                    clearTemporarySdkRoutePoints();
                }

                @Override
                public void onResetToPlanningState() {
                    keepScreen(WindowUtils.ScreenState.OFF);
                }

                @Override
                public void onCommonBuildError(final int lastResultCode, @NonNull final String[] lastMissingMaps) {
                    final FragmentManager fragmentManager = activity.getSupportFragmentManager();
                    final boolean canShowDialog = !fragmentManager.isStateSaved()
                            && !fragmentManager.isDestroyed()
                            && fragmentManager.findFragmentByTag(MapDownloadPromptDialogFragment.TAG) == null
                            && fragmentManager.findFragmentByTag(MapDownloadProgressDialogFragment.TAG) == null;
                    final boolean willOfferDownloadAndRebuild = canShowDialog
                            && RoutingResultCodesHelper.isDownloadable(lastResultCode, lastMissingMaps.length)
                            && !RoutingResultCodesHelper.isMoreMapsNeeded(lastResultCode);
                    final SingleStopNavigationSession session =
                            routingStateViewModel.getSingleStopNavigationSession();
                    if (!willOfferDownloadAndRebuild
                            && session != null
                            && session.isAwaitingBuild()
                            && !RoutingController.get().isBuilt()) {
                        routingStateViewModel.clearSingleStopNavigation();
                        if (RoutingController.get().isPlanning()) {
                            RoutingController.get().cancel();
                        }
                        clearTemporarySdkRoutePoints();
                    }
                    if (!canShowDialog) {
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
                        clearTemporarySdkRoutePoints();
                    }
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
                                  final Runnable onNavigationStateChanged,
                                  final StopArrivalListener stopArrivalListener,
                                  final IntConsumer onMyPositionModeChanged,
                                  final IntConsumer onRequestOverlayPermissionForStop) {
        this.activity = activity;
        this.context = activity;
        this.binding = binding;
        this.locationHelper = locationHelper;
        this.routingStateViewModel = routingStateViewModel;
        this.onOverlayVisibilityChanged = onOverlayVisibilityChanged;
        this.onNavigationStateChanged = onNavigationStateChanged;
        this.stopArrivalListener = stopArrivalListener;
        this.onMyPositionModeChanged = onMyPositionModeChanged;
        this.onRequestOverlayPermissionForStop = onRequestOverlayPermissionForStop;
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
        final FragmentManager fragmentManager = activity.getSupportFragmentManager();
        final boolean hasActiveDownloadDialog =
                fragmentManager.findFragmentByTag(MapDownloadPromptDialogFragment.TAG) != null
                        || fragmentManager.findFragmentByTag(MapDownloadProgressDialogFragment.TAG) != null;
        if (session != null
                && session.isAwaitingBuild()
                && RoutingController.get().isErrorEncountered()
                && !hasActiveDownloadDialog) {
            routingStateViewModel.clearSingleStopNavigation();
            if (RoutingController.get().isPlanning()) {
                RoutingController.get().cancel();
            }
            clearTemporarySdkRoutePoints();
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
        stopSimulationIfRunning();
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
        if (currentRoute.isStartIndex(stopIndex) && targetStop.mapObject().isMyPosition()) {
            return;
        }
        routingStateViewModel.clearActiveArrivalConfirmation();
        cancelPendingStopNavigation();

        final SettingsPreferences preferences = SettingsPreferences.of(context);
        if (preferences.isExternalNavigationOverlayEnabled()) {
            if (NavigationOverlayPermissionHelper.canDrawOverlays(activity)) {
                launchExternalNavigation(currentRoute, stopIndex, targetStop, selection, true);
                return;
            }
            showOverlayPermissionDialog(currentRoute, stopIndex, targetStop, selection);
            return;
        }
        launchExternalNavigation(currentRoute, stopIndex, targetStop, selection, false);
    }

    private void showOverlayPermissionDialog(@NonNull final Route currentRoute,
                                             final int stopIndex,
                                             @NonNull final Stop targetStop,
                                             @NonNull final NavigationAppSelection selection) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.overlay_permission_dialog_title)
                .setMessage(R.string.overlay_permission_dialog_message)
                .setPositiveButton(
                        R.string.overlay_permission_dialog_allow,
                        (dialog, which) -> onRequestOverlayPermissionForStop.accept(stopIndex))
                .setNeutralButton(
                        R.string.overlay_permission_dialog_later,
                        (dialog, which) -> launchExternalNavigation(
                                currentRoute, stopIndex, targetStop, selection, false))
                .setNegativeButton(
                        R.string.overlay_permission_dialog_never,
                        (dialog, which) -> {
                            SettingsPreferences.of(context).setExternalNavigationOverlayEnabled(false);
                            launchExternalNavigation(
                                    currentRoute, stopIndex, targetStop, selection, false);
                        })
                .show();
    }

    private void launchExternalNavigation(@NonNull final Route currentRoute,
                                          final int stopIndex,
                                          @NonNull final Stop targetStop,
                                          @NonNull final NavigationAppSelection selection,
                                          final boolean showOverlay) {
        final boolean launched = ExternalNavigationLauncher.launch(activity, selection, targetStop.mapObject());
        if (!launched || !showOverlay || !NavigationOverlayPermissionHelper.canDrawOverlays(activity)) {
            return;
        }
        final String resolvedAddress = resolveOfflineAddress(targetStop.mapObject());
        final NavigationOverlayData overlayData =
                NavigationOverlayData.fromRoute(currentRoute, stopIndex, resolvedAddress);
        NavigationOverlayService.start(activity, overlayData);
    }

    @Nullable
    private static String resolveOfflineAddress(@NonNull final MapObject mapObject) {
        if (!Map.isEngineCreated()) {
            return null;
        }
        return Framework.nativeGetAddress(mapObject.getLat(), mapObject.getLon());
    }

    public void cancelPendingStopNavigation() {
        final SingleStopNavigationSession session = routingStateViewModel.getSingleStopNavigationSession();
        if (session == null || !session.isPreparing()) {
            return;
        }
        ++singleStopRequestGeneration;
        final boolean wasAwaitingBuild = session.isAwaitingBuild();
        routingStateViewModel.clearSingleStopNavigation();
        if (wasAwaitingBuild && Map.isEngineCreated()) {
            final RoutingController routingController = RoutingController.get();
            if (routingController.isPlanning()) {
                routingController.cancel();
            }
            clearTemporarySdkRoutePoints();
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
        if (currentRoute.isStartIndex(stopIndex) && targetStop.mapObject().isMyPosition()) {
            return;
        }
        routingStateViewModel.clearActiveArrivalConfirmation();

        final int generation = ++singleStopRequestGeneration;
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
            stopNavigation(true);
        }

        final float[] distanceToTarget = new float[1];
        Location.distanceBetween(
                start.getLat(),
                start.getLon(),
                targetStop.mapObject().getLat(),
                targetStop.mapObject().getLon(),
                distanceToTarget);
        if (distanceToTarget[0] <= IMMEDIATE_ARRIVAL_RADIUS_METERS) {
            final SingleStopNavigationSession immediateSession =
                    SingleStopNavigationSession.awaitingBuild(stopIndex, targetStop, simulated).asNavigating();
            routingStateViewModel.clearNotifiedStops();
            routingStateViewModel.clearSingleStopNavigation();
            collapseBottomSheet();
            notifySingleStopArrivalIfPending(immediateSession, routingStateViewModel.getCurrentRoute());
            return;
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
        routingStateViewModel.clearActiveArrivalConfirmation();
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
        routingStateViewModel.clearActiveArrivalConfirmation();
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

    private static void clearTemporarySdkRoutePoints() {
        if (!Map.isEngineCreated()) {
            return;
        }
        final RoutingController routingController = RoutingController.get();
        if (!routingController.isPlanning() && !routingController.isNavigating()) {
            Framework.nativeRemoveRoutePoints();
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
        final boolean routeFinished = Framework.nativeIsRouteFinished();
        final RoutingInfo info = Framework.nativeGetRouteFollowingInfo();
        updateNavigationInfo(Optional.ofNullable(info), routeFinished);

        final Route route = routingStateViewModel.getCurrentRoute();
        final SingleStopNavigationSession singleStopSession =
                routingStateViewModel.getSingleStopNavigationSession();
        if (singleStopSession != null && singleStopSession.isNavigating()) {
            if (shouldFinishNavigation(routeFinished)) {
                notifySingleStopArrivalIfPending(singleStopSession, route);
                stopNavigation(false);
            }
            return;
        }

        if (shouldFinishNavigation(routeFinished)) {
            stopNavigation(false);
        }
    }

    static boolean shouldFinishNavigation(final boolean isRouteFinished) {
        return isRouteFinished;
    }

    private void notifySingleStopArrivalIfPending(
            @NonNull final SingleStopNavigationSession singleStopSession,
            @Nullable final Route fullRoute) {
        final int resolvedStopIndex = singleStopSession.resolveStopIndex(fullRoute);
        if (!routingStateViewModel.markStopNotified(resolvedStopIndex)) {
            return;
        }
        final Stop stop = singleStopSession.stop();
        final boolean isDestination = singleStopSession.isConsideredDestination(resolvedStopIndex, fullRoute);
        final String resolvedAddress = resolveOfflineAddress(stop.mapObject());
        stopArrivalListener.onStopArrived(
                StopArrivalEvent.fromStop(
                        resolvedStopIndex,
                        stop,
                        fullRoute,
                        resolvedAddress,
                        isDestination));
    }

    public boolean isNavigatingOrPlanning() {
        final RoutingController routingController = RoutingController.get();
        return routingController.isNavigating()
                || routingController.isPlanning()
                || routingStateViewModel.getSingleStopNavigationSession() != null;
    }

    public void stopNavigation() {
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

    private void updateNavigationInfo() {
        updateNavigationInfo(
                Optional.ofNullable(Framework.nativeGetRouteFollowingInfo()),
                Framework.nativeIsRouteFinished());
    }

    private void updateNavigationInfo(final Optional<RoutingInfo> info, final boolean routeFinished) {
        if (info.isEmpty()) {
            return;
        }
        updateNavigationInfo(info.orElseThrow(), routeFinished);
    }

    private void updateNavigationInfo(final RoutingInfo info, final boolean routeFinished) {
        final boolean isPedestrian = Router.getRender() == Router.Pedestrian;
        final int turnRes =
                isPedestrian ?
                        info.pedestrianDirection.getTurnRes() :
                        info.carDirection.getTurnRes(info.exitNum);
        binding.ivTurnDirection.setImageResource(turnRes);

        final boolean approachingDestination =
                isPedestrian ?
                        info.pedestrianDirection == PedestrianDirection.ReachedYourDestination :
                        info.carDirection == CarDirection.ReachedYourDestination;
        final String formattedDistanceToTurn =
                info.distToTurn != null && info.distToTurn.isValid() ?
                        info.distToTurn.toString(context) :
                        "";
        final SingleStopNavigationSession session = routingStateViewModel.getSingleStopNavigationSession();
        final String targetStopTitle = session != null ? session.stop().mapObject().getTitle() : null;
        final TurnBannerText bannerText =
                resolveTurnBannerText(
                        routeFinished,
                        approachingDestination,
                        formattedDistanceToTurn,
                        info.nextStreet,
                        info.currentStreet,
                        targetStopTitle,
                        context.getString(R.string.navigation_arrived));
        binding.tvDistToTurn.setText(bannerText.primaryText());
        binding.tvNextStreet.setText(bannerText.secondaryText());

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
    }

    @NonNull
    static TurnBannerText resolveTurnBannerText(
            final boolean routeFinished,
            final boolean approachingDestination,
            @Nullable final String formattedDistanceToTurn,
            @Nullable final String nextStreet,
            @Nullable final String currentStreet,
            @Nullable final String targetStopTitle,
            @NonNull final String arrivedLabel) {
        if (routeFinished) {
            return new TurnBannerText(arrivedLabel, "");
        }
        final String primary = formattedDistanceToTurn != null ? formattedDistanceToTurn : "";
        final String secondary;
        if (hasText(nextStreet)) {
            secondary = nextStreet;
        } else if (hasText(currentStreet)) {
            secondary = currentStreet;
        } else if (approachingDestination && hasText(targetStopTitle)) {
            secondary = targetStopTitle;
        } else {
            secondary = "";
        }
        return new TurnBannerText(primary, secondary);
    }

    private static boolean hasText(@Nullable final String value) {
        return value != null && !value.trim().isEmpty();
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
