package de.deliveryroutenavigator.organicmaps.places.navigation;

public interface PlacesNavigator {

    void openSearchPlaces(String requestKey);

    void openSearchPlaces(String requestKey, boolean allowCurrentLocation);

    void openStopDetail(int stopIndex);

    void goBack();
}
