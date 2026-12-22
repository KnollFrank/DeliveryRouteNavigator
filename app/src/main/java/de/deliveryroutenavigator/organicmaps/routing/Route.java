package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

public record Route(List<Stop> stops) {

    public Route withStopDeliveryStatus(final int stopIndex, @NonNull final DeliveryStatus deliveryStatus) {
        if (stopIndex < 0 || stopIndex >= stops.size()) {
            return this;
        }
        final List<Stop> updatedStops = new ArrayList<>(stops);
        updatedStops.set(stopIndex, updatedStops.get(stopIndex).withDeliveryStatus(deliveryStatus));
        return new Route(List.copyOf(updatedStops));
    }

    @NonNull
    public Route withoutStop(final int stopIndex) {
        if (stopIndex < 0 || stopIndex >= stops.size()) {
            return this;
        }
        final List<Stop> updatedStops = new ArrayList<>(stops);
        updatedStops.remove(stopIndex);
        return new Route(List.copyOf(updatedStops));
    }
}
