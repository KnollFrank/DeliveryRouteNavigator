package de.deliveryroutenavigator;

import android.Manifest;
import android.annotation.SuppressLint;
import android.location.Location;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.util.log.Logger;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.CountryId;
import de.deliveryroutenavigator.organicmaps.MapDownloader;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.Search;

public class MainActivity extends AppCompatActivity {

    public static final String TAG = MainActivity.class.getSimpleName();

    private MapController mapController;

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
                                    ViewCompat.setOnApplyWindowInsetsListener(
                                            binding.getRoot(),
                                            (view, insets) -> {
                                                final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                                                view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                                                return insets;
                                            });
                                    mapController =
                                            new MapController(
                                                    binding.map,
                                                    organicMaps.getLocationHelper(),
                                                    new MapRenderingListener() {

                                                        @Override
                                                        public void onRenderingInitializationFinished() {
                                                            startLocationTracking(organicMaps.getLocationHelper());
                                                        }
                                                    },
                                                    new Map.CallbackUnsupported() {

                                                        @Override
                                                        public void report() {
                                                        }
                                                    },
                                                    false);
                                    getLifecycle().addObserver(mapController);
                                    binding.myPosition.setOnClickListener(
                                            view -> LocationState.nativeSwitchToNextMode());
                                    downloadMap(
                                            () ->
                                                    new Search(getApplicationContext()).search(
                                                            "Kingersheimer Straße 70",
                                                            searchResults ->
                                                                    searchResults
                                                                            .stream()
                                                                            .map(searchResult ->
                                                                                         String.format(
                                                                                                 "Title: %s, Address: %s",
                                                                                                 searchResult.getTitle(getApplicationContext()),
                                                                                                 searchResult.getFormattedAddress(getApplicationContext())))
                                                                            .toList()
                                                                            .forEach(searchResult -> Log.i(TAG, searchResult))));
                                });
                    }

                    @Override
                    public void onLocationPermissionDenied() {
                        Log.w(TAG, "Location permission denied");
                    }
                },
                this);
    }

    @Override
    protected void onPause() {
        getOrganicMaps().getLocationHelper().stop();
        super.onPause();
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
                                    new MapManager.StorageCallback() {

                                        @Override
                                        public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
                                            data.forEach(storageCallbackData -> Logger.i(TAG, "onStatusChanged: " + asString(storageCallbackData)));
                                            if (isCountryIdDownloaded(countryId, data)) {
                                                whenDownloaded.run();
                                            }
                                        }

                                        @Override
                                        public void onProgress(final String countryId, final MapManager.Progress progress) {
                                            Logger.i(
                                                    TAG,
                                                    String.format(
                                                            "Downloaded: %d %% of %s",
                                                            progress.getTotalBytes() > 0 ?
                                                                    progress.getDownloadedBytes() * 100 / progress.getTotalBytes() :
                                                                    0,
                                                            countryId));
                                        }

                                        private String asString(final MapManager.StorageCallbackData storageCallbackData) {
                                            return new StringJoiner(", ", MapManager.StorageCallbackData.class.getSimpleName() + "[", "]")
                                                    .add("countryId='" + storageCallbackData.countryId + "'")
                                                    .add("newStatus=" + storageCallbackData.newStatus)
                                                    .add("errorCode=" + storageCallbackData.errorCode)
                                                    .add("isLeafNode=" + storageCallbackData.isLeafNode)
                                                    .toString();
                                        }

                                        private boolean isCountryIdDownloaded(final CountryId countryId,
                                                                              final List<MapManager.StorageCallbackData> data) {
                                            return data.stream().anyMatch(storageCallbackData -> isCountryIdDownloaded(countryId, storageCallbackData));
                                        }

                                        private boolean isCountryIdDownloaded(final CountryId countryId, final MapManager.StorageCallbackData storageCallbackData) {
                                            return countryId.value().equals(storageCallbackData.countryId) && storageCallbackData.newStatus == CountryItem.STATUS_DONE;
                                        }
                                    });
                        });
    }

    private void startLocationTracking(final LocationHelper locationHelper) {
        locationHelper.resumeLocationInForeground();
        if (LocationState.getMode() == LocationState.NOT_FOLLOW_NO_POSITION) {
            LocationState.nativeSwitchToNextMode();
        }
    }
}