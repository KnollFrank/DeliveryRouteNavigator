package de.deliveryroutenavigator.organicmaps.routing.management;

import androidx.annotation.NonNull;

import de.deliveryroutenavigator.organicmaps.routing.Route;

public interface RouteManagementHost {

    void openRouteManagement();

    boolean isNavigationActive();

    void stopNavigationForRouteChange();

    void onActiveRouteChangedFromManagement(@NonNull Route route, boolean zoomToRoute);
}
