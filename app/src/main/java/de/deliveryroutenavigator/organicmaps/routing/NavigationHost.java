package de.deliveryroutenavigator.organicmaps.routing;

public interface NavigationHost {

    void startNavigation();

    void startSimulatedNavigation();

    void startNavigationToStop(int stopIndex);

    void startSimulatedNavigationToStop(int stopIndex);

    void cancelPendingStopNavigation();
}
