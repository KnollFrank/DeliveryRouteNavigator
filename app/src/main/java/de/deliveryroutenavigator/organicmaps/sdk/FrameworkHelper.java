package de.deliveryroutenavigator.organicmaps.sdk;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.location.LatLon;

public class FrameworkHelper {

    private FrameworkHelper() {
    }

    public static void nativeSetViewportCenter(@NonNull final LatLon center, final int zoom) {
        Framework.nativeSetViewportCenter(center.lat(), center.lon(), zoom);
    }

    public static void nativeZoomToPoint(@NonNull final LatLon center, final int zoom, final boolean animate) {
        Framework.nativeZoomToPoint(center.lat(), center.lon(), zoom, animate);
    }

    public static void nativeStopLocationFollow() {
        Framework.nativeStopLocationFollow();
    }

    public static int nativeGetDrawScale() {
        return Framework.nativeGetDrawScale();
    }

    public static double nativeGetMapAngle() {
        return Framework.nativeGetMapAngle();
    }

    @Nullable
    public static double[] nativeGetScreenRectCenter() {
        return Framework.nativeGetScreenRectCenter();
    }

    public static void scaleMap(final double factor,
                                final double focusX,
                                final double focusY,
                                final boolean animate) {
        Map.onScale(factor, focusX, focusY, animate);
    }
}
