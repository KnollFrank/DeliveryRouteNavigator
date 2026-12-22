package de.deliveryroutenavigator.organicmaps;

// FK-TODO: remove?
public class MapDownloader {

    private MapDownloader() {
    }

    public static void downloadOrUpdateMap(final CountryId countryId, final StorageCallback storageCallback) {
        new MapDownloaderWorker(countryId, storageCallback).downloadOrUpdateMap();
    }
}
