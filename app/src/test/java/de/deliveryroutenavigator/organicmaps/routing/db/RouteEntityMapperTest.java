package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

public class RouteEntityMapperTest {

    @Test
    public void roundTrip_preservesAllStopFieldsRolesOrderAndDeliveryStatuses() {
        final MapObject start =
                MapObject.createMapObject(MapObject.MY_POSITION, "Mein Standort", "", 48.477123, 8.934456);
        final MapObject stopA =
                new MapObject(
                        MapObject.SEARCH,
                        "Bäckerei Müller",
                        "",
                        "Bäckerei",
                        "Hauptstraße 12, 72070 Tübingen",
                        48.521636,
                        9.057645,
                        "",
                        null,
                        MapObject.OPENING_MODE_PREVIEW,
                        "",
                        "",
                        RoadWarningMarkType.UNKNOWN.ordinal(),
                        new String[0]);
        final MapObject end =
                new MapObject(
                        MapObject.SEARCH,
                        "Schloßstraße 3",
                        "",
                        "Wohnhaus",
                        "Tübingen, Baden-Württemberg",
                        48.5192,
                        9.0521,
                        "",
                        null,
                        MapObject.OPENING_MODE_PREVIEW,
                        "",
                        "",
                        RoadWarningMarkType.UNKNOWN.ordinal(),
                        new String[0]);

        final Route original =
                new Route(
                        new Stop(start, DeliveryStatus.PENDING),
                        List.of(new Stop(stopA, DeliveryStatus.DELIVERED)),
                        new Stop(end, DeliveryStatus.NOT_DELIVERED));

        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(original, 42L);
        assertEquals(3, entities.size());
        assertEquals(42L, entities.get(0).routeId);
        assertEquals(0, entities.get(0).position);
        assertEquals(StopRole.START, entities.get(0).stopRole);
        assertEquals(1, entities.get(1).position);
        assertEquals(StopRole.STOP, entities.get(1).stopRole);
        assertEquals(2, entities.get(2).position);
        assertEquals(StopRole.END, entities.get(2).stopRole);

        final Route restored = RouteEntityMapper.toRoute(entities);

        assertEquals(original, restored);
        assertTrue(restored.hasStart());
        assertTrue(restored.hasEnd());
        assertTrue(restored.start().mapObject().isMyPosition());
        assertFalse(restored.deliveryStops().get(0).mapObject().isMyPosition());
        assertEquals("Hauptstraße 12, 72070 Tübingen", restored.deliveryStops().get(0).mapObject().getAddress());
        assertEquals(DeliveryStatus.DELIVERED, restored.deliveryStops().get(0).deliveryStatus());
        assertEquals(DeliveryStatus.NOT_DELIVERED, restored.end().deliveryStatus());
    }

    @Test
    public void roundTrip_preservesRouteWithoutStartOrEnd() {
        final Stop stopA = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Stop A", "", 48.52, 9.05),
                DeliveryStatus.PENDING,
                StopOrder.FIRST);
        final Stop stopB = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Stop B", "", 48.53, 9.06),
                DeliveryStatus.PENDING,
                StopOrder.LAST);
        final Route original = new Route(null, List.of(stopA, stopB), null);

        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(original, 7L);
        assertEquals(StopOrder.FIRST, entities.get(0).stopOrder);
        assertEquals(StopOrder.LAST, entities.get(1).stopOrder);
        final Route restored = RouteEntityMapper.toRoute(entities);

        assertEquals(original, restored);
        assertNull(restored.start());
        assertNull(restored.end());
        assertEquals(2, restored.deliveryStops().size());
        assertEquals(StopOrder.FIRST, restored.deliveryStops().get(0).stopOrder());
        assertEquals(StopOrder.LAST, restored.deliveryStops().get(1).stopOrder());
    }

    @Test
    public void toRoute_sortsEntitiesByPosition() {
        final RouteStopEntity second =
                new RouteStopEntity(1L, 1, false, "Stop B", "", "Addr B", 48.52, 9.05, DeliveryStatus.DELIVERED, StopRole.STOP);
        final RouteStopEntity first =
                new RouteStopEntity(1L, 0, true, "Start", "", "", 48.50, 9.00, DeliveryStatus.PENDING, StopRole.START);

        final Route restored = RouteEntityMapper.toRoute(List.of(second, first));

        assertEquals(2, restored.stops().size());
        assertTrue(restored.hasStart());
        assertFalse(restored.hasEnd());
        assertEquals("Start", restored.start().mapObject().getTitle());
        assertEquals("Stop B", restored.deliveryStops().get(0).mapObject().getTitle());
    }

    @Test
    public void toRoute_nullOrEmptyReturnsEmptyRoute() {
        assertTrue(RouteEntityMapper.toRoute(null).stops().isEmpty());
        assertTrue(RouteEntityMapper.toRoute(List.of()).stops().isEmpty());
    }

    @Test
    public void roundTrip_preservesPlannedStartTimeWindowsAndServiceDurations() {
        final Stop start = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Depot", "", 48.50, 9.00));
        final Stop stopA = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Stop A", "", 48.51, 9.01),
                DeliveryStatus.PENDING,
                StopOrder.FIRST,
                8 * 60 + 30,
                10 * 60,
                300);
        final Stop stopB = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Stop B", "", 48.52, 9.02),
                DeliveryStatus.PENDING,
                StopOrder.AUTO,
                null,
                12 * 60 + 15,
                0);
        final Route original = new Route(start, List.of(stopA, stopB), null, 7 * 60 + 45);

        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(original, 99L);
        assertEquals(Integer.valueOf(8 * 60 + 30), entities.get(1).earliestArrivalMinuteOfDay);
        assertEquals(Integer.valueOf(10 * 60), entities.get(1).latestArrivalMinuteOfDay);
        assertEquals(Integer.valueOf(300), entities.get(1).serviceDurationSeconds);
        assertNull(entities.get(2).earliestArrivalMinuteOfDay);
        assertEquals(Integer.valueOf(12 * 60 + 15), entities.get(2).latestArrivalMinuteOfDay);
        assertEquals(Integer.valueOf(0), entities.get(2).serviceDurationSeconds);

        final Route restored = RouteEntityMapper.toRoute(entities, original.plannedStartMinuteOfDay());
        assertEquals(original, restored);
        assertEquals(Integer.valueOf(7 * 60 + 45), restored.plannedStartMinuteOfDay());
    }

    @Test
    public void toRoute_sanitizesInvalidTimeWindowAndDurationValuesFromDatabase() {
        final RouteStopEntity corrupted = new RouteStopEntity(
                1L,
                0,
                false,
                "Stop Corrupt",
                "",
                "Addr",
                48.52,
                9.05,
                DeliveryStatus.PENDING,
                StopRole.STOP,
                StopOrder.AUTO,
                14 * 60,  // earliest > latest -> latest clamped to earliest
                10 * 60,
                -20);     // negative service duration -> sanitized to null

        final Route restored = RouteEntityMapper.toRoute(List.of(corrupted), 9999);
        assertNull(restored.plannedStartMinuteOfDay());
        final Stop stop = restored.deliveryStops().get(0);
        assertEquals(Integer.valueOf(14 * 60), stop.earliestArrivalMinuteOfDay());
        assertEquals(Integer.valueOf(14 * 60), stop.latestArrivalMinuteOfDay());
        assertNull(stop.serviceDurationSeconds());
    }
}
