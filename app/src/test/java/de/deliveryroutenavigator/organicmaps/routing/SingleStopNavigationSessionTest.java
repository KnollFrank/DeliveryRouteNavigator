package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class SingleStopNavigationSessionTest {

    @Test
    public void phaseTransitions_reportExpectedFlags() {
        final Stop stop = new Stop(createTestMapObject("Stop A", 48.477, 8.934));

        final SingleStopNavigationSession awaitingLocation =
                SingleStopNavigationSession.awaitingLocation(1, stop, false);
        assertTrue(awaitingLocation.isPreparing());
        assertFalse(awaitingLocation.isAwaitingBuild());
        assertFalse(awaitingLocation.isNavigating());
        assertFalse(awaitingLocation.simulated());

        final SingleStopNavigationSession awaitingBuild =
                SingleStopNavigationSession.awaitingBuild(1, stop, true);
        assertTrue(awaitingBuild.isPreparing());
        assertTrue(awaitingBuild.isAwaitingBuild());
        assertFalse(awaitingBuild.isNavigating());
        assertTrue(awaitingBuild.simulated());

        final SingleStopNavigationSession navigating = awaitingBuild.asNavigating();
        assertFalse(navigating.isPreparing());
        assertFalse(navigating.isAwaitingBuild());
        assertTrue(navigating.isNavigating());
        assertTrue(navigating.simulated());
        assertEquals(1, navigating.stopIndex());
        assertEquals(stop, navigating.stop());
    }

    @Test
    public void resolveStopIndex_returnsOriginalIndexWhenStopStillAtSamePosition() {
        final Stop start = new Stop(createTestMapObject("Start", 48.470, 8.930));
        final Stop stopA = new Stop(createTestMapObject("Stop A", 48.477, 8.934));
        final Stop stopB = new Stop(createTestMapObject("Stop B", 48.485, 8.940));
        final Route route = new Route(List.of(start, stopA, stopB));

        final SingleStopNavigationSession session =
                SingleStopNavigationSession.awaitingBuild(1, stopA, false);

        assertEquals(1, session.resolveStopIndex(route));
    }

    @Test
    public void resolveStopIndex_tracksStopWhenRouteWasReordered() {
        final Stop start = new Stop(createTestMapObject("Start", 48.470, 8.930));
        final Stop stopA = new Stop(createTestMapObject("Stop A", 48.477, 8.934));
        final Stop stopB = new Stop(createTestMapObject("Stop B", 48.485, 8.940));
        final Route reorderedRoute = new Route(List.of(start, stopB, stopA));

        final SingleStopNavigationSession session =
                SingleStopNavigationSession.awaitingBuild(1, stopA, false);

        assertEquals(2, session.resolveStopIndex(reorderedRoute));
    }

    @Test
    public void resolveStopIndex_fallsBackToOriginalIndexWhenRouteMissingOrStopRemoved() {
        final Stop start = new Stop(createTestMapObject("Start", 48.470, 8.930));
        final Stop stopA = new Stop(createTestMapObject("Stop A", 48.477, 8.934));
        final Stop stopB = new Stop(createTestMapObject("Stop B", 48.485, 8.940));
        final Route routeWithoutA = new Route(List.of(start, stopB));

        final SingleStopNavigationSession session =
                SingleStopNavigationSession.awaitingBuild(1, stopA, false);

        assertEquals(1, session.resolveStopIndex(null));
        assertEquals(1, session.resolveStopIndex(routeWithoutA));
    }

    @Test
    public void isConsideredDestination_matchesStopRoleInRoute() {
        final Stop start = new Stop(createTestMapObject("Start", 48.470, 8.930));
        final Stop stopA = new Stop(createTestMapObject("Stop A", 48.477, 8.934));
        final Stop stopB = new Stop(createTestMapObject("Stop B", 48.485, 8.940));
        final Stop stopC = new Stop(createTestMapObject("Stop C", 48.490, 8.950));
        final Route route = new Route(List.of(start, stopA, stopB, stopC));

        final SingleStopNavigationSession session =
                SingleStopNavigationSession.awaitingBuild(1, stopA, false);

        assertTrue(session.isConsideredDestination(0, route));
        assertFalse(session.isConsideredDestination(1, route));
        assertFalse(session.isConsideredDestination(2, route));
        assertTrue(session.isConsideredDestination(3, route));
        assertTrue(session.isConsideredDestination(1, null));
        assertTrue(session.isConsideredDestination(1, new Route(List.of())));
    }

    private static MapObject createTestMapObject(final String title, final double lat, final double lon) {
        return MapObject.createMapObject(MapObject.SEARCH, title, "", lat, lon);
    }
}
