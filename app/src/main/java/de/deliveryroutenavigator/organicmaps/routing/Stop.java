package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public record Stop(
        MapObject mapObject,
        DeliveryStatus deliveryStatus,
        StopOrder stopOrder) {

    public Stop {
        Objects.requireNonNull(mapObject, "mapObject");
        Objects.requireNonNull(deliveryStatus, "deliveryStatus");
        Objects.requireNonNull(stopOrder, "stopOrder");
    }

    public Stop(final MapObject mapObject) {
        this(mapObject, DeliveryStatus.PENDING, StopOrder.AUTO);
    }

    public Stop(final MapObject mapObject, final DeliveryStatus deliveryStatus) {
        this(mapObject, deliveryStatus, StopOrder.AUTO);
    }

    public Stop withDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        return new Stop(mapObject, deliveryStatus, stopOrder);
    }

    public Stop withStopOrder(@NonNull final StopOrder stopOrder) {
        return new Stop(mapObject, deliveryStatus, stopOrder);
    }

    public Stop withMapObject(@NonNull final MapObject updatedMapObject) {
        return new Stop(updatedMapObject, deliveryStatus, stopOrder);
    }
}
