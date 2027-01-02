package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure offline ETA and time-window evaluator for an ordered {@link Route} given per-leg road
 * driving durations, default stop service duration, and reference current time of day.
 */
public final class RouteScheduleCalculator {

    static final double TIME_EPSILON_SECONDS = 1e-6;
    private static final int SECONDS_PER_DAY = 24 * 60 * 60;

    private RouteScheduleCalculator() {
    }

    /**
     * Resolves the effective departure time in seconds since midnight for {@code route}.
     * Uses {@link Route#plannedStartMinuteOfDay()} if configured; otherwise falls back to
     * {@code nowSecondsOfDay}.
     */
    public static int resolveStartTimeSeconds(@NonNull final Route route, final int nowSecondsOfDay) {
        Objects.requireNonNull(route, "route");
        final Integer plannedStartMinute = route.plannedStartMinuteOfDay();
        if (plannedStartMinute != null) {
            return plannedStartMinute * 60;
        }
        return clampSecondsOfDay(nowSecondsOfDay);
    }

    /**
     * Calculates the {@link RouteSchedule} for {@code route}.
     *
     * @return the calculated schedule, or {@code null} if {@code route} has at least 2 stops and
     * {@code legDurationsSeconds} is missing or contains invalid durations for any required leg.
     */
    @Nullable
    public static RouteSchedule calculate(@NonNull final Route route,
                                          @Nullable final List<Double> legDurationsSeconds,
                                          final int defaultServiceDurationSeconds,
                                          final int nowSecondsOfDay) {
        Objects.requireNonNull(route, "route");
        final int safeDefaultServiceDuration = Math.max(0, defaultServiceDurationSeconds);
        final int startTimeSeconds = resolveStartTimeSeconds(route, nowSecondsOfDay);
        final List<Stop> stops = route.stops();
        final int stopCount = stops.size();
        if (stopCount == 0) {
            return new RouteSchedule(
                    startTimeSeconds,
                    startTimeSeconds,
                    0.0,
                    0.0,
                    0.0,
                    List.of());
        }

        final int requiredLegCount = stopCount - 1;
        if (requiredLegCount > 0) {
            if (legDurationsSeconds == null || legDurationsSeconds.size() < requiredLegCount) {
                return null;
            }
            for (int i = 0; i < requiredLegCount; i++) {
                final Double duration = legDurationsSeconds.get(i);
                if (duration == null || !Double.isFinite(duration) || duration < 0.0) {
                    return null;
                }
            }
        }

        final boolean hasStart = route.hasStart();
        final boolean hasEnd = route.hasEnd();
        final List<RouteSchedule.StopSchedule> stopSchedules = new ArrayList<>(stopCount);
        double currentTimeSeconds = startTimeSeconds;
        double totalDrivingSeconds = 0.0;
        double totalServiceSeconds = 0.0;
        double totalWaitingSeconds = 0.0;

        for (int i = 0; i < stopCount; i++) {
            final Stop stop = stops.get(i);
            final boolean isStart = hasStart && i == 0;
            final boolean isEnd = hasEnd && i == stopCount - 1;
            final boolean isDeliveryStop = !isStart && !isEnd;

            final double drivingFromPrevious = i > 0 ? legDurationsSeconds.get(i - 1) : 0.0;
            if (i > 0) {
                currentTimeSeconds += drivingFromPrevious;
                totalDrivingSeconds += drivingFromPrevious;
            }
            final double arrivalSeconds = currentTimeSeconds;

            double waitingSeconds = 0.0;
            double serviceStartSeconds = arrivalSeconds;
            RouteSchedule.TimeWindowStatus timeWindowStatus = RouteSchedule.TimeWindowStatus.NONE;

            if (isDeliveryStop && stop.hasTimeWindow()) {
                final Integer earliestMinute = stop.earliestArrivalMinuteOfDay();
                final Integer latestMinute = stop.latestArrivalMinuteOfDay();
                final Double earliestSeconds = earliestMinute != null ? earliestMinute * 60.0 : null;
                final Double latestSeconds = latestMinute != null ? latestMinute * 60.0 : null;

                if (earliestSeconds != null && arrivalSeconds < earliestSeconds - TIME_EPSILON_SECONDS) {
                    waitingSeconds = earliestSeconds - arrivalSeconds;
                    serviceStartSeconds = earliestSeconds;
                    timeWindowStatus = RouteSchedule.TimeWindowStatus.WAITING;
                } else if (latestSeconds != null && arrivalSeconds > latestSeconds + TIME_EPSILON_SECONDS) {
                    timeWindowStatus = RouteSchedule.TimeWindowStatus.MISSED;
                } else {
                    timeWindowStatus = RouteSchedule.TimeWindowStatus.ON_TIME;
                }
            }

            final int serviceDurationSeconds =
                    isDeliveryStop
                            ? stop.effectiveServiceDurationSeconds(safeDefaultServiceDuration)
                            : 0;
            final double departureSeconds = serviceStartSeconds + serviceDurationSeconds;
            final Double drivingToNext = i < requiredLegCount ? legDurationsSeconds.get(i) : null;

            totalWaitingSeconds += waitingSeconds;
            totalServiceSeconds += serviceDurationSeconds;
            currentTimeSeconds = departureSeconds;

            stopSchedules.add(new RouteSchedule.StopSchedule(
                    i,
                    arrivalSeconds,
                    waitingSeconds,
                    serviceStartSeconds,
                    serviceDurationSeconds,
                    departureSeconds,
                    drivingFromPrevious,
                    drivingToNext,
                    timeWindowStatus,
                    stop.deliveryStatus()));
        }

        return new RouteSchedule(
                startTimeSeconds,
                currentTimeSeconds,
                totalDrivingSeconds,
                totalServiceSeconds,
                totalWaitingSeconds,
                stopSchedules);
    }

    static int clampSecondsOfDay(final int secondsOfDay) {
        if (secondsOfDay < 0) {
            return 0;
        }
        return Math.min(secondsOfDay, SECONDS_PER_DAY - 1);
    }
}
