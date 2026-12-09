package de.deliveryroutenavigator.organicmaps;

import app.organicmaps.sdk.downloader.MapManager;

public interface StorageCallback extends MapManager.StorageCallback {

    void onCountryIdDownloaded(CountryId countryId);
}
