package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Calendar;
import java.util.Locale;

/**
 * Pure formatting and time-of-day conversion helpers for time windows, stop durations, and ETAs.
 */
public final class TimeWindowFormatter {

    public static final int MINUTES_PER_DAY = 24 * 60;

    private TimeWindowFormatter() {
    }

    public static int currentSecondsOfDay() {
        final Calendar now = Calendar.getInstance();
        return now.get(Calendar.HOUR_OF_DAY) * 3600
                + now.get(Calendar.MINUTE) * 60
                + now.get(Calendar.SECOND);
    }

    public static int currentMinuteOfDay() {
        final Calendar now = Calendar.getInstance();
        return now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
    }

    public static int hourOf(final int minuteOfDay) {
        final int normalized = Math.floorMod(minuteOfDay, MINUTES_PER_DAY);
        return normalized / 60;
    }

    public static int minuteOf(final int minuteOfDay) {
        final int normalized = Math.floorMod(minuteOfDay, MINUTES_PER_DAY);
        return normalized % 60;
    }

    public static int toMinuteOfDay(final int hour, final int minute) {
        return hour * 60 + minute;
    }

    @NonNull
    public static String formatMinuteOfDay(final int minuteOfDay, final boolean is24Hour) {
        final int dayOffset = Math.floorDiv(minuteOfDay, MINUTES_PER_DAY);
        final int normalized = Math.floorMod(minuteOfDay, MINUTES_PER_DAY);
        final int hour = normalized / 60;
        final int minute = normalized % 60;

        final String formattedTime;
        if (is24Hour) {
            formattedTime = String.format(Locale.US, "%02d:%02d", hour, minute);
        } else {
            final String suffix = hour < 12 ? "AM" : "PM";
            final int displayHour = hour % 12 == 0 ? 12 : hour % 12;
            formattedTime = String.format(Locale.US, "%d:%02d %s", displayHour, minute, suffix);
        }
        return dayOffset > 0 ? formattedTime + " (+" + dayOffset + "d)" : formattedTime;
    }

    @NonNull
    public static String formatTimeOfDaySeconds(final double secondsOfDay, final boolean is24Hour) {
        final int roundedMinutes = (int) Math.round(Math.max(0.0, secondsOfDay) / 60.0);
        return formatMinuteOfDay(roundedMinutes, is24Hour);
    }

    /**
     * Formats an ETA arrival timestamp. If {@code latestMinuteOfDay} was missed by even a few
     * seconds, rounds up so the rendered clock minute is strictly after {@code latestMinuteOfDay}
     * and never visually contradicts a missed time-window warning.
     */
    @NonNull
    public static String formatArrivalSeconds(final double arrivalSeconds,
                                              @Nullable final Integer latestMinuteOfDay,
                                              final boolean is24Hour) {
        final double clamped = Math.max(0.0, arrivalSeconds);
        int displayMinute = (int) Math.round(clamped / 60.0);
        if (latestMinuteOfDay != null
                && clamped > latestMinuteOfDay * 60.0 + RouteScheduleCalculator.TIME_EPSILON_SECONDS) {
            displayMinute = Math.max(displayMinute, latestMinuteOfDay + 1);
        }
        return formatMinuteOfDay(displayMinute, is24Hour);
    }

    @NonNull
    public static String formatTimeWindow(@Nullable final Integer earliestMinuteOfDay,
                                          @Nullable final Integer latestMinuteOfDay,
                                          final boolean is24Hour,
                                          @NonNull final String fromPrefix,
                                          @NonNull final String untilPrefix) {
        if (earliestMinuteOfDay != null && latestMinuteOfDay != null) {
            return formatMinuteOfDay(earliestMinuteOfDay, is24Hour)
                    + "\u2013"
                    + formatMinuteOfDay(latestMinuteOfDay, is24Hour);
        }
        if (earliestMinuteOfDay != null) {
            return fromPrefix + " " + formatMinuteOfDay(earliestMinuteOfDay, is24Hour);
        }
        if (latestMinuteOfDay != null) {
            return untilPrefix + " " + formatMinuteOfDay(latestMinuteOfDay, is24Hour);
        }
        return "";
    }

    /**
     * Formats a stop service duration cleanly (e.g. {@code "0 s"}, {@code "30 s"}, {@code "2 min"},
     * {@code "1 min 30 s"}).
     */
    @NonNull
    public static String formatStopDuration(final int durationSeconds,
                                            @NonNull final String minuteUnit,
                                            @NonNull final String secondUnit) {
        final int safeSeconds = Math.max(0, durationSeconds);
        if (safeSeconds == 0) {
            return "0 " + secondUnit;
        }
        final int minutes = safeSeconds / 60;
        final int remainderSeconds = safeSeconds % 60;
        if (minutes == 0) {
            return remainderSeconds + " " + secondUnit;
        }
        if (remainderSeconds == 0) {
            return minutes + " " + minuteUnit;
        }
        return minutes + " " + minuteUnit + " " + remainderSeconds + " " + secondUnit;
    }

    /**
     * Formats driving, waiting, or total route durations compactly in hours and minutes
     * (e.g. {@code "< 1 min"}, {@code "12 min"}, {@code "1 h 25 min"}).
     */
    @NonNull
    public static String formatCompactDuration(final double durationSeconds,
                                               @NonNull final String hourUnit,
                                               @NonNull final String minuteUnit) {
        final double safeSeconds = Double.isFinite(durationSeconds) ? Math.max(0.0, durationSeconds) : 0.0;
        if (safeSeconds <= 0.0) {
            return "0 " + minuteUnit;
        }
        if (safeSeconds < 60.0) {
            return "< 1 " + minuteUnit;
        }
        final int totalMinutes = (int) Math.round(safeSeconds / 60.0);
        final int hours = totalMinutes / 60;
        final int minutes = totalMinutes % 60;
        if (hours == 0) {
            return minutes + " " + minuteUnit;
        }
        if (minutes == 0) {
            return hours + " " + hourUnit;
        }
        return hours + " " + hourUnit + " " + minutes + " " + minuteUnit;
    }
}
