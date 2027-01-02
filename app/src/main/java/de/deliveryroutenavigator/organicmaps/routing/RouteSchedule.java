package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Immutable offline schedule for a {@link Route}, containing start/end timestamps, totals, and
 * per-stop ETA, waiting time, service duration, driving times, and time-window compliance status.
 */
public record RouteSchedule(
        double startTimeSeconds,
        double endTimeSeconds,
        double totalDrivingSeconds,
        double totalServiceSeconds,
        double totalWaitingSeconds,
        @NonNull List<StopSchedule> stopSchedules) {

    public enum TimeWindowStatus {
        NONE,
        ON_TIME,
        WAITING,
        MISSED
    }

    public record StopSchedule(
            int stopIndex,
            double arrivalSeconds,
            double waitingSeconds,
            double serviceStartSeconds,
            int serviceDurationSeconds,
            double departureSeconds,
            double drivingFromPreviousSeconds,
            @Nullable Double drivingToNextSeconds,
            @NonNull TimeWindowStatus timeWindowStatus,
            @NonNull DeliveryStatus deliveryStatus) {

        public StopSchedule {
            Objects.requireNonNull(timeWindowStatus, "timeWindowStatus");
            Objects.requireNonNull(deliveryStatus, "deliveryStatus");
        }

        public boolean hasWaitingTime() {
            return waitingSeconds >= 30.0;
        }

        public boolean hasActiveTimeWindowWarning() {
            return timeWindowStatus == TimeWindowStatus.MISSED
                    && deliveryStatus == DeliveryStatus.PENDING;
        }
    }

    public RouteSchedule {
        Objects.requireNonNull(stopSchedules, "stopSchedules");
        stopSchedules = List.copyOf(stopSchedules);
    }

    public double totalDurationSeconds() {
        return Math.max(0.0, endTimeSeconds - startTimeSeconds);
    }

    @Nullable
    public StopSchedule stopSchedule(final int stopIndex) {
        if (stopIndex < 0 || stopIndex >= stopSchedules.size()) {
            return null;
        }
        return stopSchedules.get(stopIndex);
    }

    public int missedTimeWindowCount() {
        int count = 0;
        for (final StopSchedule stopSchedule : stopSchedules) {
            if (stopSchedule.hasActiveTimeWindowWarning()) {
                count++;
            }
        }
        return count;
    }

    public boolean hasMissedTimeWindows() {
        return missedTimeWindowCount() > 0;
    }
}
