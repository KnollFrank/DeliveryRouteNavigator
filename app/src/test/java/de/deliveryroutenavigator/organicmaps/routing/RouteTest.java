package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class RouteTest {

    @Test
    public void withoutStop_removesTargetStopWithoutMutatingOriginal() {
        final Stop start = new Stop(createTestMapObject("Start"));
        final Stop stopA = new Stop(createTestMapObject("Stop A"));
        final Stop stopB = new Stop(createTestMapObject("Stop B"));
        final Route route = new Route(List.of(start, stopA, stopB));

        final Route updated = route.withoutStop(1);

        assertEquals(List.of(start, stopB), updated.stops());
        assertEquals(List.of(start, stopA, stopB), route.stops());
    }

    @Test
    public void withoutStop_removingOnlyStopReturnsEmptyRoute() {
        final Route route = new Route(List.of(new Stop(createTestMapObject("Start"))));

        final Route updated = route.withoutStop(0);

        assertTrue(updated.stops().isEmpty());
    }

    @Test
    public void withoutStop_outOfBoundsIndexReturnsSameRoute() {
        final Route route = new Route(List.of(new Stop(createTestMapObject("Start"))));

        assertSame(route, route.withoutStop(-1));
        assertSame(route, route.withoutStop(1));
    }

    private static MapObject createTestMapObject(final String title) {
        return MapObject.createMapObject(MapObject.SEARCH, title, "", 48.477, 8.934);
    }
}
