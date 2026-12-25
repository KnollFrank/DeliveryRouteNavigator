package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.MapPin;
import app.organicmaps.sdk.bookmarks.data.MapObject;

public class RoutesTest {

    private static final int PENDING_COLOR = 0xFF1E88E5;
    private static final int DELIVERED_COLOR = 0xFF2E7D32;
    private static final int NOT_DELIVERED_COLOR = 0xFFC62828;

    @Test
    public void buildCustomPins_mapsStartLetteredStopsWithStatusColorsAndFinish() {
        final Stop start = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Depot", "", 48.477, 8.934));
        final Stop stopA = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Alpha", "", 48.480, 8.940),
                DeliveryStatus.DELIVERED);
        final Stop stopB = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Beta", "", 48.485, 8.945),
                DeliveryStatus.PENDING);
        final Stop stopC = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Gamma", "", 48.490, 8.950),
                DeliveryStatus.NOT_DELIVERED);
        final Stop end = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Depot", "", 48.477, 8.934));
        final Route route = new Route(start, List.of(stopA, stopB, stopC), end);

        final List<MapPin> pins =
                Routes.buildCustomPins(route, PENDING_COLOR, DELIVERED_COLOR, NOT_DELIVERED_COLOR);

        assertEquals(5, pins.size());

        assertEquals(MapPin.STYLE_START, pins.get(0).getStyle());
        assertEquals("Depot", pins.get(0).getTitle());

        assertEquals(MapPin.STYLE_CIRCLE, pins.get(1).getStyle());
        assertEquals("A", pins.get(1).getBadgeText());
        assertEquals(DELIVERED_COLOR, pins.get(1).getFillColorArgb());

        assertEquals(MapPin.STYLE_CIRCLE, pins.get(2).getStyle());
        assertEquals("B", pins.get(2).getBadgeText());
        assertEquals(PENDING_COLOR, pins.get(2).getFillColorArgb());

        assertEquals(MapPin.STYLE_CIRCLE, pins.get(3).getStyle());
        assertEquals("C", pins.get(3).getBadgeText());
        assertEquals(NOT_DELIVERED_COLOR, pins.get(3).getFillColorArgb());

        assertEquals(MapPin.STYLE_FINISH, pins.get(4).getStyle());
        assertEquals("Depot", pins.get(4).getTitle());

        final List<Stop> stops = route.stops();
        assertEquals(stops.size(), pins.size());
        for (int i = 0; i < stops.size(); i++) {
            assertEquals(stops.get(i).mapObject().getTitle(), pins.get(i).getTitle());
            assertEquals(stops.get(i).mapObject().getLat(), pins.get(i).getLat(), 1e-6);
            assertEquals(stops.get(i).mapObject().getLon(), pins.get(i).getLon(), 1e-6);
        }
    }

    @Test
    public void buildCustomPins_indicesMatchRouteStopsWithoutStartOrEnd() {
        final Stop stopA = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Alpha", "", 48.480, 8.940));
        final Stop stopB = new Stop(MapObject.createMapObject(MapObject.SEARCH, "Beta", "", 48.485, 8.945));
        final Route route = new Route(null, List.of(stopA, stopB), null);

        final List<MapPin> pins =
                Routes.buildCustomPins(route, PENDING_COLOR, DELIVERED_COLOR, NOT_DELIVERED_COLOR);
        final List<Stop> stops = route.stops();

        assertEquals(stops.size(), pins.size());
        for (int i = 0; i < stops.size(); i++) {
            assertEquals(stops.get(i).mapObject().getTitle(), pins.get(i).getTitle());
            assertEquals(stops.get(i).mapObject().getLat(), pins.get(i).getLat(), 1e-6);
            assertEquals(stops.get(i).mapObject().getLon(), pins.get(i).getLon(), 1e-6);
        }
    }
}
