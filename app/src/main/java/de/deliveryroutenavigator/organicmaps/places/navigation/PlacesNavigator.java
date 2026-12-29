package de.deliveryroutenavigator.organicmaps.places.navigation;

import androidx.annotation.Nullable;

public interface PlacesNavigator {

    void openSearchPlaces(String requestKey);

    void openSearchPlaces(String requestKey, boolean allowCurrentLocation);

    void openSearchPlaces(String requestKey, boolean allowCurrentLocation, @Nullable String initialQuery);

    void openStopDetail(int stopIndex);

    void goBack();
}
