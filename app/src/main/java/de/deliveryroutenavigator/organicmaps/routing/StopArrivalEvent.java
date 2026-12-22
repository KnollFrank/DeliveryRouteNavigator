package de.deliveryroutenavigator.organicmaps.routing;

import java.util.Optional;

import app.organicmaps.sdk.routing.RouteMarkData;

public record StopArrivalEvent(int stopIndex,
                               RouteMarkData routeMarkData,
                               boolean isDestination) {

    public String title() {
        return Optional
                .ofNullable(routeMarkData.mTitle)
                .orElse("");
    }

    public String subtitle() {
        return Optional
                .ofNullable(routeMarkData.mSubtitle)
                .orElse("");
    }
}
