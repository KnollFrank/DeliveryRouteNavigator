package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class StopArrivalEventTest {

    @Test
    public void fromComponents_formatsTitleAndSubtitle() {
        final StopArrivalEvent event = StopArrivalEvent.fromComponents(
                1,
                StopRole.STOP,
                "A",
                "Burgstraße 14",
                "",
                "72070 Tübingen, Deutschland",
                "Burgstraße 14, 72070 Tübingen, Deutschland",
                48.5216,
                9.0576,
                false);

        assertEquals(1, event.stopIndex());
        assertEquals(StopRole.STOP, event.stopRole());
        assertEquals("A", event.stopBadge());
        assertEquals("Burgstraße 14", event.title());
        assertEquals("72070 Tübingen, Deutschland", event.subtitle());
        assertFalse(event.isDestination());
    }

    @Test
    public void fromComponents_fallsBackToCoordinatesWhenBlank() {
        final StopArrivalEvent event = StopArrivalEvent.fromComponents(
                2,
                StopRole.END,
                null,
                " ",
                "",
                "",
                null,
                48.52163,
                9.05764,
                true);

        assertEquals(StopRole.END, event.stopRole());
        assertEquals("", event.stopBadge());
        assertEquals("48.52163, 9.05764", event.title());
        assertEquals("", event.subtitle());
        assertTrue(event.isDestination());
    }

    @Test
    public void fromStop_resolvesRoleAndLetterBadgeFromRoute() {
        final Stop start = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Depot", "", 48.50, 9.00));
        final Stop stopA = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Stopp Eins", "", 48.51, 9.01));
        final Stop stopB = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Stopp Zwei", "", 48.52, 9.02));
        final Stop end = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Ziel", "", 48.53, 9.03));
        final Route route = new Route(start, List.of(stopA, stopB), end);

        final StopArrivalEvent startEvent = StopArrivalEvent.fromStop(0, start, route, null, true);
        assertEquals(StopRole.START, startEvent.stopRole());
        assertEquals("", startEvent.stopBadge());

        final StopArrivalEvent stopAEvent = StopArrivalEvent.fromStop(1, stopA, route, null, false);
        assertEquals(StopRole.STOP, stopAEvent.stopRole());
        assertEquals("A", stopAEvent.stopBadge());

        final StopArrivalEvent stopBEvent = StopArrivalEvent.fromStop(2, stopB, route, null, false);
        assertEquals(StopRole.STOP, stopBEvent.stopRole());
        assertEquals("B", stopBEvent.stopBadge());

        final StopArrivalEvent endEvent = StopArrivalEvent.fromStop(3, end, route, null, true);
        assertEquals(StopRole.END, endEvent.stopRole());
        assertEquals("", endEvent.stopBadge());
    }
}
