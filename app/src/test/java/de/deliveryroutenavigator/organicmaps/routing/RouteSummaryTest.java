package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import de.deliveryroutenavigator.organicmaps.routing.db.RouteEntity;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteStopEntity;
import de.deliveryroutenavigator.organicmaps.routing.db.RouteWithStops;

public class RouteSummaryTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    @Test
    public void from_computesProgressEndpointsAndSearchableTexts() {
        final RouteEntity entity = new RouteEntity(42L, "Tour Süd", 1_000L, 2_000L, true);
        final List<RouteStopEntity> stops = List.of(
                new RouteStopEntity(42L, 0, false, "Depot West", "", "Industriestr. 5", 48.50, 9.00, DeliveryStatus.PENDING, StopRole.START),
                new RouteStopEntity(42L, 1, false, "Bäckerei Müller", "", "Hauptstr. 12", 48.51, 9.01, DeliveryStatus.DELIVERED, StopRole.STOP),
                new RouteStopEntity(42L, 2, false, "Café Berg", "", "Bergweg 8", 48.52, 9.02, DeliveryStatus.NOT_DELIVERED, StopRole.STOP),
                new RouteStopEntity(42L, 3, false, "Apotheke", "", "Marktplatz 3", 48.53, 9.03, DeliveryStatus.PENDING, StopRole.STOP),
                new RouteStopEntity(42L, 4, false, "Zentrallager", "", "Ringstr. 1", 48.54, 9.04, DeliveryStatus.PENDING, StopRole.END));

        final RouteSummary summary = RouteSummary.from(new RouteWithStops(entity, stops));

        assertEquals(42L, summary.id());
        assertEquals("Tour Süd", summary.name());
        assertTrue(summary.isActive());
        assertTrue(summary.hasStart());
        assertTrue(summary.hasEnd());
        assertEquals("Depot West", summary.startTitle());
        assertEquals("Zentrallager", summary.endTitle());
        assertEquals(3, summary.deliveryStopCount());
        assertEquals(1, summary.deliveredCount());
        assertEquals(1, summary.notDeliveredCount());
        assertEquals(1, summary.pendingCount());
        assertEquals(33, summary.progressPercent());
        assertTrue(summary.hasOpenStops());
        assertFalse(summary.isCompleted());
        assertFalse(summary.isEmpty());

        assertTrue(summary.matchesQuery("süd", Locale.GERMAN, UTC));
        assertTrue(summary.matchesQuery("hauptstr", Locale.GERMAN, UTC));
        assertTrue(summary.matchesQuery("bäckerei", Locale.GERMAN, UTC));
        assertFalse(summary.matchesQuery("nord", Locale.GERMAN, UTC));
    }

    @Test
    public void from_emptyAndCompletedStates() {
        final RouteSummary empty = RouteSummary.from(
                new RouteWithStops(new RouteEntity(1L, "Leer", 1_000L, 1_000L, false), List.of()));
        assertTrue(empty.isEmpty());
        assertFalse(empty.hasOpenStops());
        assertFalse(empty.isCompleted());
        assertEquals(0, empty.progressPercent());

        final RouteSummary completed = RouteSummary.from(
                new RouteWithStops(
                        new RouteEntity(2L, "Fertig", 1_000L, 1_000L, false),
                        List.of(
                                new RouteStopEntity(2L, 0, false, "Stop 1", "", "Addr 1", 48.50, 9.00, DeliveryStatus.DELIVERED, StopRole.STOP),
                                new RouteStopEntity(2L, 1, false, "Stop 2", "", "Addr 2", 48.51, 9.01, DeliveryStatus.DELIVERED, StopRole.STOP))));
        assertTrue(completed.isCompleted());
        assertFalse(completed.hasOpenStops());
        assertEquals(100, completed.progressPercent());
    }
}
