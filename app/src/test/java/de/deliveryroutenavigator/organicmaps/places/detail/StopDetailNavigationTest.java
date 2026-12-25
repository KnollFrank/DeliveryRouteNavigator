package de.deliveryroutenavigator.organicmaps.places.detail;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StopDetailNavigationTest {

    @Test
    public void adjacentIndices_singleStopOrEmptyRoute_hasNoNeighbors() {
        assertFalse(StopDetailNavigation.hasPreviousStop(0, 0));
        assertFalse(StopDetailNavigation.hasNextStop(0, 0));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.previousStopIndex(0, 1));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.nextStopIndex(0, 1));
    }

    @Test
    public void adjacentIndices_firstMiddleAndLastStop_resolvesCorrectly() {
        assertFalse(StopDetailNavigation.hasPreviousStop(0, 3));
        assertTrue(StopDetailNavigation.hasNextStop(0, 3));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.previousStopIndex(0, 3));
        assertEquals(1, StopDetailNavigation.nextStopIndex(0, 3));

        assertTrue(StopDetailNavigation.hasPreviousStop(1, 3));
        assertTrue(StopDetailNavigation.hasNextStop(1, 3));
        assertEquals(0, StopDetailNavigation.previousStopIndex(1, 3));
        assertEquals(2, StopDetailNavigation.nextStopIndex(1, 3));

        assertTrue(StopDetailNavigation.hasPreviousStop(2, 3));
        assertFalse(StopDetailNavigation.hasNextStop(2, 3));
        assertEquals(1, StopDetailNavigation.previousStopIndex(2, 3));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.nextStopIndex(2, 3));
    }

    @Test
    public void adjacentIndices_outOfBoundsIndex_returnsNoStop() {
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.previousStopIndex(-1, 3));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.nextStopIndex(-1, 3));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.previousStopIndex(3, 3));
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.nextStopIndex(3, 3));
    }

    @Test
    public void clampStopIndex_clampsToValidRangeOrReturnsNoStop() {
        assertEquals(StopDetailNavigation.NO_STOP_INDEX, StopDetailNavigation.clampStopIndex(0, 0));
        assertEquals(0, StopDetailNavigation.clampStopIndex(-2, 3));
        assertEquals(1, StopDetailNavigation.clampStopIndex(1, 3));
        assertEquals(2, StopDetailNavigation.clampStopIndex(5, 3));
    }
}
