package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public interface RouteMapDownloadHost {

    void onStopAddedToRoute(@NonNull Route route, @NonNull MapObject addedStop);

    boolean promptMissingMapsForRouteIfNeeded(@NonNull Route route, boolean includeCorridor);
}
