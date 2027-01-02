package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TimeWindowFormatterTest {

    @Test
    public void formatMinuteOfDay_supports24Hour12HourAndNextDayRollover() {
        assertEquals("00:00", TimeWindowFormatter.formatMinuteOfDay(0, true));
        assertEquals("08:05", TimeWindowFormatter.formatMinuteOfDay(8 * 60 + 5, true));
        assertEquals("23:59", TimeWindowFormatter.formatMinuteOfDay(23 * 60 + 59, true));
        assertEquals("01:15 (+1d)", TimeWindowFormatter.formatMinuteOfDay(25 * 60 + 15, true));

        assertEquals("12:00 AM", TimeWindowFormatter.formatMinuteOfDay(0, false));
        assertEquals("8:05 AM", TimeWindowFormatter.formatMinuteOfDay(8 * 60 + 5, false));
        assertEquals("12:30 PM", TimeWindowFormatter.formatMinuteOfDay(12 * 60 + 30, false));
        assertEquals("2:45 PM", TimeWindowFormatter.formatMinuteOfDay(14 * 60 + 45, false));
        assertEquals("1:15 AM (+1d)", TimeWindowFormatter.formatMinuteOfDay(25 * 60 + 15, false));
    }

    @Test
    public void formatArrivalSeconds_roundsUpWhenDeadlineMissedBySeconds() {
        // Deadline 10:00 (600 min = 36000 s). Arriving at 10:00:10 (36010 s) would round to 10:00,
        // so formatArrivalSeconds must bump it to 10:01 to stay consistent with MISSED status.
        assertEquals("10:01", TimeWindowFormatter.formatArrivalSeconds(10 * 3600 + 10.0, 10 * 60, true));

        // Arriving right at 10:00:00 is on time -> stays 10:00
        assertEquals("10:00", TimeWindowFormatter.formatArrivalSeconds(10 * 3600.0, 10 * 60, true));

        // Without deadline, standard rounding applies
        assertEquals("10:00", TimeWindowFormatter.formatArrivalSeconds(10 * 3600 + 10.0, null, true));
    }

    @Test
    public void formatTimeWindow_handlesBothSingleAndEmptyBounds() {
        assertEquals(
                "09:00\u201311:30",
                TimeWindowFormatter.formatTimeWindow(9 * 60, 11 * 60 + 30, true, "ab", "bis"));
        assertEquals(
                "ab 09:00",
                TimeWindowFormatter.formatTimeWindow(9 * 60, null, true, "ab", "bis"));
        assertEquals(
                "bis 11:30",
                TimeWindowFormatter.formatTimeWindow(null, 11 * 60 + 30, true, "ab", "bis"));
        assertEquals(
                "",
                TimeWindowFormatter.formatTimeWindow(null, null, true, "ab", "bis"));
    }

    @Test
    public void formatStopDuration_formatsZeroSecondsMinutesAndMixed() {
        assertEquals("0 s", TimeWindowFormatter.formatStopDuration(0, "min", "s"));
        assertEquals("30 s", TimeWindowFormatter.formatStopDuration(30, "min", "s"));
        assertEquals("2 min", TimeWindowFormatter.formatStopDuration(120, "min", "s"));
        assertEquals("1 min 30 s", TimeWindowFormatter.formatStopDuration(90, "min", "s"));
    }

    @Test
    public void formatCompactDuration_formatsZeroSubMinuteMinutesAndHours() {
        assertEquals("0 min", TimeWindowFormatter.formatCompactDuration(0.0, "h", "min"));
        assertEquals("< 1 min", TimeWindowFormatter.formatCompactDuration(25.0, "h", "min"));
        assertEquals("12 min", TimeWindowFormatter.formatCompactDuration(12 * 60.0, "h", "min"));
        assertEquals("1 h", TimeWindowFormatter.formatCompactDuration(60 * 60.0, "h", "min"));
        assertEquals("1 h 25 min", TimeWindowFormatter.formatCompactDuration(85 * 60.0, "h", "min"));
    }
}
