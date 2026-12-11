package de.deliveryroutenavigator;

import android.Manifest;
import android.annotation.SuppressLint;
import android.location.Location;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.RequiresPermission;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import org.jspecify.annotations.NonNull;

import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.util.log.Logger;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.CountryId;
import de.deliveryroutenavigator.organicmaps.MapDownloader;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.Search;
import de.deliveryroutenavigator.organicmaps.StorageCallback;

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
                                            new OnApplyWindowInsetsListener() {

                                                @Override
                                                public @NonNull WindowInsetsCompat onApplyWindowInsets(@NonNull final View view, @NonNull final WindowInsetsCompat insets) {
                                                    final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                                                    final int topInset = systemBars.top;
                                                    if (binding.btnBurgerMenu.getLayoutParams() instanceof final ViewGroup.MarginLayoutParams params) {
                                                        params.topMargin = topInset;
                                                        binding.btnBurgerMenu.setLayoutParams(params);
                                                    }
                                                    final ViewGroup.LayoutParams spacerParams = binding.drawerContent.drawerHeaderTopSpacer.getLayoutParams();
                                                    spacerParams.height = topInset + PixelConverter.of(getResources().getDisplayMetrics()).dpToPx(8);
                                                    binding.drawerContent.drawerHeaderTopSpacer.setLayoutParams(spacerParams);
                                                    return insets;
                                                }
                                            });
                                    ViewCompat.requestApplyInsets(binding.getRoot());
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
                                    binding.btnBurgerMenu.setOnClickListener(
                                            view -> binding.drawerLayout.open());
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

    private void startLocationTracking(final LocationHelper locationHelper) {
        locationHelper.resumeLocationInForeground();
        if (LocationState.getMode() == LocationState.NOT_FOLLOW_NO_POSITION) {
            LocationState.nativeSwitchToNextMode();
        }
    }
}