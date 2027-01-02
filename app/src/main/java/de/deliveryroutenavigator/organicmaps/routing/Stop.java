package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public record Stop(
        @NonNull MapObject mapObject,
        @NonNull DeliveryStatus deliveryStatus,
        @NonNull StopOrder stopOrder,
        @Nullable Integer earliestArrivalMinuteOfDay,
        @Nullable Integer latestArrivalMinuteOfDay,
        @Nullable Integer serviceDurationSeconds) {

    public static final int MIN_MINUTE_OF_DAY = 0;
    public static final int MAX_MINUTE_OF_DAY = 24 * 60 - 1;

    public Stop {
        Objects.requireNonNull(mapObject, "mapObject");
        Objects.requireNonNull(deliveryStatus, "deliveryStatus");
        Objects.requireNonNull(stopOrder, "stopOrder");
        validateMinuteOfDay(earliestArrivalMinuteOfDay, "earliestArrivalMinuteOfDay");
        validateMinuteOfDay(latestArrivalMinuteOfDay, "latestArrivalMinuteOfDay");
        if (earliestArrivalMinuteOfDay != null
                && latestArrivalMinuteOfDay != null
                && earliestArrivalMinuteOfDay > latestArrivalMinuteOfDay) {
            throw new IllegalArgumentException(
                    "earliestArrivalMinuteOfDay (" + earliestArrivalMinuteOfDay
                            + ") must be <= latestArrivalMinuteOfDay (" + latestArrivalMinuteOfDay + ")");
        }
        if (serviceDurationSeconds != null && serviceDurationSeconds < 0) {
            throw new IllegalArgumentException(
                    "serviceDurationSeconds must be >= 0, got " + serviceDurationSeconds);
        }
    }

    public Stop(@NonNull final MapObject mapObject) {
        this(mapObject, DeliveryStatus.PENDING, StopOrder.AUTO, null, null, null);
    }

    public Stop(@NonNull final MapObject mapObject, @NonNull final DeliveryStatus deliveryStatus) {
        this(mapObject, deliveryStatus, StopOrder.AUTO, null, null, null);
    }

    public Stop(@NonNull final MapObject mapObject,
                @NonNull final DeliveryStatus deliveryStatus,
                @NonNull final StopOrder stopOrder) {
        this(mapObject, deliveryStatus, stopOrder, null, null, null);
    }

    public boolean hasTimeWindow() {
        return earliestArrivalMinuteOfDay != null || latestArrivalMinuteOfDay != null;
    }

    public boolean hasCustomServiceDuration() {
        return serviceDurationSeconds != null;
    }

    public int effectiveServiceDurationSeconds(final int defaultServiceDurationSeconds) {
        if (serviceDurationSeconds != null) {
            return serviceDurationSeconds;
        }
        return Math.max(0, defaultServiceDurationSeconds);
    }

    @NonNull
    public Stop withDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        return new Stop(
                mapObject,
                deliveryStatus,
                stopOrder,
                earliestArrivalMinuteOfDay,
                latestArrivalMinuteOfDay,
                serviceDurationSeconds);
    }

    @NonNull
    public Stop withStopOrder(@NonNull final StopOrder stopOrder) {
        return new Stop(
                mapObject,
                deliveryStatus,
                stopOrder,
                earliestArrivalMinuteOfDay,
                latestArrivalMinuteOfDay,
                serviceDurationSeconds);
    }

    @NonNull
    public Stop withMapObject(@NonNull final MapObject updatedMapObject) {
        return new Stop(
                updatedMapObject,
                deliveryStatus,
                stopOrder,
                earliestArrivalMinuteOfDay,
                latestArrivalMinuteOfDay,
                serviceDurationSeconds);
    }

    @NonNull
    public Stop withTimeWindow(@Nullable final Integer earliestMinuteOfDay,
                               @Nullable final Integer latestMinuteOfDay) {
        return new Stop(
                mapObject,
                deliveryStatus,
                stopOrder,
                earliestMinuteOfDay,
                latestMinuteOfDay,
                serviceDurationSeconds);
    }

    @NonNull
    public Stop withServiceDurationSeconds(@Nullable final Integer updatedServiceDurationSeconds) {
        return new Stop(
                mapObject,
                deliveryStatus,
                stopOrder,
                earliestArrivalMinuteOfDay,
                latestArrivalMinuteOfDay,
                updatedServiceDurationSeconds);
    }

    static void validateMinuteOfDay(@Nullable final Integer minuteOfDay, @NonNull final String fieldName) {
        if (minuteOfDay != null
                && (minuteOfDay < MIN_MINUTE_OF_DAY || minuteOfDay > MAX_MINUTE_OF_DAY)) {
            throw new IllegalArgumentException(
                    fieldName + " must be in [" + MIN_MINUTE_OF_DAY + ", " + MAX_MINUTE_OF_DAY
                            + "], got " + minuteOfDay);
        }
    }
}
