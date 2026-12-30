package de.deliveryroutenavigator.organicmaps;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;

import java.io.IOException;
import java.util.function.Consumer;

import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.MapManager;
import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class OrganicMapsInitializer {

    public static final String DEFAULT_LOCAL_DOWNLOAD_SERVER = "https://github.com/KnollFrank/DeliveryRouteNavigator-Maps/releases/download/";

    private static final String TAG = OrganicMapsInitializer.class.getSimpleName();

    private OrganicMapsInitializer() {
    }

    public static void initializeOrganicMapsAndThen(@NonNull final Context context,
                                                    @NonNull final OrganicMaps organicMaps,
                                                    @NonNull final Consumer<OrganicMaps> runWhenReady) {
        try {
            organicMaps.init();
        } catch (final IOException exception) {
            throw new RuntimeException(exception);
        }
        final Context appContext = context.getApplicationContext();
        organicMaps.getMapsReadiness().runWhenReady(() -> {
            applyDefaultDownloadServerIfNeeded(appContext);
            final RoadLegCacheRepository legCache =
                    DeliveryRouteNavigatorApplication.getInstance(appContext).getRoadLegCacheRepository();
            legCache.syncWithActiveSdkAsync();
            legCache.installLiveMapChangeObserver();
            runWhenReady.accept(organicMaps);
        });
    }

    private static void applyDefaultDownloadServerIfNeeded(@NonNull final Context context) {
        final SettingsPreferences preferences = SettingsPreferences.of(context);
        if (preferences.isDownloadServerInitialized()) {
            return;
        }
        if (MapManager.getDownloadServer() == null && !MapManager.isDownloading()) {
            try {
                final boolean applied = MapManager.setDownloadServer(DEFAULT_LOCAL_DOWNLOAD_SERVER);
                if (applied) {
                    preferences.markDownloadServerInitialized();
                    Log.i(TAG, "Configured default local map download server: " + DEFAULT_LOCAL_DOWNLOAD_SERVER);
                } else {
                    Log.w(TAG, "Failed to apply default local map download server: " + DEFAULT_LOCAL_DOWNLOAD_SERVER);
                }
            } catch (final IllegalStateException exception) {
                Log.w(TAG, "Skipping default map download server setup while downloads are active", exception);
            }
        } else {
            preferences.markDownloadServerInitialized();
        }
    }
}
