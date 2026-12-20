package de.deliveryroutenavigator.organicmaps.places.search;

import android.os.Bundle;

import androidx.core.os.BundleCompat;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class SearchPlacesResultHelper {

    private static final String BUNDLE_SEARCH_RESULT = "bundle_search_result";

    private SearchPlacesResultHelper() {
    }

    public static Bundle mapObjectToBundle(final MapObject mapObject) {
        final Bundle result = new Bundle();
        result.putParcelable(BUNDLE_SEARCH_RESULT, mapObject);
        return result;
    }

    public static MapObject bundleToMapObject(final Bundle bundle) {
        return BundleCompat.getParcelable(
                bundle,
                BUNDLE_SEARCH_RESULT,
                MapObject.class);
    }
}
