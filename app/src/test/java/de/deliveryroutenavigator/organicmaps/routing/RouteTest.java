package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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
        assertTrue(updated.isEmpty());
    }

    @Test
    public void withoutStop_outOfBoundsIndexReturnsSameRoute() {
        final Route route = new Route(List.of(new Stop(createTestMapObject("Start"))));

        assertSame(route, route.withoutStop(-1));
        assertSame(route, route.withoutStop(1));
    }

    @Test
    public void routeRoles_tracksStartDeliveryStopsAndEnd() {
        final Stop start = new Stop(createTestMapObject("Start"));
        final Stop stopA = new Stop(createTestMapObject("Stop A"));
        final Stop stopB = new Stop(createTestMapObject("Stop B"));
        final Stop end = new Stop(createTestMapObject("End"));

        final Route route = Route.empty()
                .withStart(start)
                .withAddedDeliveryStop(stopA)
                .withAddedDeliveryStop(stopB)
                .withEnd(end);

        assertTrue(route.hasStart());
        assertTrue(route.hasEnd());
        assertEquals(4, route.size());
        assertEquals(List.of(start, stopA, stopB, end), route.stops());
        assertEquals(List.of(stopA, stopB), route.deliveryStops());
        assertTrue(route.isStartIndex(0));
        assertFalse(route.isStartIndex(1));
        assertFalse(route.isEndIndex(2));
        assertTrue(route.isEndIndex(3));
        assertEquals(-1, route.deliveryStopIndexForRouteStopIndex(0));
        assertEquals(0, route.deliveryStopIndexForRouteStopIndex(1));
        assertEquals(1, route.deliveryStopIndexForRouteStopIndex(2));
        assertEquals(-1, route.deliveryStopIndexForRouteStopIndex(3));
    }

    @Test
    public void withoutStop_clearsStartOrEndWithoutAffectingOtherRoles() {
        final Stop start = new Stop(createTestMapObject("Start"));
        final Stop stopA = new Stop(createTestMapObject("Stop A"));
        final Stop end = new Stop(createTestMapObject("End"));
        final Route route = new Route(start, List.of(stopA), end);

        final Route withoutStart = route.withoutStop(0);
        assertFalse(withoutStart.hasStart());
        assertNull(withoutStart.start());
        assertTrue(withoutStart.hasEnd());
        assertEquals(List.of(stopA), withoutStart.deliveryStops());
        assertEquals(end, withoutStart.end());

        final Route withoutEnd = route.withoutStop(2);
        assertTrue(withoutEnd.hasStart());
        assertFalse(withoutEnd.hasEnd());
        assertNull(withoutEnd.end());
        assertEquals(start, withoutEnd.start());
        assertEquals(List.of(stopA), withoutEnd.deliveryStops());

        final Route withoutMiddle = route.withoutStop(1);
        assertEquals(start, withoutMiddle.start());
        assertTrue(withoutMiddle.deliveryStops().isEmpty());
        assertEquals(end, withoutMiddle.end());
    }

    @Test
    public void withStopDeliveryStatus_updatesStartDeliveryOrEnd() {
        final Stop start = new Stop(createTestMapObject("Start"));
        final Stop stopA = new Stop(createTestMapObject("Stop A"));
        final Stop end = new Stop(createTestMapObject("End"));
        final Route route = new Route(start, List.of(stopA), end);

        final Route updated = route
                .withStopDeliveryStatus(0, DeliveryStatus.DELIVERED)
                .withStopDeliveryStatus(1, DeliveryStatus.NOT_DELIVERED)
                .withStopDeliveryStatus(2, DeliveryStatus.DELIVERED);

        assertEquals(DeliveryStatus.DELIVERED, updated.start().deliveryStatus());
        assertEquals(DeliveryStatus.NOT_DELIVERED, updated.deliveryStops().get(0).deliveryStatus());
        assertEquals(DeliveryStatus.DELIVERED, updated.end().deliveryStatus());
    }

    @Test
    public void withStop_replacesStartDeliveryStopOrEndWithoutMutatingOriginal() {
        final Stop start = new Stop(createTestMapObject("Start"), DeliveryStatus.DELIVERED);
        final Stop stopA = new Stop(createTestMapObject("Stop A"), DeliveryStatus.NOT_DELIVERED);
        final Stop stopB = new Stop(createTestMapObject("Stop B"), DeliveryStatus.PENDING);
        final Stop end = new Stop(createTestMapObject("End"), DeliveryStatus.PENDING);
        final Route route = new Route(start, List.of(stopA, stopB), end);

        final MapObject newStartPlace = createTestMapObject("Neuer Start");
        final MapObject newStopAPlace = createTestMapObject("Neue Adresse A");
        final MapObject newEndPlace = createTestMapObject("Neues Ziel");

        final Route updated = route
                .withStop(0, start.withMapObject(newStartPlace))
                .withStop(1, stopA.withMapObject(newStopAPlace))
                .withStop(3, end.withMapObject(newEndPlace));

        assertEquals("Neuer Start", updated.start().mapObject().getTitle());
        assertEquals(DeliveryStatus.DELIVERED, updated.start().deliveryStatus());
        assertEquals("Neue Adresse A", updated.deliveryStops().get(0).mapObject().getTitle());
        assertEquals(DeliveryStatus.NOT_DELIVERED, updated.deliveryStops().get(0).deliveryStatus());
        assertEquals(stopB, updated.deliveryStops().get(1));
        assertEquals("Neues Ziel", updated.end().mapObject().getTitle());
        assertEquals(DeliveryStatus.PENDING, updated.end().deliveryStatus());

        assertEquals("Start", route.start().mapObject().getTitle());
        assertEquals("Stop A", route.deliveryStops().get(0).mapObject().getTitle());
        assertEquals("End", route.end().mapObject().getTitle());
    }

    @Test
    public void withStop_outOfBoundsIndexReturnsSameRoute() {
        final Route route = new Route(List.of(new Stop(createTestMapObject("Stop A"))));
        final Stop replacement = new Stop(createTestMapObject("Stop B"));

        assertSame(route, route.withStop(-1, replacement));
        assertSame(route, route.withStop(1, replacement));
    }

    @Test
    public void findNextNavigableStopIndex_returnsFirstOpenDeliveryStopThenEnd() {
        final Stop start = new Stop(MapObject.createMapObject(MapObject.MY_POSITION, "Start", "", 48.477, 8.934));
        final Stop stopA = new Stop(createTestMapObject("Stop A"));
        final Stop stopB = new Stop(createTestMapObject("Stop B"));
        final Stop end = new Stop(MapObject.createMapObject(MapObject.MY_POSITION, "Depot", "", 48.477, 8.934));
        final Route route = new Route(start, List.of(stopA, stopB), end);

        assertEquals(1, route.findNextNavigableStopIndex());

        final Route afterStopA = route.withStopDeliveryStatus(1, DeliveryStatus.DELIVERED);
        assertEquals(2, afterStopA.findNextNavigableStopIndex());

        final Route afterStopB = afterStopA.withStopDeliveryStatus(2, DeliveryStatus.NOT_DELIVERED);
        assertEquals(3, afterStopB.findNextNavigableStopIndex());

        final Route allDone = afterStopB.withStopDeliveryStatus(3, DeliveryStatus.DELIVERED);
        assertEquals(-1, allDone.findNextNavigableStopIndex());
    }

    @Test
    public void findNextNavigableStopIndex_worksWithoutStartAndReturnsNegativeWhenOnlyStart() {
        final Stop stopA = new Stop(createTestMapObject("Stop A"));
        final Route withoutStart = new Route(null, List.of(stopA), null);
        assertEquals(0, withoutStart.findNextNavigableStopIndex());

        final Stop startOnly = new Stop(createTestMapObject("Start"));
        final Route onlyStart = new Route(startOnly, List.of(), null);
        assertEquals(-1, onlyStart.findNextNavigableStopIndex());
        assertEquals(-1, Route.empty().findNextNavigableStopIndex());
    }

    @Test
    public void withStopOrder_updatesDeliveryStopAndIgnoresStartEndOrOutOfBounds() {
        final Stop start = new Stop(createTestMapObject("Start"));
        final Stop stopA = new Stop(createTestMapObject("Stop A"), DeliveryStatus.DELIVERED);
        final Stop stopB = new Stop(createTestMapObject("Stop B"));
        final Stop end = new Stop(createTestMapObject("End"));
        final Route route = new Route(start, List.of(stopA, stopB), end);

        assertSame(route, route.withStopOrder(-1, StopOrder.FIRST));
        assertSame(route, route.withStopOrder(0, StopOrder.FIRST));
        assertSame(route, route.withStopOrder(3, StopOrder.LAST));
        assertSame(route, route.withStopOrder(4, StopOrder.LAST));

        final Route updated = route
                .withStopOrder(1, StopOrder.FIRST)
                .withStopOrder(2, StopOrder.LAST);

        assertEquals(StopOrder.AUTO, updated.start().stopOrder());
        assertEquals(StopOrder.FIRST, updated.deliveryStops().get(0).stopOrder());
        assertEquals(DeliveryStatus.DELIVERED, updated.deliveryStops().get(0).deliveryStatus());
        assertEquals(StopOrder.LAST, updated.deliveryStops().get(1).stopOrder());
        assertEquals(StopOrder.AUTO, updated.end().stopOrder());
        assertEquals(StopOrder.AUTO, route.deliveryStops().get(0).stopOrder());
    }

    private static MapObject createTestMapObject(final String title) {
        return MapObject.createMapObject(MapObject.SEARCH, title, "", 48.477, 8.934);
    }
}
