package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import app.organicmaps.sdk.routing.RouteMarkData;

public record StopArrivalEvent(int stopIndex, @NonNull RouteMarkData routeMarkData, boolean isDestination) {

    @NonNull
    public String title() {
        return routeMarkData.mTitle != null ? routeMarkData.mTitle : "";
    }
}
