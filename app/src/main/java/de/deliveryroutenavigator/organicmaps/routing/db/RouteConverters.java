package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.TypeConverter;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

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

    @TypeConverter
    @NonNull
    public static String fromStopRole(@Nullable final StopRole role) {
        return (role != null ? role : StopRole.STOP).name();
    }

    @TypeConverter
    @NonNull
    public static StopRole toStopRole(@Nullable final String value) {
        if (value == null || value.isEmpty()) {
            return StopRole.STOP;
        }
        try {
            return StopRole.valueOf(value);
        } catch (final IllegalArgumentException e) {
            return StopRole.STOP;
        }
    }

    @TypeConverter
    @NonNull
    public static String fromStopOrder(@Nullable final StopOrder order) {
        return (order != null ? order : StopOrder.AUTO).name();
    }

    @TypeConverter
    @NonNull
    public static StopOrder toStopOrder(@Nullable final String value) {
        if (value == null || value.isEmpty()) {
            return StopOrder.AUTO;
        }
        try {
            return StopOrder.valueOf(value);
        } catch (final IllegalArgumentException e) {
            return StopOrder.AUTO;
        }
    }
}
