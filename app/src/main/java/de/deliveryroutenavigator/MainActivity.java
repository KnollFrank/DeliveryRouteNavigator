package de.deliveryroutenavigator;

import android.Manifest;
import android.annotation.SuppressLint;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.downloader.UpdateInfo;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.routing.RouteMarkData;
import app.organicmaps.sdk.routing.RoutingController;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.BottomSheetHost;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.LocationAndCompassTracker;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadProgressDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadPromptDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloaderActivity;
import de.deliveryroutenavigator.organicmaps.places.SearchResultViewModel;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryConfirmationDialogFragment;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.NavigationUiController;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Routes;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.StopArrivalEvent;
import de.deliveryroutenavigator.organicmaps.routing.StopArrivalListener;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;
import de.deliveryroutenavigator.settings.SettingsActivity;

public class MainActivity extends AppCompatActivity implements NavigationHost, BottomSheetHost {

    private static final String TAG = MainActivity.class.getSimpleName();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ActivityMainBinding binding;
    private NavigationUiController navigationUiController;
    private boolean initialRouteMapSyncDone;
    private boolean restoreRouteOnMapPending;

    @SuppressLint("MissingPermission")
    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        registerDeliveryConfirmationResultListener();
        final RoutingStateViewModel routingStateViewModel = RoutingStateViewModel.of(this);
        final boolean isFreshStart = savedInstanceState == null;
        LocationPermissionRequester.requestLocationPermission(
                new LocationPermissionRequester.LocationPermissionCallback() {

                    @SuppressLint("MissingPermission")
                    @Override
                    public void onLocationPermissionGranted() {
                        OrganicMapsInitializer.initializeOrganicMapsAndThen(
                                getOrganicMaps(),
                                organicMaps -> {
                                    if (isFinishing() || isDestroyed()) {
                                        return;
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
                                    observeInitialRouteRestoration(
                                            routingStateViewModel,
                                            locationAndCompassTracker,
                                            isFreshStart);
                                    if (isFreshStart) {
                                        promptInitialMapDownloadIfNeeded();
                                    }
                                });
                    }

                    @Override
                    public void onLocationPermissionDenied() {
                        Log.w(TAG, "Location permission denied");
                    }
                },
                this);
    }

    private void observeInitialRouteRestoration(
            @NonNull final RoutingStateViewModel routingStateViewModel,
            @NonNull final LocationAndCompassTracker locationAndCompassTracker,
            final boolean shouldZoomToCurrentLocationIfEmpty) {
        routingStateViewModel
                .getCurrentRouteLiveData()
                .observe(
                        this,
                        route -> {
                            if (route == null || initialRouteMapSyncDone) {
                                return;
                            }
                            initialRouteMapSyncDone = true;
                            if (!route.stops().isEmpty()) {
                                if (!hasActiveRouteOnMap()) {
                                    restoreRouteOnMapPending = true;
                                    restoreRouteOnMapIfReady();
                                }
                            } else if (shouldZoomToCurrentLocationIfEmpty) {
                                locationAndCompassTracker.enableInitialZoomToCurrentLocation();
                            }
                        });
    }

    private static boolean hasActiveRouteOnMap() {
        final RoutingController routingController = RoutingController.get();
        if (routingController.isPlanning() || routingController.isNavigating()) {
            return true;
        }
        final RouteMarkData[] routePoints = Framework.nativeGetRoutePoints();
        return routePoints.length > 0;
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
                locationAndCompassTracker.onRenderingRestored();
                restoreRouteOnMapIfReady();
            }

