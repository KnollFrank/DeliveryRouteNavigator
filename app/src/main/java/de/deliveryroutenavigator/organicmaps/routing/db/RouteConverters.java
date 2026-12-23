package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.TypeConverter;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;

public final class RouteConverters {

    private RouteConverters() {
    }

    @TypeConverter
    @NonNull
    public static String fromDeliveryStatus(@Nullable final DeliveryStatus status) {
        return (status != null ? status : DeliveryStatus.PENDING).name();
    }

    @TypeConverter
    @NonNull
    public static DeliveryStatus toDeliveryStatus(@Nullable final String value) {
        if (value == null || value.isEmpty()) {
            return DeliveryStatus.PENDING;
        }
        try {
            return DeliveryStatus.valueOf(value);
        } catch (final IllegalArgumentException e) {
            return DeliveryStatus.PENDING;
        }
    }
}
