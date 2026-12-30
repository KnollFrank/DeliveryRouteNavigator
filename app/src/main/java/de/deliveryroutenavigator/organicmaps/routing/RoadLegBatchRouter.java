package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.routing.DistanceMatrixProgressListener;
import app.organicmaps.sdk.routing.RoadLegsCancelChecker;
import app.organicmaps.sdk.routing.RoadLegsResult;

@FunctionalInterface
public interface RoadLegBatchRouter {

    @Nullable
    RoadLegsResult calculateRoadLegs(
            @NonNull LatLon[] fromStops,
            @NonNull LatLon[] toStops,
            boolean includePolylines,
            @Nullable DistanceMatrixProgressListener progressListener,
            @Nullable RoadLegsCancelChecker cancelChecker);
}
