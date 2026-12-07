package de.deliveryroutenavigator.organicmaps;

import app.organicmaps.sdk.downloader.MapManager;

public class MapDownloader {

    public static void downloadOrUpdateMap(final String countryId, final MapManager.StorageCallback storageCallback) {
        new MapDownloaderWorker(countryId, storageCallback).downloadOrUpdateMap();
    }
}
