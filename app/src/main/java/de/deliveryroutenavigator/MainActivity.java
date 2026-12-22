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

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.common.util.concurrent.Runnables;

import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.util.log.Logger;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.CountryId;
import de.deliveryroutenavigator.organicmaps.LocationAndCompassTracker;
import de.deliveryroutenavigator.organicmaps.MapDownloader;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.StorageCallback;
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
                                    downloadMap(Runnables.doNothing());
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
    private void downloadMap(final Runnable whenDownloaded) {
        LocationProvider
                .of(getApplicationContext())
                .fetchCurrentLocation(
                        locationOptional -> {
                            final Location location = locationOptional.orElseThrow();
                            final CountryId countryId =
                                    new CountryId(
                                            Objects.requireNonNull(
                                                    MapManager.nativeFindCountry(location.getLatitude(), location.getLongitude())));
                            MapDownloader.downloadOrUpdateMap(
                                    countryId,
                                    new StorageCallback() {

                                        @Override
                                        public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
                                            data.forEach(storageCallbackData -> Logger.i(TAG, "onStatusChanged: " + asString(storageCallbackData)));
                                        }

                                        @Override
                                        public void onProgress(final String countryId, final MapManager.Progress progress) {
                                            Logger.i(
                                                    TAG,
                                                    String.format(
                                                            "Downloaded: %d%% of %s",
                                                            progress.getTotalBytes() > 0 ?
                                                                    progress.getDownloadedBytes() * 100 / progress.getTotalBytes() :
                                                                    0,
                                                            countryId));
                                        }

                                        @Override
                                        public void onCountryIdDownloaded(final CountryId countryId) {
                                            whenDownloaded.run();
                                        }

                                        private String asString(final MapManager.StorageCallbackData storageCallbackData) {
                                            return new StringJoiner(", ", MapManager.StorageCallbackData.class.getSimpleName() + "[", "]")
                                                    .add("countryId='" + storageCallbackData.countryId + "'")
                                                    .add("newStatus=" + storageCallbackData.newStatus)
                                                    .add("errorCode=" + storageCallbackData.errorCode)
                                                    .add("isLeafNode=" + storageCallbackData.isLeafNode)
                                                    .toString();
                                        }
                                    });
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
