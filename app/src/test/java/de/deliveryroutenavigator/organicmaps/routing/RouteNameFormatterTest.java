package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;

public class RouteNameFormatterTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    @Test
    public void displayName_usesTrimmedCustomNameWhenPresent() {
        final long millis = LocalDate.of(2026, 12, 29).atTime(10, 0).atZone(BERLIN).toInstant().toEpochMilli();
        assertEquals("Tour Nord", RouteNameFormatter.displayName("  Tour Nord  ", millis, Locale.GERMAN, BERLIN));
    }

    @Test
    public void displayName_fallsBackToFormattedDateWhenBlank() {
        final long millis = LocalDate.of(2026, 12, 29).atTime(10, 0).atZone(BERLIN).toInstant().toEpochMilli();
        final String expected = RouteNameFormatter.defaultRouteName(millis, Locale.GERMAN, BERLIN);
        assertFalse(expected.isBlank());
        assertEquals(expected, RouteNameFormatter.displayName("", millis, Locale.GERMAN, BERLIN));
        assertEquals(expected, RouteNameFormatter.displayName("   ", millis, Locale.GERMAN, BERLIN));
        assertEquals(expected, RouteNameFormatter.displayName(null, millis, Locale.GERMAN, BERLIN));
    }

    @Test
    public void isSameDay_distinguishesCalendarDaysInZone() {
        final long morning = LocalDate.of(2026, 12, 29).atTime(0, 5).atZone(BERLIN).toInstant().toEpochMilli();
        final long evening = LocalDate.of(2026, 12, 29).atTime(23, 55).atZone(BERLIN).toInstant().toEpochMilli();
        final long previousDay = LocalDate.of(2026, 12, 28).atTime(23, 55).atZone(BERLIN).toInstant().toEpochMilli();

        assertTrue(RouteNameFormatter.isSameDay(morning, evening, BERLIN));
        assertFalse(RouteNameFormatter.isSameDay(morning, previousDay, BERLIN));
    }
}
