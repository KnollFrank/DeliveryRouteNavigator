package de.deliveryroutenavigator.organicmaps.routing;

import android.util.Range;

import java.util.List;
import java.util.function.Function;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LatLon;
import de.deliveryroutenavigator.organicmaps.sdk.FrameworkHelper;

public class ZoomHelper {

    public static void zoomToFitRoute(final Route route) {
        zoomToFitStops(getMapObjects(route));
    }

    public static void zoomToFitStop(final Stop stop) {
        FrameworkHelper.nativeSetViewportCenter(
                new LatLon(stop.mapObject().getLat(), stop.mapObject().getLon()),
                15);
    }

    private static List<MapObject> getMapObjects(final Route route) {
        return route
                .stops()
                .stream()
                .map(Stop::mapObject)
                .toList();
    }

    private static void zoomToFitStops(final List<MapObject> stops) {
        if (stops.isEmpty()) {
            return;
        }
        final MinMax minMax = getMinMax(stops);
        FrameworkHelper.nativeSetViewportCenter(
                minMax.getCenter(),
                getZoom(getMaxSpan(minMax)));
    }

    private record MinMax(LatLon min, LatLon max) {

        public LatLon getCenter() {
            return new LatLon(
                    getCenter(min.lat(), max.lat()),
                    getCenter(min.lon(), max.lon()));
        }

        private static double getCenter(final double x, final double y) {
            return (x + y) / 2.0;
        }
    }

    private static MinMax getMinMax(final List<MapObject> stops) {
        final List<LatLon> latLons = getLatLons(stops);
        final Range<Double> latRange = getRange(map(latLons, LatLon::lat));
        final Range<Double> lonRange = getRange(map(latLons, LatLon::lon));
        return new MinMax(
                new LatLon(latRange.getLower(), lonRange.getLower()),
                new LatLon(latRange.getUpper(), lonRange.getUpper()));
    }

    private static List<LatLon> getLatLons(final List<MapObject> stops) {
        return stops
                .stream()
                .map(stop -> new LatLon(stop.getLat(), stop.getLon()))
                .toList();
    }

    private static List<Double> map(final List<LatLon> latLons,
                                    final Function<LatLon, Double> mapper) {
        return latLons.stream().map(mapper).toList();
    }

    private static Range<Double> getRange(final List<Double> doubles) {
        return Range.create(
                doubles.stream().min(Double::compareTo).orElseThrow(),
                doubles.stream().max(Double::compareTo).orElseThrow());
    }

    private static int getZoom(final double latOrLonSpan) {
        if (latOrLonSpan > 10.0) {
            return 5;
        } else if (latOrLonSpan > 5.0) {
            return 6;
        } else if (latOrLonSpan > 2.0) {
            return 7;
        } else if (latOrLonSpan > 1.0) {
            return 8;
        } else if (latOrLonSpan > 0.5) {
            return 9;
        } else if (latOrLonSpan > 0.2) {
            return 10;
        } else if (latOrLonSpan > 0.1) {
            return 11;
        } else if (latOrLonSpan > 0.05) {
            return 12;
        } else if (latOrLonSpan > 0.02) {
            return 13;
        } else if (latOrLonSpan > 0.01) {
            return 14;
        } else if (latOrLonSpan > 0.005) {
            return 15;
        } else {
            return 16;
        }
    }

    private static double getMaxSpan(final MinMax minMax) {
        return Math.max(
                minMax.max().lat() - minMax.min().lat(),
                minMax.max().lon() - minMax.min().lon());
    }
}