            @Override
            public void onRenderingInitializationFinished() {
                locationAndCompassTracker.onRenderingInitializationFinished();
                restoreRouteOnMapIfReady();
            }
        };
    }

    private void restoreRouteOnMapIfReady() {
        if (!restoreRouteOnMapPending || !Map.isEngineCreated()) {
            return;
        }
        restoreRouteOnMapPending = false;
        if (hasActiveRouteOnMap()) {
            return;
        }
        final Route activeRoute = RoutingStateViewModel.of(this).getCurrentRoute();
        if (activeRoute != null && !activeRoute.stops().isEmpty()) {
            Routes.restoreRouteOnMap(activeRoute);
            ZoomHelper.zoomToFitRoute(activeRoute);
        }
    }

    private OrganicMaps getOrganicMaps() {
        return DeliveryRouteNavigatorApplication
                .getInstance(this)
                .getOrganicMaps();
    }

    @RequiresPermission(allOf = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION})
    private void promptInitialMapDownloadIfNeeded() {
        LocationProvider
                .of(getApplicationContext())
                .fetchCurrentLocation(locationOptional -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (locationOptional.isEmpty()) {
                        Log.w(TAG, "Current location unavailable; skipping initial map download prompt");
                        return;
                    }
                    final Location location = locationOptional.orElseThrow();
                    final String countryId = MapManager.nativeFindCountry(
                            location.getLatitude(), location.getLongitude());
                    if (countryId == null) {
                        Log.w(TAG, "Could not resolve country ID for current location");
                        return;
                    }
                    if (MapManager.nativeHasLatestVersion(countryId)) {
                        return;
                    }
                    final FragmentManager fragmentManager = getSupportFragmentManager();
                    if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed()) {
                        return;
                    }
                    if (fragmentManager.findFragmentByTag(MapDownloadPromptDialogFragment.TAG) != null
                            || fragmentManager.findFragmentByTag(MapDownloadProgressDialogFragment.TAG) != null) {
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
                });
    }

    private void configureUI(final ActivityMainBinding binding,
                             final MapController mapController,
                             final OrganicMaps organicMaps,
                             final LocationAndCompassTracker locationAndCompassTracker) {
        final UiHelper uiHelper =
                new UiHelper(
                        binding,
                        mapController,
                        PixelConverter.of(getResources().getDisplayMetrics()));
        // FK-TODO: inline BottomSheetBehavior.from(binding.bottomSheet) and compute via UiHelper.binding
        uiHelper.keepMapVisibleAboveBottomSheet(BottomSheetBehavior.from(binding.bottomSheet));
        navigationUiController =
                new NavigationUiController(
                        this,
                        binding,
                        organicMaps.getLocationHelper(),
                        RoutingStateViewModel.of(this),
                        uiHelper::makeMapVisibleAboveBottomSheet,
                        new StopArrivalListener() {

                            @Override
                            public void onStopArrived(final StopArrivalEvent stopArrivalEvent) {
                                final String message =
                                        stopArrivalEvent.isDestination() ?
                                                getString(R.string.arrival_at_destination, stopArrivalEvent.title()) :
                                                getString(R.string.arrival_at_stop, stopArrivalEvent.stopIndex(), stopArrivalEvent.title());
                                Log.i(TAG, message);
                                showOrEnqueueDeliveryDialog(stopArrivalEvent);
                            }
                        },
                        locationAndCompassTracker::onMyPositionModeChanged);
        getLifecycle().addObserver(navigationUiController);
        binding.myPosition.setOnClickListener(
                view -> LocationState.nativeSwitchToNextMode());
        binding.btnBurgerMenu.setOnClickListener(
                view -> binding.drawerLayout.open());
        binding.drawerContent.btnSettings.setOnClickListener(view -> {
            binding.drawerLayout.close();
            SettingsActivity.start(this);
        });
        binding.drawerContent.drawerItemDownloadMaps.setOnClickListener(view -> {
            binding.drawerLayout.close();
            MapDownloaderActivity.start(this);
        });
        binding.drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(@NonNull final View drawerView) {
                updateDownloadMapsBadge();
            }
        });
        updateDownloadMapsBadge();
        SearchResultViewModel
                .of(this)
                .getSelectedSearchResult()
                .observe(
                        this,
                        searchResult -> Log.i(TAG, searchResult.getTitle(this) + " selected"));
    }

    private void registerDeliveryConfirmationResultListener() {
        getSupportFragmentManager().setFragmentResultListener(
                DeliveryConfirmationDialogFragment.REQUEST_KEY,
                this,
                (requestKey, result) -> {
                    getSupportFragmentManager().clearFragmentResult(requestKey);
                    final int stopIndex = DeliveryConfirmationDialogFragment.extractStopIndex(result);
                    DeliveryConfirmationDialogFragment
                            .extractDeliveryStatus(result)
                            .ifPresent(status ->
                                    RoutingStateViewModel
                                            .of(this)
                                            .updateStopDeliveryStatus(stopIndex, status));
                    mainHandler.post(this::showNextPendingDeliveryDialog);
                });
    }

    private void showOrEnqueueDeliveryDialog(@NonNull final StopArrivalEvent stopArrivalEvent) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()
                || fragmentManager.isDestroyed()
                || fragmentManager.findFragmentByTag(DeliveryConfirmationDialogFragment.TAG) != null) {
            RoutingStateViewModel.of(this).enqueuePendingArrivalConfirmation(stopArrivalEvent);
            return;
        }
        DeliveryConfirmationDialogFragment
                .newInstance(stopArrivalEvent)
                .show(fragmentManager, DeliveryConfirmationDialogFragment.TAG);
    }

    private void showNextPendingDeliveryDialog() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        final FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.isStateSaved()
                || fragmentManager.isDestroyed()
                || fragmentManager.findFragmentByTag(DeliveryConfirmationDialogFragment.TAG) != null) {
            return;
        }
        RoutingStateViewModel
                .of(this)
                .pollNextPendingArrivalConfirmation()
                .ifPresent(event ->
                        DeliveryConfirmationDialogFragment
                                .newInstance(event)
                                .show(fragmentManager, DeliveryConfirmationDialogFragment.TAG));
    }

    private void updateDownloadMapsBadge() {
        if (binding == null || !Map.isEngineCreated()) {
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

    @Override
    protected void onResume() {
        super.onResume();
        updateDownloadMapsBadge();
        showNextPendingDeliveryDialog();
    }

    @Override
    public void startNavigation() {
        if (navigationUiController != null) {
            navigationUiController.startNavigation();
        }
    }

    @Override
    public void startSimulatedNavigation() {
        if (navigationUiController != null) {
            navigationUiController.startSimulatedNavigation();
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
        binding.bottomSheetScroll.scrollTo(0, 0);
        BottomSheetBehavior.from(binding.bottomSheet).setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        if (isFinishing() && navigationUiController != null) {
            navigationUiController.cleanupOnFinish();
        }
        super.onDestroy();
    }
}
