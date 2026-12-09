package de.deliveryroutenavigator.organicmaps;

public class MapDownloader {

    private MapDownloader() {
    }

    public static void downloadOrUpdateMap(final CountryId countryId, final StorageCallback storageCallback) {
        new MapDownloaderWorker(countryId, storageCallback).downloadOrUpdateMap();
    }
}
