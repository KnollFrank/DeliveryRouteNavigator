package de.deliveryroutenavigator.organicmaps.places.overview;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteOptimizer;
import de.deliveryroutenavigator.organicmaps.routing.Stop;

public class RouteOptimizationStopLabelFormatterTest {

    @Test
    public void format_formatsStartDeliveryStopsAndEndWithTitles() {
        final Route route = new Route(
                stop("Hauptstraße 1", ""),
                List.of(stop("Bahnhofstraße 5", ""), stop("Marktplatz 3", "")),
                stop("Werkstraße 8", ""));

        assertEquals("Start · Hauptstraße 1", format(route, 0));
        assertEquals("Stopp A · Bahnhofstraße 5", format(route, 1));
        assertEquals("Stopp B · Marktplatz 3", format(route, 2));
        assertEquals("Ziel · Werkstraße 8", format(route, 3));
    }

    @Test
    public void format_withoutStart_numbersFirstStopAsStoppA() {
        final Route route = new Route(
                null,
                List.of(stop("Bahnhofstraße 5", ""), stop("Marktplatz 3", "")),
                stop("Werkstraße 8", ""));

        assertEquals("Stopp A · Bahnhofstraße 5", format(route, 0));
        assertEquals("Stopp B · Marktplatz 3", format(route, 1));
        assertEquals("Ziel · Werkstraße 8", format(route, 2));
    }

    @Test
    public void format_fallsBackToAddressWhenTitleIsBlank() {
        final Route route = new Route(
                stop("   ", "Musterweg 10, Tübingen"),
                List.of(stop("", ""), stop("Stopp B", "")),
                null);

        assertEquals("Start · Musterweg 10, Tübingen", format(route, 0));
        assertEquals("Stopp A", format(route, 1));
        assertEquals("Stopp B", format(route, 2));
    }

    @Test
    public void format_avoidsDuplicateRoleWhenTitleMatchesRoleLabel() {
        final Route route = new Route(
                stop("start", ""),
                List.of(stop("A", ""), stop("B", "")),
                stop("ZIEL", ""));

        assertEquals("Start", format(route, 0));
        assertEquals("Ziel", format(route, 3));
    }

    @Test
    public void format_formatsCurrentLocationSentinelIndex() {
        final Route route = new Route(
                stop("Depot", ""),
                List.of(stop("A", ""), stop("B", "")),
                null);

        assertEquals("Aktueller Standort", format(route, RouteOptimizer.CURRENT_LOCATION_STOP_INDEX));
    }

    @Test
    public void format_returnsNullForOutOfBoundsIndex() {
        final Route route = new Route(
                stop("Depot", ""),
                List.of(stop("A", ""), stop("B", "")),
                null);

        assertNull(format(route, -1));
        assertNull(format(route, 3));
    }

    private static String format(final Route route, final int stopIndex) {
        return RouteOptimizationStopLabelFormatter.format(
                route,
                stopIndex,
                "Start",
                "Aktueller Standort",
                "Ziel",
                letter -> "Stopp " + letter,
                (role, name) -> role + " · " + name);
    }

    private static Stop stop(final String title, final String address) {
        return new Stop(
                new MapObject(
                        MapObject.SEARCH,
                        title,
                        "",
                        "",
                        address,
                        48.477,
                        8.934,
                        "",
                        null,
                        MapObject.OPENING_MODE_PREVIEW,
                        "",
                        "",
                        RoadWarningMarkType.UNKNOWN.ordinal(),
                        new String[0]));
    }
}
