package de.deliveryroutenavigator.organicmaps.routing;

import java.util.List;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.bookmarks.data.MapObject;

public class ZoomHelper {

    // FK-TODO: refactor
    public static void zoomToFitAllStops(final List<MapObject> stops) {
        if (stops.isEmpty()) {
            return;
        }

        if (stops.size() == 1) {
            MapObject stop = stops.get(0);
            Framework.nativeSetViewportCenter(stop.getLat(), stop.getLon(), 15);
            return;
        }

        // 1. Bounding Box (Min/Max Koordinaten) ermitteln
        double minLat = Double.MAX_VALUE;
        double maxLat = -Double.MAX_VALUE;
        double minLon = Double.MAX_VALUE;
        double maxLon = -Double.MAX_VALUE;

        for (MapObject stop : stops) {
            minLat = Math.min(minLat, stop.getLat());
            maxLat = Math.max(maxLat, stop.getLat());
            minLon = Math.min(minLon, stop.getLon());
            maxLon = Math.max(maxLon, stop.getLon());
        }

        // 2. Mittelpunkt berechnen
        double centerLat = (minLat + maxLat) / 2.0;
        double centerLon = (minLon + maxLon) / 2.0;

        // 3. Ausdehnung (Span) berechnen
        double latSpan = maxLat - minLat;
        double lonSpan = maxLon - minLon;
        double maxSpan = Math.max(latSpan, lonSpan);

        // 4. Dynamischen Zoom-Level basierend auf der Spanne ermitteln
        int zoom = 15;
        if (maxSpan > 10.0) zoom = 5;
        else if (maxSpan > 5.0) zoom = 6;
        else if (maxSpan > 2.0) zoom = 7;
        else if (maxSpan > 1.0) zoom = 8;
        else if (maxSpan > 0.5) zoom = 9;
        else if (maxSpan > 0.2) zoom = 10;
        else if (maxSpan > 0.1) zoom = 11;
        else if (maxSpan > 0.05) zoom = 12;
        else if (maxSpan > 0.02) zoom = 13;
        else if (maxSpan > 0.01) zoom = 14;
        else if (maxSpan > 0.005) zoom = 15;
        else zoom = 16;

        // 5. Karte zentrieren und zoomen
        Framework.nativeSetViewportCenter(centerLat, centerLon, zoom);
    }

    public static void zoomToFitStop(final MapObject stop) {
        Framework.nativeSetViewportCenter(
                stop.getLat(),
                stop.getLon(),
                15);
    }
}
