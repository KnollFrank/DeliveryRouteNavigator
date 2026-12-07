package de.deliveryroutenavigator.organicmaps;

import java.util.List;
import java.util.Optional;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;

class MapDownloaderWorker {

    private final CountryId countryId;
    private final MapManager.StorageCallback storageCallback;
    private Optional<RegisteredStorageCallback> registeredStorageCallback = Optional.empty();

    public MapDownloaderWorker(final CountryId countryId, final MapManager.StorageCallback storageCallback) {
        this.countryId = countryId;
        this.storageCallback = storageCallback;
    }

    public void downloadOrUpdateMap() {
        final CountryItem countryItem = CountryItem.fill(countryId.value());
        if (countryItem.status == CountryItem.STATUS_DONE) {
            storageCallback.onStatusChanged(
                    List.of(
                            new MapManager.StorageCallbackData(
                                    countryItem.id,
                                    countryItem.status,
                                    countryItem.errorCode,
                                    !countryItem.isExpandable())));
        } else {
            final RegisteredStorageCallback registeredStorageCallback =
                    RegisteredStorageCallback.register(wrap(countryId, storageCallback));
            this.registeredStorageCallback = Optional.of(registeredStorageCallback);
            downloadOrUpdateMap(countryItem, registeredStorageCallback);
        }
    }

    private void downloadOrUpdateMap(final CountryItem countryItem,
                                     final RegisteredStorageCallback registeredStorageCallback) {
        switch (countryItem.status) {
            case CountryItem.STATUS_ENQUEUED,
                 CountryItem.STATUS_PROGRESS,
                 CountryItem.STATUS_APPLYING -> {
            }
            case CountryItem.STATUS_UPDATABLE -> {
                if (!MapManager.nativeHasSpaceToUpdate(countryId.value())) {
                    registeredStorageCallback.unregister();
                    return;
                }
                MapManager.startUpdate(countryId.value());
            }
            case CountryItem.STATUS_FAILED -> MapManager.retryDownload(countryId.value());
            default -> {
                if (!MapManager.nativeHasSpaceToDownloadCountry(countryId.value())) {
                    registeredStorageCallback.unregister();
                    return;
                }
                MapManager.startDownload(countryId.value());
            }
        }
    }

    private MapManager.StorageCallback wrap(final CountryId countryId,
                                            final MapManager.StorageCallback storageCallback) {
        return new MapManager.StorageCallback() {

            @Override
            public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
                storageCallback.onStatusChanged(data);
                if (isCountryIdDownloaded(countryId, data)) {
                    registeredStorageCallback.ifPresent(RegisteredStorageCallback::unregister);
                }
            }

            @Override
            public void onProgress(final String countryId, final MapManager.Progress progress) {
                storageCallback.onProgress(countryId, progress);
            }

            private boolean isCountryIdDownloaded(final CountryId countryId,
                                                  final List<MapManager.StorageCallbackData> data) {
                return data.stream().anyMatch(storageCallbackData -> isCountryIdDownloaded(countryId, storageCallbackData));
            }

            private boolean isCountryIdDownloaded(final CountryId countryId, final MapManager.StorageCallbackData storageCallbackData) {
                return countryId.value().equals(storageCallbackData.countryId) && storageCallbackData.newStatus == CountryItem.STATUS_DONE;
            }
        };
    }
}