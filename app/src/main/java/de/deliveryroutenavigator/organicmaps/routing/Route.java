package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record Route(
        @Nullable Stop start,
        @NonNull List<Stop> deliveryStops,
        @Nullable Stop end) {

    public Route {
        Objects.requireNonNull(deliveryStops, "deliveryStops");
        deliveryStops = List.copyOf(deliveryStops);
    }

    public Route(@NonNull final List<Stop> stops) {
        this(null, stops, null);
    }

    @NonNull
    public static Route empty() {
        return new Route(null, List.of(), null);
    }

    public boolean hasStart() {
        return start != null;
    }

    public boolean hasEnd() {
        return end != null;
    }

    public boolean isEmpty() {
        return start == null && deliveryStops.isEmpty() && end == null;
    }

    public int size() {
        return (start != null ? 1 : 0) + deliveryStops.size() + (end != null ? 1 : 0);
    }

    @NonNull
    public List<Stop> stops() {
        final List<Stop> allStops = new ArrayList<>(size());
        if (start != null) {
            allStops.add(start);
        }
        allStops.addAll(deliveryStops);
        if (end != null) {
            allStops.add(end);
        }
        return List.copyOf(allStops);
    }

    public boolean isStartIndex(final int stopIndex) {
        return start != null && stopIndex == 0;
    }

    public boolean isEndIndex(final int stopIndex) {
        return end != null && stopIndex == size() - 1;
    }

    public int deliveryStopIndexForRouteStopIndex(final int stopIndex) {
        final int offset = start != null ? 1 : 0;
        final int deliveryIndex = stopIndex - offset;
        if (deliveryIndex < 0 || deliveryIndex >= deliveryStops.size()) {
            return -1;
        }
        return deliveryIndex;
    }

    /**
     * Returns the route stop index of the next open ({@link DeliveryStatus#PENDING}) stop that can
     * be navigated to: the first open delivery stop, or the end location if all delivery stops are
     * finished. Returns {@code -1} if no open navigable stop remains.
     */
    public int findNextNavigableStopIndex() {
        final int deliveryOffset = start != null ? 1 : 0;
        for (int i = 0; i < deliveryStops.size(); i++) {
            final Stop stop = deliveryStops.get(i);
            if (stop.deliveryStatus() == DeliveryStatus.PENDING && !stop.mapObject().isMyPosition()) {
                return deliveryOffset + i;
            }
        }
        if (end != null && end.deliveryStatus() == DeliveryStatus.PENDING) {
            return size() - 1;
        }
        return -1;
    }

    @NonNull
    public Route withStart(@Nullable final Stop newStart) {
        return new Route(newStart, deliveryStops, end);
    }

    @NonNull
    public Route withAddedDeliveryStop(@NonNull final Stop newStop) {
        Objects.requireNonNull(newStop, "newStop");
        final List<Stop> updatedStops = new ArrayList<>(deliveryStops.size() + 1);
        updatedStops.addAll(deliveryStops);
        updatedStops.add(newStop);
        return new Route(start, updatedStops, end);
    }

    @NonNull
    public Route withDeliveryStops(@NonNull final List<Stop> updatedDeliveryStops) {
        return new Route(start, updatedDeliveryStops, end);
    }

    @NonNull
    public Route withEnd(@Nullable final Stop newEnd) {
        return new Route(start, deliveryStops, newEnd);
    }

    @NonNull
    public Route withStop(final int stopIndex, @NonNull final Stop updatedStop) {
        Objects.requireNonNull(updatedStop, "updatedStop");
        if (stopIndex < 0 || stopIndex >= size()) {
            return this;
        }
        if (isStartIndex(stopIndex)) {
            return withStart(updatedStop);
        }
        if (isEndIndex(stopIndex)) {
            return withEnd(updatedStop);
        }
        final int deliveryIndex = deliveryStopIndexForRouteStopIndex(stopIndex);
        if (deliveryIndex < 0) {
            return this;
        }
        final List<Stop> updatedStops = new ArrayList<>(deliveryStops);
        updatedStops.set(deliveryIndex, updatedStop);
        return new Route(start, updatedStops, end);
    }

    @NonNull
    public Route withStopDeliveryStatus(final int stopIndex, @NonNull final DeliveryStatus deliveryStatus) {
        Objects.requireNonNull(deliveryStatus, "deliveryStatus");
        if (stopIndex < 0 || stopIndex >= size()) {
            return this;
        }
        if (start != null && stopIndex == 0) {
            return withStart(start.withDeliveryStatus(deliveryStatus));
        }
        if (end != null && stopIndex == size() - 1) {
            return withEnd(end.withDeliveryStatus(deliveryStatus));
        }
        final int deliveryIndex = deliveryStopIndexForRouteStopIndex(stopIndex);
        if (deliveryIndex < 0) {
            return this;
        }
        final List<Stop> updatedStops = new ArrayList<>(deliveryStops);
        updatedStops.set(deliveryIndex, updatedStops.get(deliveryIndex).withDeliveryStatus(deliveryStatus));
        return new Route(start, updatedStops, end);
    }

    @NonNull
    public Route withStopOrder(final int stopIndex, @NonNull final StopOrder stopOrder) {
        Objects.requireNonNull(stopOrder, "stopOrder");
        if (stopIndex < 0 || stopIndex >= size() || isStartIndex(stopIndex) || isEndIndex(stopIndex)) {
            return this;
        }
        final int deliveryIndex = deliveryStopIndexForRouteStopIndex(stopIndex);
        if (deliveryIndex < 0) {
            return this;
        }
        final List<Stop> updatedStops = new ArrayList<>(deliveryStops);
        updatedStops.set(deliveryIndex, updatedStops.get(deliveryIndex).withStopOrder(stopOrder));
        return new Route(start, updatedStops, end);
    }

    @NonNull
    public Route withoutStop(final int stopIndex) {
        if (stopIndex < 0 || stopIndex >= size()) {
            return this;
        }
        if (isStartIndex(stopIndex)) {
            return new Route(null, deliveryStops, end);
        }
        if (isEndIndex(stopIndex)) {
            return new Route(start, deliveryStops, null);
        }
        final int deliveryIndex = deliveryStopIndexForRouteStopIndex(stopIndex);
        if (deliveryIndex < 0) {
            return this;
        }
        final List<Stop> updatedStops = new ArrayList<>(deliveryStops);
        updatedStops.remove(deliveryIndex);
        return new Route(start, updatedStops, end);
    }
}
