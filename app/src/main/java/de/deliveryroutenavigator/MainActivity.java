package de.deliveryroutenavigator;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.util.Log;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;
import java.util.StringJoiner;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.util.log.Logger;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.organicmaps.CountryId;
import de.deliveryroutenavigator.organicmaps.MapDownloader;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.organicmaps.Search;

public class MainActivity extends AppCompatActivity {

    public static final String TAG = MainActivity.class.getSimpleName();

    private MapController mapController;
    private final MapRenderingListener mapRenderingListener =
            new MapRenderingListener() {
            };

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        LocationPermissionRequester.requestLocationPermission(
                new LocationPermissionRequester.LocationPermissionCallback() {

                    @SuppressLint("MissingPermission")
                    @Override
                    public void onLocationPermissionGranted() {
                        LocationProvider
                                .of(getApplicationContext())
                                .fetchCurrentLocation(
                                        location -> {
                                            if (location != null) {
                                                final double lat = location.getLatitude();
                                                final double lng = location.getLongitude();
                                                Log.d(TAG, "Breitengrad: " + lat + ", Längengrad: " + lng);
                                            } else {
                                                Log.d(TAG, "Kein Standort verfügbar (GPS evtl. aus).");
                                            }
                                        });
                    }

                    @Override
                    public void onLocationPermissionDenied() {
                    }
                },
                this);
        OrganicMapsInitializer.initializeOrganicMapsAndThen(
                DeliveryRouteNavigatorApplication
                        .getInstance(this)
                        .getOrganicMaps(),
                organicMaps -> {
                    setContentView(R.layout.activity_main);
                    ViewCompat.setOnApplyWindowInsetsListener(
                            findViewById(R.id.main),
                            (view, insets) -> {
                                final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                                view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                                return insets;
                            });
                    mapController =
                            new MapController(
                                    findViewById(R.id.map),
                                    organicMaps.getLocationHelper(),
                                    mapRenderingListener,
                                    new Map.CallbackUnsupported() {

                                        @Override
                                        public void report() {
                                        }
                                    },
                                    false);
                    getLifecycle().addObserver(mapController);
                    downloadMap(
                            () ->
                                    new Search(this).search(
                                            "Kingersheimer Straße 70",
                                            searchResults ->
                                                    searchResults
                                                            .stream()
                                                            .map(searchResult ->
                                                                         String.format(
                                                                                 "Title: %s, Address: %s",
                                                                                 searchResult.getTitle(this),
                                                                                 searchResult.getFormattedAddress(this)))
                                                            .toList()
                                                            .forEach(searchResult -> Log.i(TAG, searchResult))));
                });
    }

    private void downloadMap(final Runnable whenDownloaded) {
        final CountryId countryId = new CountryId(MapManager.nativeFindCountry(48.50171220306957, 8.993228695861701));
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
    }
}