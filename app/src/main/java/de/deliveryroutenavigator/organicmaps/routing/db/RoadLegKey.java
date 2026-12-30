package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;

import java.util.Objects;

import app.organicmaps.sdk.location.LatLon;

public record RoadLegKey(
        long fromLatE6,
        long fromLonE6,
        long toLatE6,
        long toLonE6,
        @NonNull String routerType) {

    public static final double COORD_SCALE = 1_000_000.0;
    public static final String ROUTER_VEHICLE = "VEHICLE";

    public RoadLegKey {
        Objects.requireNonNull(routerType, "routerType");
    }

    public static long quantize(final double degrees) {
        return Math.round(degrees * COORD_SCALE);
    }

    @NonNull
    public static RoadLegKey of(@NonNull final LatLon from,
                                @NonNull final LatLon to,
                                @NonNull final String routerType) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        return new RoadLegKey(
                quantize(from.lat()),
                quantize(from.lon()),
                quantize(to.lat()),
                quantize(to.lon()),
                routerType);
    }

    public boolean isSameQuantizedPoint() {
        return fromLatE6 == toLatE6 && fromLonE6 == toLonE6;
    }
}
