package de.deliveryroutenavigator;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Intent;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import app.organicmaps.sdk.CustomPinClickListener;
import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.downloader.UpdateInfo;
import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationListener;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.routing.RoutingController;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.BottomSheetHost;
import de.deliveryroutenavigator.common.ui.BottomSheetScrollable;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.legal.LegalActivity;
import de.deliveryroutenavigator.legal.LegalLinks;
import de.deliveryroutenavigator.organicmaps.LocationAndCompassTracker;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadProgressDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadPromptDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloaderActivity;
import de.deliveryroutenavigator.organicmaps.downloader.ServerMapCatalogLoader;
import de.deliveryroutenavigator.organicmaps.places.SearchResultViewModel;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesFragment;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.MapZoomHost;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.NavigationUiController;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteMapDownloadHost;
import de.deliveryroutenavigator.organicmaps.routing.RouteMissingMapsResolver;
import de.deliveryroutenavigator.organicmaps.routing.Routes;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopArrivalEvent;
import de.deliveryroutenavigator.organicmaps.routing.StopArrivalListener;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;
import de.deliveryroutenavigator.organicmaps.routing.management.RouteManagementFragment;
import de.deliveryroutenavigator.organicmaps.routing.management.RouteManagementHost;
import de.deliveryroutenavigator.overlay.NavigationOverlayPermissionHelper;
import de.deliveryroutenavigator.overlay.NavigationOverlayService;
import de.deliveryroutenavigator.settings.SettingsActivity;
import de.deliveryroutenavigator.update.AppUpdateController;

