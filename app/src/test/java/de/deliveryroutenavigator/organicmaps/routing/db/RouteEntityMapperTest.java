package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Stop;

public class RouteEntityMapperTest {

    @Test
    public void roundTrip_preservesAllStopFieldsOrderAndDeliveryStatuses() {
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
        final MapObject stopB =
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
                        List.of(
                                new Stop(start, DeliveryStatus.PENDING),
                                new Stop(stopA, DeliveryStatus.DELIVERED),
                                new Stop(stopB, DeliveryStatus.NOT_DELIVERED)));

        final List<RouteStopEntity> entities = RouteEntityMapper.toEntities(original, 42L);
        assertEquals(3, entities.size());
        assertEquals(42L, entities.get(0).routeId);
        assertEquals(0, entities.get(0).position);
        assertEquals(1, entities.get(1).position);
        assertEquals(2, entities.get(2).position);

        final Route restored = RouteEntityMapper.toRoute(entities);

        assertEquals(original, restored);
        assertTrue(restored.stops().get(0).mapObject().isMyPosition());
        assertFalse(restored.stops().get(1).mapObject().isMyPosition());
        assertEquals("Hauptstraße 12, 72070 Tübingen", restored.stops().get(1).mapObject().getAddress());
        assertEquals(DeliveryStatus.DELIVERED, restored.stops().get(1).deliveryStatus());
        assertEquals(DeliveryStatus.NOT_DELIVERED, restored.stops().get(2).deliveryStatus());
    }

    @Test
    public void toRoute_sortsEntitiesByPosition() {
        final RouteStopEntity second =
                new RouteStopEntity(1L, 1, false, "Stop B", "", "Addr B", 48.52, 9.05, DeliveryStatus.DELIVERED);
        final RouteStopEntity first =
                new RouteStopEntity(1L, 0, true, "Start", "", "", 48.50, 9.00, DeliveryStatus.PENDING);

        final Route restored = RouteEntityMapper.toRoute(List.of(second, first));

        assertEquals(2, restored.stops().size());
        assertEquals("Start", restored.stops().get(0).mapObject().getTitle());
        assertEquals("Stop B", restored.stops().get(1).mapObject().getTitle());
    }

    @Test
    public void toRoute_nullOrEmptyReturnsEmptyRoute() {
        assertTrue(RouteEntityMapper.toRoute(null).stops().isEmpty());
        assertTrue(RouteEntityMapper.toRoute(List.of()).stops().isEmpty());
    }
}
