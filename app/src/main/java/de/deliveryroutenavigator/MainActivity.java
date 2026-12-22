package de.deliveryroutenavigator;

import android.Manifest;
import android.annotation.SuppressLint;
import android.location.Location;
import android.os.Bundle;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LocationState;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.LocationAndCompassTracker;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadProgressDialogFragment;
import de.deliveryroutenavigator.organicmaps.downloader.MapDownloadPromptDialogFragment;
import de.deliveryroutenavigator.organicmaps.places.SearchResultViewModel;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.NavigationUiController;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.StopArrivalEvent;
import de.deliveryroutenavigator.organicmaps.routing.StopArrivalListener;

public class MainActivity extends AppCompatActivity implements NavigationHost {

    private static final String TAG = MainActivity.class.getSimpleName();
    private NavigationUiController navigationUiController;

    @SuppressLint("MissingPermission")
    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        final boolean shouldPromptInitialMap = savedInstanceState == null;
        LocationPermissionRequester.requestLocationPermission(
                new LocationPermissionRequester.LocationPermissionCallback() {

                    @SuppressLint("MissingPermission")
                    @Override
                    public void onLocationPermissionGranted() {
                        OrganicMapsInitializer.initializeOrganicMapsAndThen(
                                getOrganicMaps(),
                                organicMaps -> {
                                    final ActivityMainBinding binding = ActivityMainBinding.inflate(getLayoutInflater());
                                    setContentView(binding.getRoot());
                                    final LocationAndCompassTracker locationAndCompassTracker =
                                            new LocationAndCompassTracker(
                                                    organicMaps.getLocationHelper(),
                                                    organicMaps.getSensorHelper(),
                                                    getLifecycle());
                                    final MapController mapController =
                                            new MapController(
                                                    binding.map,
                                                    organicMaps.getLocationHelper(),
                                                    locationAndCompassTracker,
                                                    new Map.CallbackUnsupported() {

                                                        @Override
                                                        public void report() {
                                                        }
                                                    },
                                                    false);
                                    getLifecycle().addObserver(mapController);
                                    getLifecycle().addObserver(locationAndCompassTracker);
                                    configureUI(binding, mapController, organicMaps);
                                    if (shouldPromptInitialMap) {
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
                             final OrganicMaps organicMaps) {
        final UiHelper uiHelper =
                new UiHelper(
                        binding,
                        mapController,
                        PixelConverter.of(getResources().getDisplayMetrics()));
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
                                Toast
                                        .makeText(MainActivity.this, message, Toast.LENGTH_LONG)
                                        .show();
                            }
                        });
        getLifecycle().addObserver(navigationUiController);
        binding.myPosition.setOnClickListener(
                view -> LocationState.nativeSwitchToNextMode());
        binding.btnBurgerMenu.setOnClickListener(
                view -> binding.drawerLayout.open());
        SearchResultViewModel
                .of(this)
                .getSelectedSearchResult()
                .observe(
                        this,
                        searchResult -> Log.i(TAG, searchResult.getTitle(this) + " selected"));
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
    protected void onDestroy() {
        if (isFinishing() && navigationUiController != null) {
            navigationUiController.cleanupOnFinish();
        }
        super.onDestroy();
    }
}
