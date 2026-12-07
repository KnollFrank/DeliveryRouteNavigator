package de.deliveryroutenavigator.organicmaps;

import java.util.List;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;

class MapDownloaderWorker {

    private final String countryId;
    private final RegisteredStorageCallback registeredStorageCallback;

    public MapDownloaderWorker(final String countryId, final MapManager.StorageCallback storageCallback) {
        this.countryId = countryId;
        this.registeredStorageCallback = RegisteredStorageCallback.register(wrap(countryId, storageCallback));
    }

    public void downloadOrUpdateMap() {
        switch (CountryItem.fill(countryId).status) {
            case CountryItem.STATUS_DONE -> registeredStorageCallback.unregister();
            case CountryItem.STATUS_ENQUEUED,
                 CountryItem.STATUS_PROGRESS,
                 CountryItem.STATUS_APPLYING -> {
            }
            case CountryItem.STATUS_UPDATABLE -> {
                if (!MapManager.nativeHasSpaceToUpdate(countryId)) {
                    registeredStorageCallback.unregister();
                    return;
                }
                MapManager.startUpdate(countryId);
            }
            case CountryItem.STATUS_FAILED -> MapManager.retryDownload(countryId);
            default -> {
                if (!MapManager.nativeHasSpaceToDownloadCountry(countryId)) {
                    registeredStorageCallback.unregister();
                    return;
                }
                MapManager.startDownload(countryId);
            }
        }
    }

    private MapManager.StorageCallback wrap(final String countryId,
                                            final MapManager.StorageCallback storageCallback) {
        return new MapManager.StorageCallback() {

            @Override
            public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
                storageCallback.onStatusChanged(data);
                if (isCountryIdDownloaded(countryId, data)) {
                    registeredStorageCallback.unregister();
                }
            }

            @Override
            public void onProgress(final String countryId, final MapManager.Progress progress) {
                storageCallback.onProgress(countryId, progress);
            }

            private boolean isCountryIdDownloaded(final String countryId,
                                                  final List<MapManager.StorageCallbackData> data) {
                return data.stream().anyMatch(storageCallbackData -> isCountryIdDownloaded(countryId, storageCallbackData));
            }

            private boolean isCountryIdDownloaded(final String countryId, final MapManager.StorageCallbackData storageCallbackData) {
                return storageCallbackData.countryId.equals(countryId) && storageCallbackData.newStatus == CountryItem.STATUS_DONE;
            }
        };
    }
}
