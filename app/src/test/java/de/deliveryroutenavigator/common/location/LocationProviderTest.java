package de.deliveryroutenavigator.common.location;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LocationProviderTest {

    private static final long MAX_AGE_MS = LocationProvider.MAX_FRESH_LOCATION_AGE_MS;

    @Test
    public void isFresh_nullLocation_returnsFalse() {
        assertFalse(LocationProvider.isFresh(null));
    }

    @Test
    public void isLocationAgeFresh_usesElapsedRealtimeNanosWhenAvailable() {
        final long nowNanos = 100_000_000_000L; // 100s
        final long nowWall = 1_700_000_000_000L;

        assertTrue(LocationProvider.isLocationAgeFresh(
                nowNanos, 0L, nowNanos, nowWall, MAX_AGE_MS));
        assertTrue(LocationProvider.isLocationAgeFresh(
                nowNanos - 5_000_000_000L, 0L, nowNanos, nowWall, MAX_AGE_MS));
        assertTrue(LocationProvider.isLocationAgeFresh(
                nowNanos - MAX_AGE_MS * 1_000_000L, 0L, nowNanos, nowWall, MAX_AGE_MS));

        assertFalse(LocationProvider.isLocationAgeFresh(
                nowNanos - (MAX_AGE_MS + 1L) * 1_000_000L, nowWall, nowNanos, nowWall, MAX_AGE_MS));
        assertFalse(LocationProvider.isLocationAgeFresh(
                nowNanos - 60_000_000_000L, nowWall, nowNanos, nowWall, MAX_AGE_MS));
    }

    @Test
    public void isLocationAgeFresh_fallsBackToWallClockWhenElapsedNanosMissing() {
        final long nowNanos = 100_000_000_000L;
        final long nowWall = 1_700_000_000_000L;

        assertTrue(LocationProvider.isLocationAgeFresh(
                0L, nowWall - 10_000L, nowNanos, nowWall, MAX_AGE_MS));
        assertTrue(LocationProvider.isLocationAgeFresh(
                0L, nowWall - MAX_AGE_MS, nowNanos, nowWall, MAX_AGE_MS));

        assertFalse(LocationProvider.isLocationAgeFresh(
                0L, nowWall - MAX_AGE_MS - 1L, nowNanos, nowWall, MAX_AGE_MS));
    }

    @Test
    public void isLocationAgeFresh_missingOrFutureTimestampsOrNegativeMaxAge_returnsFalse() {
        final long nowNanos = 100_000_000_000L;
        final long nowWall = 1_700_000_000_000L;

        assertFalse(LocationProvider.isLocationAgeFresh(0L, 0L, nowNanos, nowWall, MAX_AGE_MS));
        assertFalse(LocationProvider.isLocationAgeFresh(
                nowNanos + 1_000_000_000L, nowWall + 1_000L, nowNanos, nowWall, MAX_AGE_MS));
        assertFalse(LocationProvider.isLocationAgeFresh(
                nowNanos, nowWall, nowNanos, nowWall, -1L));
    }
}
