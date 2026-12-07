package de.deliveryroutenavigator;

import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.Arrays;
import java.util.List;
import java.util.StringJoiner;
import java.util.function.Consumer;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapController;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.search.SearchEngine;
import app.organicmaps.sdk.search.SearchListener;
import app.organicmaps.sdk.search.SearchResult;
import app.organicmaps.sdk.util.log.Logger;
import de.deliveryroutenavigator.organicmaps.CountryId;
import de.deliveryroutenavigator.organicmaps.MapDownloader;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;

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
                                    search(
                                            "Kingersheimer Straße 70",
                                            searchResults ->
                                                    Log.i(TAG, "" + searchResults)));
                });
    }

    private void search(final String query, Consumer<List<SearchResult>> doWithSearchResults) {
        final long requestTimestamp = System.nanoTime();
        SearchEngine.INSTANCE.addListener(
                new SearchListener() {

                    private SearchResult[] results;

                    @Override
                    public void onResultsUpdate(@NonNull final SearchResult[] results, final long timestamp) {
                        if (timestamp != requestTimestamp) {
                            return;
                        }
                        this.results = results;
                    }

                    @Override
                    public void onResultsEnd(final long timestamp) {
                        if (timestamp != requestTimestamp) {
                            return;
                        }
                        SearchEngine.INSTANCE.removeListener(this);
                        doWithSearchResults.accept(Arrays.stream(results).toList());
                    }
                });
        SearchEngine.INSTANCE.search(this, query, false, requestTimestamp, false, 0.0, 0.0);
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