public class MainActivity extends AppCompatActivity
        implements NavigationHost, BottomSheetHost, MapZoomHost, RouteMapDownloadHost, RouteManagementHost {

    private static final String TAG = MainActivity.class.getSimpleName();
    private static final String STATE_INITIAL_MAP_DOWNLOAD_PROMPT_PENDING =
            "state_initial_map_download_prompt_pending";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final CustomPinClickListener customPinClickListener = this::onCustomPinClicked;
    private final ServerMapCatalogLoader serverCatalogLoader = new ServerMapCatalogLoader();
    private final LocationListener initialMapLocationListener = this::handleInitialMapPromptLocation;
    private ActivityMainBinding binding;
    private UiHelper uiHelper;
    private NavigationUiController navigationUiController;
    private boolean organicMapsInitialized;
    private boolean initialRouteMapSyncDone;
    private boolean initialZoomToFitPending;
    private boolean renderingReady;
    private boolean clearPlacesBackStackOnManagementClose;
    private int lastHandledRoadPathFailureGeneration = -1;
    @Nullable
    private String lastCheckedDownloadServer;
    private boolean mapUpdateCheckInFlight;
    private boolean initialMapDownloadPromptPending;
    private boolean initialLocationLookupInFlight;
    @Nullable
    private Location pendingInitialMapPromptLocation;
    @Nullable
    private LocationHelper initialPromptLocationHelper;
    @Nullable
    private AppUpdateController appUpdateController;
    private int pendingOverlayPermissionStopIndex = -1;
    private boolean resumeShouldLaunchPendingExternalStop;
    private final ActivityResultLauncher<Intent> overlayPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    ignored -> {
                        if (pendingOverlayPermissionStopIndex >= 0
                                && NavigationOverlayPermissionHelper.canDrawOverlays(this)) {
                            resumeShouldLaunchPendingExternalStop = true;
                        } else {
                            pendingOverlayPermissionStopIndex = -1;
                            resumeShouldLaunchPendingExternalStop = false;
                        }
                    });

    @SuppressLint("MissingPermission")
    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        appUpdateController = new AppUpdateController(this);
        getSupportFragmentManager().addOnBackStackChangedListener(this::syncOverlayFragmentState);
        getSupportFragmentManager().registerFragmentLifecycleCallbacks(
                new FragmentManager.FragmentLifecycleCallbacks() {

                    @Override
                    public void onFragmentViewCreated(
                            @NonNull final FragmentManager fm,
                            @NonNull final Fragment f,
                            @NonNull final View v,
                            @Nullable final Bundle savedInstanceState) {
                        if (f.getId() == R.id.search_fragment_container
                                && f instanceof final BottomSheetScrollable scrollable
                                && uiHelper != null) {
                            scrollable.applyBottomSheetBottomInset(
                                    uiHelper.getBottomSheetContentBottomInsetPx());
                        }
                    }
                },
                false);
        registerMapDownloadResultListeners();
        final RoutingStateViewModel routingStateViewModel = RoutingStateViewModel.of(this);
        final boolean isFreshStart = savedInstanceState == null;
        initialMapDownloadPromptPending =
                savedInstanceState == null
                        || savedInstanceState.getBoolean(STATE_INITIAL_MAP_DOWNLOAD_PROMPT_PENDING, false);
        LocationPermissionRequester.requestLocationPermission(
                new LocationPermissionRequester.LocationPermissionCallback() {

                    @SuppressLint("MissingPermission")
                    @Override
                    public void onLocationPermissionGranted() {
                        OrganicMapsInitializer.initializeOrganicMapsAndThen(
                                MainActivity.this,
                                getOrganicMaps(),
                                organicMaps -> {
                                    if (isFinishing() || isDestroyed()) {
                                        return;
                                    }
                                    organicMapsInitialized = true;
                                    if (getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                                        Framework.setCustomPinClickListener(customPinClickListener);
                                    }
                                    final LocationHelper locationHelper = organicMaps.getLocationHelper();
                                    binding = ActivityMainBinding.inflate(getLayoutInflater());
                                    setContentView(binding.getRoot());
                                    final LocationAndCompassTracker locationAndCompassTracker =
                                            new LocationAndCompassTracker(
                                                    locationHelper,
                                                    organicMaps.getSensorHelper(),
                                                    getLifecycle(),
                                                    false);
                                    final MapRenderingListener mapRenderingListener =
                                            createMapRenderingListener(locationAndCompassTracker);
                                    final MapController mapController =
                                            new MapController(
                                                    binding.map,
                                                    locationHelper,
                                                    mapRenderingListener,
                                                    new Map.CallbackUnsupported() {

                                                        @Override
                                                        public void report() {
                                                        }
                                                    },
                                                    false);
                                    getLifecycle().addObserver(mapController);
                                    getLifecycle().addObserver(locationAndCompassTracker);
                                    configureUI(binding, mapController, organicMaps, locationAndCompassTracker);
                                    observeRouteMapSync(
                                            routingStateViewModel,
                                            locationAndCompassTracker,
                                            isFreshStart);
                                });
                    }

                    @Override
                    public void onLocationPermissionDenied() {
                        Log.w(TAG, "Location permission denied");
                    }
                },
                this);
    }

    private void observeRouteMapSync(
            @NonNull final RoutingStateViewModel routingStateViewModel,
            @NonNull final LocationAndCompassTracker locationAndCompassTracker,
            final boolean shouldZoomToCurrentLocationIfEmpty) {
        routingStateViewModel
                .getCurrentRouteLiveData()
                .observe(
                        this,
                        route -> {
                            if (route == null) {
                                return;
                            }
                            if (uiHelper != null) {
                                uiHelper.setRouteHasStops(!route.isEmpty());
                            }
                            if (!initialRouteMapSyncDone) {
                                initialRouteMapSyncDone = true;
                                if (!route.isEmpty()) {
                                    initialZoomToFitPending = true;
                                } else if (shouldZoomToCurrentLocationIfEmpty) {
                                    locationAndCompassTracker.enableInitialZoomToCurrentLocation();
                                }
                            }
                            syncRouteStopsOnMapIfReady();
                        });
        routingStateViewModel
                .getRouteLegPolylines()
                .observe(this, _legPolylines -> syncRoutePathOnMapIfReady());
        routingStateViewModel
                .getRoadPathFailure()
                .observe(
                        this,
                        failure -> {
                            if (failure == null
                                    || failure.generation() == lastHandledRoadPathFailureGeneration) {
                                return;
                            }
                            lastHandledRoadPathFailureGeneration = failure.generation();
                            if (!Map.isEngineCreated()) {
                                return;
                            }
                            final RoutingController routingController = RoutingController.get();
                            if (routingController.isNavigating() || routingController.isPlanning()) {
                                return;
                            }
                            promptMissingMapsIfNeeded(
                                    failure.route(),
                                    failure.legPolylines(),
                                    true,
                                    false,
                                    false);
                        });
        routingStateViewModel
                .getActiveArrivalConfirmationLiveData()
                .observe(this, this::renderArrivalPanel);
    }

    private MapRenderingListener createMapRenderingListener(
            @NonNull final LocationAndCompassTracker locationAndCompassTracker) {
        return new MapRenderingListener() {

            @Override
            public void onRenderingCreated() {
                locationAndCompassTracker.onRenderingCreated();
            }

            @Override
            public void onRenderingRestored() {
                renderingReady = true;
                locationAndCompassTracker.onRenderingRestored();
                syncRouteStopsOnMapIfReady();
                syncRoutePathOnMapIfReady();
            }

            @Override
            public void onRenderingInitializationFinished() {
                renderingReady = true;
                locationAndCompassTracker.onRenderingInitializationFinished();
                syncRouteStopsOnMapIfReady();
                syncRoutePathOnMapIfReady();
            }
        };
    }

    private void syncRouteStopsOnMapIfReady() {
        if (!Map.isEngineCreated()) {
            return;
        }
        final RoutingStateViewModel routingStateViewModel = RoutingStateViewModel.of(this);
        final Route activeRoute = routingStateViewModel.getCurrentRoute();
        Routes.showRouteStopsOnMap(this, activeRoute);
        routingStateViewModel.recalculateRouteDistanceIfNeeded();
        if (activeRoute != null && !activeRoute.isEmpty()) {
            final RoutingController routingController = RoutingController.get();
            if (!routingController.isNavigating() && !routingController.isPlanning()) {
                if (renderingReady && initialZoomToFitPending) {
                    initialZoomToFitPending = false;
                    zoomToFitRoute(activeRoute);
                }
                promptMissingMapsIfNeeded(activeRoute, List.of(), false, false, false);
            } else if (renderingReady && initialZoomToFitPending) {
                initialZoomToFitPending = false;
            }
        }
    }

    private void syncRoutePathOnMapIfReady() {
        if (!Map.isEngineCreated()) {
            return;
        }
        final List<List<LatLon>> legPolylines =
                RoutingStateViewModel.of(this).getRouteLegPolylines().getValue();
        final boolean dimmed = RoutingController.get().isNavigating();
        Routes.showRoutePathOnMap(this, legPolylines, dimmed);
    }

    private void zoomToEntireRoute() {
        if (!Map.isEngineCreated()) {
            return;
        }
        final Route activeRoute = RoutingStateViewModel.of(this).getCurrentRoute();
        if (activeRoute == null || activeRoute.isEmpty()) {
            return;
        }
        zoomToFitRoute(activeRoute);
    }

    private void zoomToFitRoute(@NonNull final Route route) {
        final RoutingStateViewModel routingStateViewModel = RoutingStateViewModel.of(this);
        final List<List<LatLon>> legPolylines =
                route.equals(routingStateViewModel.getCurrentRoute())
                        ? routingStateViewModel.getRouteLegPolylines().getValue()
                        : null;
        if (uiHelper != null) {
            uiHelper
                    .getVisibleMapViewport()
                    .ifPresentOrElse(
                            viewport -> ZoomHelper.zoomToFitRoute(route, legPolylines, viewport),
                            () -> ZoomHelper.zoomToFitRoute(route, legPolylines, null));
        } else {
            ZoomHelper.zoomToFitRoute(route, legPolylines, null);
        }
    }

    @Override
    public void zoomToRoute(@NonNull final Route route) {
        if (!Map.isEngineCreated() || route.isEmpty()) {
            return;
        }
        zoomToFitRoute(route);
    }

    @Override
    public void zoomToStop(@NonNull final Stop stop) {
        if (!Map.isEngineCreated()) {
            return;
        }
        if (uiHelper != null) {
            uiHelper
                    .getVisibleMapViewport()
                    .ifPresentOrElse(
                            viewport -> ZoomHelper.zoomToFitStop(stop, viewport),
                            () -> ZoomHelper.zoomToFitStop(stop));
        } else {
            ZoomHelper.zoomToFitStop(stop);
        }
    }

    private void zoomToStopAboveHalfExpandedBottomSheet(@NonNull final Stop stop) {
        if (!Map.isEngineCreated()) {
            return;
        }
        if (uiHelper != null) {
            uiHelper
                    .getVisibleMapViewportAboveHalfExpandedBottomSheet()
                    .ifPresentOrElse(
                            viewport -> ZoomHelper.zoomToFitStop(stop, viewport),
                            () -> ZoomHelper.zoomToFitStop(stop));
        } else {
            ZoomHelper.zoomToFitStop(stop);
        }
    }

    private void onCustomPinClicked(final int pinIndex) {
        if (isFinishing() || isDestroyed() || binding == null) {
            return;
        }
        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed()) {
            return;
        }
        if (isRouteManagementVisible()
                || fragmentManager.findFragmentById(R.id.search_fragment_container) instanceof SearchPlacesFragment) {
            return;
        }
        final Route activeRoute = RoutingStateViewModel.of(this).getCurrentRoute();
        if (activeRoute == null) {
            return;
        }
        final List<Stop> stops = activeRoute.stops();
        if (pinIndex < 0 || pinIndex >= stops.size()) {
            return;
        }
        showBottomSheetForStopDetail();
        if (!RoutingController.get().isNavigating()) {
            zoomToStopAboveHalfExpandedBottomSheet(stops.get(pinIndex));
        }
        PlacesNavigatorProvider
                .getPlacesNavigator(this)
                .openStopDetail(pinIndex);
    }

    private void showBottomSheetForStopDetail() {
        if (binding == null) {
            return;
        }
        scrollCurrentBottomSheetFragmentToTop();
        final BottomSheetBehavior<?> bottomSheetBehavior = BottomSheetBehavior.from(binding.bottomSheet);
        final int state = bottomSheetBehavior.getState();
        if (state == BottomSheetBehavior.STATE_COLLAPSED || state == BottomSheetBehavior.STATE_HIDDEN) {
            bottomSheetBehavior.setState(BottomSheetBehavior.STATE_HALF_EXPANDED);
        }
    }

    private OrganicMaps getOrganicMaps() {
        return DeliveryRouteNavigatorApplication
                .getInstance(this)
                .getOrganicMaps();
    }

    @RequiresPermission(allOf = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION})
    private void promptInitialMapDownloadIfNeeded() {
        if (!initialMapDownloadPromptPending || !organicMapsInitialized || isFinishing() || isDestroyed()) {
            return;
        }
        if (pendingInitialMapPromptLocation != null) {
            handleInitialMapPromptLocation(pendingInitialMapPromptLocation);
            return;
        }
        final LocationHelper locationHelper = getOrganicMaps().getLocationHelper();
        final Location savedLocation = locationHelper.getSavedLocation();
        if (savedLocation != null) {
            handleInitialMapPromptLocation(savedLocation);
            return;
        }
        if (initialLocationLookupInFlight) {
            return;
        }
        initialLocationLookupInFlight = true;
        initialPromptLocationHelper = locationHelper;
        locationHelper.addListener(initialMapLocationListener);
        LocationProvider
                .of(getApplicationContext())
                .fetchCurrentLocation(locationOptional -> {
                    if (!initialMapDownloadPromptPending || isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (locationOptional.isEmpty()) {
                        Log.i(TAG, "Current location not immediately available; waiting for GPS fix for initial map download prompt");
                        return;
                    }
                    handleInitialMapPromptLocation(locationOptional.orElseThrow());
                });
    }

    private void handleInitialMapPromptLocation(@NonNull final Location location) {
        if (!initialMapDownloadPromptPending || !organicMapsInitialized || isFinishing() || isDestroyed()) {
            clearInitialMapLocationListener();
            return;
        }
        clearInitialMapLocationListener();
        initialLocationLookupInFlight = false;
        pendingInitialMapPromptLocation = location;

        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isDestroyed()) {
            initialMapDownloadPromptPending = false;
            pendingInitialMapPromptLocation = null;
            return;
        }
        if (fragmentManager.isStateSaved()) {
            return;
        }
        initialMapDownloadPromptPending = false;
        pendingInitialMapPromptLocation = null;

        final String rawCountryId = MapManager.nativeFindCountry(
                location.getLatitude(), location.getLongitude());
        final String countryId = rawCountryId != null ? rawCountryId.trim() : null;
        if (countryId == null || countryId.isEmpty()) {
            Log.w(TAG, "Could not resolve country ID for current location");
            return;
        }
        if (MapManager.nativeHasLatestVersion(countryId)) {
            return;
        }
        if (isMapDownloadDialogVisible(fragmentManager)) {
            return;
        }
        final CountryItem countryItem = CountryItem.fill(countryId);
        final boolean alreadyDownloading = countryItem.status == CountryItem.STATUS_ENQUEUED
                || countryItem.status == CountryItem.STATUS_PROGRESS
                || countryItem.status == CountryItem.STATUS_APPLYING;
        if (alreadyDownloading) {
            final MapDownloadProgressDialogFragment progressDialog =
                    MapDownloadProgressDialogFragment.create(
                            fragmentManager.getFragmentFactory(),
                            getApplicationContext(),
                            new String[]{countryId},
                            true,
                            false);
            progressDialog.show(fragmentManager, MapDownloadProgressDialogFragment.TAG);
        } else if (!countryItem.present) {
            final MapDownloadPromptDialogFragment promptDialog =
                    MapDownloadPromptDialogFragment.forInitialMap(
                            fragmentManager.getFragmentFactory(),
                            getApplicationContext(),
                            countryId);
            promptDialog.show(fragmentManager, MapDownloadPromptDialogFragment.TAG);
        }
    }

    private void clearInitialMapLocationListener() {
        if (initialPromptLocationHelper != null) {
            initialPromptLocationHelper.removeListener(initialMapLocationListener);
            initialPromptLocationHelper = null;
        }
    }

    private void configureUI(final ActivityMainBinding binding,
                             final MapController mapController,
                             final OrganicMaps organicMaps,
                             final LocationAndCompassTracker locationAndCompassTracker) {
        uiHelper =
                new UiHelper(
                        binding,
                        mapController,
                        PixelConverter.of(getResources().getDisplayMetrics()),
                        this::dispatchBottomSheetBottomInset);
        // FK-TODO: inline BottomSheetBehavior.from(binding.bottomSheet) and compute via UiHelper.binding
        uiHelper.keepMapVisibleAboveBottomSheet(BottomSheetBehavior.from(binding.bottomSheet));
        navigationUiController =
                new NavigationUiController(
                        this,
                        binding,
                        organicMaps.getLocationHelper(),
                        RoutingStateViewModel.of(this),
                        uiHelper::makeMapVisibleAboveBottomSheet,
                        this::syncRoutePathOnMapIfReady,
                        new StopArrivalListener() {

                            @Override
                            public void onStopArrived(final StopArrivalEvent stopArrivalEvent) {
                                final String message =
                                        stopArrivalEvent.stopRole() == StopRole.STOP
                                                && !stopArrivalEvent.stopBadge().isEmpty() ?
                                                getString(
                                                        R.string.arrival_at_stop,
                                                        stopArrivalEvent.stopBadge(),
                                                        stopArrivalEvent.title()) :
                                                getString(R.string.arrival_at_destination, stopArrivalEvent.title());
                                Log.i(TAG, message);
                                BottomSheetBehavior
                                        .from(binding.bottomSheet)
                                        .setState(BottomSheetBehavior.STATE_COLLAPSED);
                                RoutingStateViewModel
                                        .of(MainActivity.this)
                                        .setActiveArrivalConfirmation(stopArrivalEvent);
                            }
                        },
                        locationAndCompassTracker::onMyPositionModeChanged,
                        this::requestOverlayPermissionForStop);
        getLifecycle().addObserver(navigationUiController);
        binding.myPosition.setOnClickListener(view -> {
            ZoomHelper.cancelPendingZoom();
            LocationState.nativeSwitchToNextMode();
        });
        binding.btnEntireRoute.setOnClickListener(
                view -> zoomToEntireRoute());
        binding.tvMapAttribution.setOnClickListener(
                view -> showMapAttributionDialog());
        binding.btnBurgerMenu.setOnClickListener(
                view -> binding.drawerLayout.open());
        binding.drawerContent.drawerItemRoutes.setOnClickListener(view -> {
            binding.drawerLayout.close();
            openRouteManagement();
        });
        binding.drawerContent.drawerItemDownloadMaps.setOnClickListener(view -> {
            binding.drawerLayout.close();
            MapDownloaderActivity.start(this);
        });
        binding.drawerContent.drawerItemSettings.setOnClickListener(view -> {
            binding.drawerLayout.close();
            SettingsActivity.start(this);
        });
        binding.drawerContent.btnCoffee.setOnClickListener(view -> {
            binding.drawerLayout.close();
            LegalLinks.openUrl(this, LegalLinks.PAYPAL_COFFEE_URL);
        });
        binding.drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(@NonNull final View drawerView) {
                updateDownloadMapsBadge();
                checkForMapUpdatesOnServerIfNeeded();
            }
        });
        syncOverlayFragmentState();
        updateDownloadMapsBadge();
        checkForMapUpdatesOnServerIfNeeded();
        SearchResultViewModel
                .of(this)
                .getSelectedSearchResult()
                .observe(
                        this,
                        searchResult -> Log.i(TAG, searchResult.getTitle(this) + " selected"));
    }

    private void showMapAttributionDialog() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.map_attribution_dialog_title)
                .setMessage(R.string.map_attribution_dialog_message)
                .setPositiveButton(
                        R.string.legal_action_osm_copyright,
                        (dialog, which) -> LegalLinks.openUrl(this, LegalLinks.OSM_COPYRIGHT_URL))
                .setNeutralButton(
                        R.string.legal_title,
                        (dialog, which) -> LegalActivity.start(this))
                .setNegativeButton(R.string.ok, null)
                .show();
    }

    private void registerMapDownloadResultListeners() {
        final FragmentManager fragmentManager = getSupportFragmentManager();
        fragmentManager.setFragmentResultListener(
                MapDownloadPromptDialogFragment.REQUEST_KEY_DOWNLOAD_DISMISSED,
                this,
                (requestKey, result) -> {
                    fragmentManager.clearFragmentResult(requestKey);
                    RoutingStateViewModel
                            .of(this)
                            .markMissingMapsDismissed(
                                    MapDownloadPromptDialogFragment.extractMissingMaps(result));
                });
        fragmentManager.setFragmentResultListener(
                MapDownloadProgressDialogFragment.REQUEST_KEY_DOWNLOAD_CANCELLED,
                this,
                (requestKey, result) -> {
                    fragmentManager.clearFragmentResult(requestKey);
                    RoutingStateViewModel
                            .of(this)
                            .markMissingMapsDismissed(
                                    MapDownloadProgressDialogFragment.extractMissingMaps(result));
                });
        fragmentManager.setFragmentResultListener(
                MapDownloadProgressDialogFragment.REQUEST_KEY_DOWNLOAD_COMPLETED,
                this,
                (requestKey, result) -> {
                    fragmentManager.clearFragmentResult(requestKey);
                    updateDownloadMapsBadge();
                    final RoutingStateViewModel routingStateViewModel = RoutingStateViewModel.of(this);
                    routingStateViewModel.recalculateRouteDistanceIfNeeded();
                    mainHandler.post(() -> {
                        final Route activeRoute = routingStateViewModel.getCurrentRoute();
                        if (activeRoute != null && !activeRoute.isEmpty() && Map.isEngineCreated()) {
                            final RoutingController routingController = RoutingController.get();
                            if (!routingController.isNavigating() && !routingController.isPlanning()) {
                                promptMissingMapsIfNeeded(activeRoute, List.of(), false, false, false);
                            }
                        }
                    });
                });
    }

    private static boolean isMapDownloadDialogVisible(@NonNull final FragmentManager fragmentManager) {
        return fragmentManager.findFragmentByTag(MapDownloadPromptDialogFragment.TAG) != null
                || fragmentManager.findFragmentByTag(MapDownloadProgressDialogFragment.TAG) != null;
    }

    @Override
    public void onStopAddedToRoute(@NonNull final Route route, @NonNull final MapObject addedStop) {
        if (!Map.isEngineCreated()) {
            return;
        }
        final String addedStopCountryId = RouteMissingMapsResolver.findCountryIdForMapObject(addedStop);
        if (addedStopCountryId == null) {
            return;
        }
        final RouteMissingMapsResolver.MapAvailability availability =
                RouteMissingMapsResolver.getMapAvailability(addedStopCountryId);
        if (availability == RouteMissingMapsResolver.MapAvailability.AVAILABLE) {
            return;
        }
        RoutingStateViewModel.of(this).clearDismissedMissingMap(addedStopCountryId);
        promptMissingMapsIfNeeded(route, List.of(), false, false, true);
    }

    @Override
    public boolean promptMissingMapsForRouteIfNeeded(@NonNull final Route route,
                                                     final boolean includeCorridor) {
        return promptMissingMapsIfNeeded(route, List.of(), includeCorridor, true, true);
    }

    private boolean promptMissingMapsIfNeeded(@NonNull final Route route,
                                              @NonNull final List<List<LatLon>> legPolylines,
                                              final boolean includeCorridor,
                                              final boolean ignoreDismissed,
                                              final boolean showProgressIfDownloading) {
        if (isFinishing() || isDestroyed() || !Map.isEngineCreated() || route.isEmpty()) {
            return false;
        }
        final RouteMissingMapsResolver.MissingMapsResult missingMaps =
                RouteMissingMapsResolver.findMissingMaps(route, legPolylines, includeCorridor);
        if (missingMaps.isEmpty()) {
            return false;
        }
        final RoutingStateViewModel routingStateViewModel = RoutingStateViewModel.of(this);
        if (missingMaps.hasDownloadableMaps()) {
            if (!ignoreDismissed
                    && !routingStateViewModel.hasUndismissedMissingMap(missingMaps.downloadableCountryIds())) {
                return false;
            }
            showRouteMissingMapsPromptDialog(missingMaps.allMissingCountryIds());
            return true;
        }
        if (showProgressIfDownloading && missingMaps.hasDownloadingMaps()) {
            showMapDownloadProgressDialog(missingMaps.downloadingCountryIds());
            return true;
        }
        return false;
    }

    private void showRouteMissingMapsPromptDialog(@NonNull final List<String> missingMapIds) {
        if (missingMapIds.isEmpty()) {
            return;
        }
        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()
                || fragmentManager.isDestroyed()
                || isMapDownloadDialogVisible(fragmentManager)) {
            return;
        }
        final MapDownloadPromptDialogFragment promptDialog =
                MapDownloadPromptDialogFragment.forRouteMissingMaps(
                        fragmentManager.getFragmentFactory(),
                        getApplicationContext(),
                        missingMapIds.toArray(new String[0]));
        promptDialog.show(fragmentManager, MapDownloadPromptDialogFragment.TAG);
    }

    private void showMapDownloadProgressDialog(@NonNull final List<String> downloadingMapIds) {
        if (downloadingMapIds.isEmpty()) {
            return;
        }
        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()
                || fragmentManager.isDestroyed()
                || isMapDownloadDialogVisible(fragmentManager)) {
            return;
        }
        final MapDownloadProgressDialogFragment progressDialog =
                MapDownloadProgressDialogFragment.create(
                        fragmentManager.getFragmentFactory(),
                        getApplicationContext(),
                        downloadingMapIds.toArray(new String[0]),
                        false,
                        false);
        progressDialog.show(fragmentManager, MapDownloadProgressDialogFragment.TAG);
    }

    private void renderArrivalPanel(@Nullable final StopArrivalEvent event) {
        if (binding == null) {
            return;
        }
        if (event == null) {
            binding.arrivalPanel.setVisibility(View.GONE);
            binding.btnArrivalDelivered.setOnClickListener(null);
            binding.btnArrivalNotDelivered.setOnClickListener(null);
            binding.btnArrivalDismiss.setOnClickListener(null);
            refreshMapOverlayOffsets();
            return;
        }

        if (event.stopRole() == StopRole.START) {
            binding.tvArrivalStopBadge.setVisibility(View.GONE);
            binding.ivArrivalStopBadgeIcon.setImageResource(R.drawable.ic_home);
            binding.ivArrivalStopBadgeIcon.setVisibility(View.VISIBLE);
            binding.tvArrivalHeader.setText(R.string.arrival_card_header_start);
        } else if (event.stopRole() == StopRole.END || event.stopBadge().isEmpty()) {
            binding.tvArrivalStopBadge.setVisibility(View.GONE);
            binding.ivArrivalStopBadgeIcon.setImageResource(R.drawable.ic_flag);
            binding.ivArrivalStopBadgeIcon.setVisibility(View.VISIBLE);
            binding.tvArrivalHeader.setText(R.string.arrival_card_header_destination);
        } else {
            binding.ivArrivalStopBadgeIcon.setVisibility(View.GONE);
            binding.tvArrivalStopBadge.setText(event.stopBadge());
            binding.tvArrivalStopBadge.setVisibility(View.VISIBLE);
            binding.tvArrivalHeader.setText(
                    getString(R.string.arrival_card_header_stop, event.stopBadge()));
        }

        binding.tvArrivalStopTitle.setText(event.title());
        if (event.subtitle().isEmpty()) {
            binding.tvArrivalStopSubtitle.setVisibility(View.GONE);
        } else {
            binding.tvArrivalStopSubtitle.setText(event.subtitle());
            binding.tvArrivalStopSubtitle.setVisibility(View.VISIBLE);
        }

        final int stopIndex = event.stopIndex();
        binding.btnArrivalDelivered.setOnClickListener(view ->
                RoutingStateViewModel
                        .of(this)
                        .updateStopDeliveryStatus(stopIndex, DeliveryStatus.DELIVERED));
        binding.btnArrivalNotDelivered.setOnClickListener(view ->
                RoutingStateViewModel
                        .of(this)
                        .updateStopDeliveryStatus(stopIndex, DeliveryStatus.NOT_DELIVERED));
        binding.btnArrivalDismiss.setOnClickListener(view ->
                RoutingStateViewModel
                        .of(this)
                        .clearActiveArrivalConfirmation());

        binding.arrivalPanel.setVisibility(View.VISIBLE);
        refreshMapOverlayOffsets();
    }

    private void refreshMapOverlayOffsets() {
        if (uiHelper == null || binding == null) {
            return;
        }
        uiHelper.makeMapVisibleAboveBottomSheet();
        binding.main.post(uiHelper::makeMapVisibleAboveBottomSheet);
    }

    private void updateDownloadMapsBadge() {
        if (binding == null || !organicMapsInitialized) {
            return;
        }
        final UpdateInfo info = MapManager.nativeGetUpdateInfo(null);
        final int count = info != null ? info.filesCount : 0;
        if (count > 0) {
            binding.drawerContent.tvDownloadMapsBadge.setText(String.valueOf(count));
            binding.drawerContent.tvDownloadMapsBadge.setVisibility(View.VISIBLE);
        } else {
            binding.drawerContent.tvDownloadMapsBadge.setVisibility(View.GONE);
        }
    }

    @SuppressLint("MissingPermission")
    private void consumeInitialMapDownloadPromptIfPending() {
        if (!initialMapDownloadPromptPending) {
            return;
        }
        promptInitialMapDownloadIfNeeded();
    }

    private void checkForMapUpdatesOnServerIfNeeded() {
        if (!organicMapsInitialized || isFinishing() || isDestroyed()) {
            return;
        }
        final String downloadServer = MapManager.getDownloadServer();
        if (downloadServer == null) {
            lastCheckedDownloadServer = null;
            consumeInitialMapDownloadPromptIfPending();
            return;
        }
        if (downloadServer.equals(lastCheckedDownloadServer)) {
            if (!mapUpdateCheckInFlight) {
                consumeInitialMapDownloadPromptIfPending();
            }
            return;
        }
        lastCheckedDownloadServer = downloadServer;
        mapUpdateCheckInFlight = true;
        final long localDataVersion = ServerMapCatalogLoader.getLocalDataVersion();
        serverCatalogLoader.load(downloadServer, localDataVersion, result -> {
            mapUpdateCheckInFlight = false;
            if (isFinishing() || isDestroyed() || !organicMapsInitialized) {
                lastCheckedDownloadServer = null;
                return;
            }
            if (!result.isSuccess()) {
                lastCheckedDownloadServer = null;
                return;
            }
            if (result.hasUpdatedCountries()) {
                if (ServerMapCatalogLoader.applyUpdatedCountriesIfPossible(result)) {
                    updateDownloadMapsBadge();
                } else {
                    lastCheckedDownloadServer = null;
                    return;
                }
            }
            consumeInitialMapDownloadPromptIfPending();
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_INITIAL_MAP_DOWNLOAD_PROMPT_PENDING, initialMapDownloadPromptPending);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (organicMapsInitialized) {
            Framework.setCustomPinClickListener(customPinClickListener);
        }
    }

    @Override
    protected void onStop() {
        ZoomHelper.cancelPendingZoom();
        if (mapUpdateCheckInFlight) {
            serverCatalogLoader.cancel();
            mapUpdateCheckInFlight = false;
            lastCheckedDownloadServer = null;
        }
        if (organicMapsInitialized) {
            Framework.setCustomPinClickListener(null);
        }
        super.onStop();
    }

    private void requestOverlayPermissionForStop(final int stopIndex) {
        pendingOverlayPermissionStopIndex = stopIndex;
        resumeShouldLaunchPendingExternalStop = false;
        overlayPermissionLauncher.launch(
                NavigationOverlayPermissionHelper.createOverlayPermissionSettingsIntent(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        NavigationOverlayService.stop(this);
        updateDownloadMapsBadge();
        checkForMapUpdatesOnServerIfNeeded();
        if (appUpdateController != null && !isNavigationActive()) {
            appUpdateController.checkAutomaticallyIfDue();
        }
        RoutingStateViewModel.of(this).recalculateRouteDistanceIfNeeded();
        if (resumeShouldLaunchPendingExternalStop) {
            resumeShouldLaunchPendingExternalStop = false;
            final int stopIndex = pendingOverlayPermissionStopIndex;
            pendingOverlayPermissionStopIndex = -1;
            if (stopIndex >= 0
                    && navigationUiController != null
                    && NavigationOverlayPermissionHelper.canDrawOverlays(this)) {
                navigationUiController.startNavigationToStop(stopIndex);
            }
        }
    }

    @Override
    public void startNavigationToStop(final int stopIndex) {
        if (navigationUiController != null) {
            navigationUiController.startNavigationToStop(stopIndex);
        }
    }

    @Override
    public void startSimulatedNavigationToStop(final int stopIndex) {
        if (navigationUiController != null) {
            navigationUiController.startSimulatedNavigationToStop(stopIndex);
        }
    }

    @Override
    public void cancelPendingStopNavigation() {
        if (navigationUiController != null) {
            navigationUiController.cancelPendingStopNavigation();
        }
    }

    @Override
    public void expandBottomSheet() {
        if (binding == null) {
            return;
        }
        scrollCurrentBottomSheetFragmentToTop();
        BottomSheetBehavior.from(binding.bottomSheet).setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void dispatchBottomSheetBottomInset(final int bottomInsetPx) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        final Fragment currentFragment =
                getSupportFragmentManager().findFragmentById(R.id.search_fragment_container);
        if (currentFragment instanceof final BottomSheetScrollable scrollable) {
            scrollable.applyBottomSheetBottomInset(bottomInsetPx);
        }
    }

    private void scrollCurrentBottomSheetFragmentToTop() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        final Fragment currentFragment =
                getSupportFragmentManager().findFragmentById(R.id.search_fragment_container);
        if (currentFragment instanceof final BottomSheetScrollable scrollable) {
            scrollable.scrollToTop();
        }
    }

    @Override
    public void setStopNavigationArrows(
            final boolean showPrevious,
            final boolean showNext,
            @NonNull final Runnable onPreviousClick,
            @NonNull final Runnable onNextClick) {
        if (binding == null) {
            return;
        }
        binding.btnBottomSheetPreviousStop.setVisibility(showPrevious ? View.VISIBLE : View.GONE);
        binding.btnBottomSheetPreviousStop.setOnClickListener(
                showPrevious ? _view -> onPreviousClick.run() : null);
        binding.btnBottomSheetNextStop.setVisibility(showNext ? View.VISIBLE : View.GONE);
        binding.btnBottomSheetNextStop.setOnClickListener(
                showNext ? _view -> onNextClick.run() : null);
        if (uiHelper != null) {
            uiHelper.updateStopNavigationArrowsPosition();
        }
    }

    @Override
    public void clearStopNavigationArrows() {
        if (binding == null) {
            return;
        }
        binding.btnBottomSheetPreviousStop.setVisibility(View.GONE);
        binding.btnBottomSheetPreviousStop.setOnClickListener(null);
        binding.btnBottomSheetNextStop.setVisibility(View.GONE);
        binding.btnBottomSheetNextStop.setOnClickListener(null);
    }

    @Override
    protected void onDestroy() {
        ZoomHelper.cancelPendingZoom();
        clearInitialMapLocationListener();
        serverCatalogLoader.shutdown();
        if (appUpdateController != null) {
            appUpdateController.destroy();
        }
        mainHandler.removeCallbacksAndMessages(null);
        if (organicMapsInitialized) {
            Framework.setCustomPinClickListener(null);
        }
        if (isFinishing() && navigationUiController != null) {
            navigationUiController.cleanupOnFinish();
        }
        super.onDestroy();
    }

    private boolean isRouteManagementVisible() {
        return getSupportFragmentManager().findFragmentById(R.id.overlay_fragment_container)
                instanceof RouteManagementFragment;
    }

    private void syncOverlayFragmentState() {
        if (binding == null) {
            return;
        }
        final boolean managementVisible = isRouteManagementVisible();
        binding.drawerLayout.setDrawerLockMode(
                managementVisible
                        ? DrawerLayout.LOCK_MODE_LOCKED_CLOSED
                        : DrawerLayout.LOCK_MODE_UNLOCKED);
        if (!managementVisible && clearPlacesBackStackOnManagementClose) {
            clearPlacesBackStackOnManagementClose = false;
            final FragmentManager fragmentManager = getSupportFragmentManager();
            if (!fragmentManager.isStateSaved() && fragmentManager.getBackStackEntryCount() > 0) {
                fragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE);
            }
        }
    }

    @Override
    public void openRouteManagement() {
        if (isFinishing() || isDestroyed() || binding == null) {
            return;
        }
        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed() || isRouteManagementVisible()) {
            return;
        }
        fragmentManager
                .beginTransaction()
                .replace(
                        R.id.overlay_fragment_container,
                        RouteManagementFragment.newInstance(),
                        RouteManagementFragment.TAG)
                .addToBackStack(RouteManagementFragment.TAG)
                .commit();
    }

    @Override
    public boolean isNavigationActive() {
        return navigationUiController != null && navigationUiController.isNavigatingOrPlanning();
    }

    @Override
    public void stopNavigationForRouteChange() {
        if (navigationUiController != null) {
            navigationUiController.stopNavigation();
        }
    }

    @Override
    public void onActiveRouteChangedFromManagement(@NonNull final Route route, final boolean zoomToRoute) {
        clearPlacesBackStackOnManagementClose = true;
        if (zoomToRoute && !route.isEmpty()) {
            if (renderingReady && Map.isEngineCreated()) {
                zoomToFitRoute(route);
            } else {
                initialZoomToFitPending = true;
            }
        }
    }
}
