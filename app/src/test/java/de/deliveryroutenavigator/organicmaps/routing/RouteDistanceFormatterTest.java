package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Locale;

import app.organicmaps.sdk.util.Distance;

public class RouteDistanceFormatterTest {

    @Test
    public void toKilometers_convertsKilometersDirectly() {
        final Distance distance = new Distance(12.4, "12.4", (byte) Distance.Units.Kilometers.ordinal());

        final Double km = RouteDistanceFormatter.toKilometers(distance);

        assertNotNull(km);
        assertEquals(12.4, km, 1e-6);
    }

    @Test
    public void toKilometers_convertsMetersToKilometers() {
        final Distance distance = new Distance(850.0, "850", (byte) Distance.Units.Meters.ordinal());

        final Double km = RouteDistanceFormatter.toKilometers(distance);

        assertNotNull(km);
        assertEquals(0.85, km, 1e-6);
    }

    @Test
    public void toKilometers_convertsMilesAndFeetToKilometers() {
        final Distance miles = new Distance(10.0, "10", (byte) Distance.Units.Miles.ordinal());
        final Distance feet = new Distance(1000.0, "1000", (byte) Distance.Units.Feet.ordinal());

        final Double milesKm = RouteDistanceFormatter.toKilometers(miles);
        final Double feetKm = RouteDistanceFormatter.toKilometers(feet);

        assertNotNull(milesKm);
        assertNotNull(feetKm);
        assertEquals(16.09344, milesKm, 1e-5);
        assertEquals(0.3048, feetKm, 1e-5);
    }

    @Test
    public void toKilometers_returnsNullForNullOrInvalidDistance() {
        assertNull(RouteDistanceFormatter.toKilometers(null));
        assertNull(RouteDistanceFormatter.toKilometers(
                new Distance(-1.0, "", (byte) Distance.Units.Meters.ordinal())));
        assertNull(RouteDistanceFormatter.toKilometers(
                new Distance(Double.NaN, "", (byte) Distance.Units.Kilometers.ordinal())));
        assertNull(RouteDistanceFormatter.toKilometers(
                new Distance(Double.POSITIVE_INFINITY, "", (byte) Distance.Units.Kilometers.ordinal())));
    }

    @Test
    public void formatKilometers_formatsOneDecimalPlaceUsingLocale() {
        assertEquals("12,4", RouteDistanceFormatter.formatKilometers(12.44, Locale.GERMANY));
        assertEquals("0,9", RouteDistanceFormatter.formatKilometers(0.85, Locale.GERMANY));
        assertEquals("0,0", RouteDistanceFormatter.formatKilometers(-5.0, Locale.GERMANY));
        assertEquals("12.4", RouteDistanceFormatter.formatKilometers(12.4, Locale.US));
    }
}
