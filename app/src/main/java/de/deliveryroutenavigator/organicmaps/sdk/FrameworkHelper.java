package de.deliveryroutenavigator.organicmaps.sdk;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.location.LatLon;

public class FrameworkHelper {

    private FrameworkHelper() {
    }

    public static void nativeSetViewportCenter(final LatLon center, final int zoom) {
        Framework.nativeSetViewportCenter(center.lat(), center.lon(), zoom);
    }

    public static void nativeStopLocationFollow() {
        Framework.nativeStopLocationFollow();
    }
}
