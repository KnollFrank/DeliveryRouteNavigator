package de.deliveryroutenavigator.organicmaps;

import app.organicmaps.sdk.downloader.MapManager;

public class MapDownloader {

    private MapDownloader() {
    }

    public static void downloadOrUpdateMap(final CountryId countryId, final MapManager.StorageCallback storageCallback) {
        new MapDownloaderWorker(countryId, storageCallback).downloadOrUpdateMap();
    }
}
