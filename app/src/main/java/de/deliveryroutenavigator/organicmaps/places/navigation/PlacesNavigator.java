package de.deliveryroutenavigator.organicmaps.places.navigation;

public interface PlacesNavigator {

    void openSearchPlaces(String requestKey);

    void openStopDetail(int stopIndex);

    void goBack();
}
