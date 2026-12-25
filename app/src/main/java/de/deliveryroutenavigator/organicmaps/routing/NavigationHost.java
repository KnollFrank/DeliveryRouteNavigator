package de.deliveryroutenavigator.organicmaps.routing;

public interface NavigationHost {

    void startNavigationToStop(int stopIndex);

    void startSimulatedNavigationToStop(int stopIndex);

    void cancelPendingStopNavigation();
}
