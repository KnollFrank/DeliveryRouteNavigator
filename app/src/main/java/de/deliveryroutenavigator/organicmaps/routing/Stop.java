package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public record Stop(MapObject mapObject, DeliveryStatus deliveryStatus) {

    public Stop {
        Objects.requireNonNull(mapObject, "mapObject");
        Objects.requireNonNull(deliveryStatus, "deliveryStatus");
    }

    public Stop(final MapObject mapObject) {
        this(mapObject, DeliveryStatus.PENDING);
    }

    public Stop withDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        return new Stop(mapObject, deliveryStatus);
    }

    public Stop withMapObject(@NonNull final MapObject updatedMapObject) {
        return new Stop(updatedMapObject, deliveryStatus);
    }
}
