package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.Optional;

import app.organicmaps.sdk.location.LatLon;

public class ZoomHelperTest {

    @Test
    public void calculateCameraTarget_emptyPoints_returnsEmpty() {
        assertTrue(ZoomHelper.calculateCameraTarget(List.of(), null).isEmpty());
    }

    @Test
    public void calculateCameraTarget_singlePointWithoutViewport_centersAtSingleStopZoom() {
        final LatLon point = new LatLon(52.5200, 13.4050);

        final Optional<ZoomHelper.CameraTarget> target =
                ZoomHelper.calculateCameraTarget(List.of(point), null);

        assertTrue(target.isPresent());
        assertEquals(ZoomHelper.SINGLE_STOP_ZOOM, target.orElseThrow().zoom());
        assertEquals(point.lat(), target.orElseThrow().center().lat(), 1e-6);
        assertEquals(point.lon(), target.orElseThrow().center().lon(), 1e-6);
    }

    @Test
    public void calculateCameraTarget_singlePointWithBottomSheetViewport_shiftsCenterSouth() {
        final LatLon point = new LatLon(52.5200, 13.4050);
        // 1080x2400 screen (density 3.0), bottom sheet covers bottom half (visible top..bottom = 288..1056).
        final ZoomHelper.Viewport halfSheetViewport =
                new ZoomHelper.Viewport(1080, 2400, 108, 288, 972, 1056, 3.0f);

        final ZoomHelper.CameraTarget target =
                ZoomHelper.calculateCameraTarget(List.of(point), halfSheetViewport).orElseThrow();

        assertEquals(ZoomHelper.SINGLE_STOP_ZOOM, target.zoom());
        assertEquals(point.lon(), target.center().lon(), 1e-6);
        assertTrue(
                "Target center latitude must be south of stop so stop renders in the upper visible map area",
                target.center().lat() < point.lat());

        final double mercatorPerPx =
                360.0 / (256.0 * Math.pow(2.0, target.zoom()) * halfSheetViewport.density());
        final double screenX =
                halfSheetViewport.mapWidthPx() / 2.0
                        + (point.lon() - target.center().lon()) / mercatorPerPx;
        final double screenY =
                halfSheetViewport.mapHeightPx() / 2.0
                        - (ZoomHelper.latToMercatorY(point.lat())
                        - ZoomHelper.latToMercatorY(target.center().lat())) / mercatorPerPx;
        assertEquals(
                (halfSheetViewport.visibleLeftPx() + halfSheetViewport.visibleRightPx()) / 2.0,
                screenX,
                1e-3);
        assertEquals(
                (halfSheetViewport.visibleTopPx() + halfSheetViewport.visibleBottomPx()) / 2.0,
                screenY,
                1e-3);
    }

    @Test
    public void calculateCameraTarget_multipleStops_allStopsFitInsideVisibleViewport() {
        final List<LatLon> stops = List.of(
                new LatLon(52.5000, 13.3500),
                new LatLon(52.5350, 13.4100),
                new LatLon(52.5150, 13.4650));
        final ZoomHelper.Viewport viewport =
                new ZoomHelper.Viewport(1080, 2400, 108, 288, 972, 1056, 3.0f);

        final ZoomHelper.CameraTarget target =
                ZoomHelper.calculateCameraTarget(stops, viewport).orElseThrow();

        final double mercatorPerPx = 360.0 / (256.0 * Math.pow(2.0, target.zoom()) * viewport.density());
        final double targetCenterY = ZoomHelper.latToMercatorY(target.center().lat());
        final double mapCenterX = viewport.mapWidthPx() / 2.0;
        final double mapCenterY = viewport.mapHeightPx() / 2.0;

        for (final LatLon stop : stops) {
            final double screenX = mapCenterX + (stop.lon() - target.center().lon()) / mercatorPerPx;
            final double screenY = mapCenterY - (ZoomHelper.latToMercatorY(stop.lat()) - targetCenterY) / mercatorPerPx;
            assertTrue("Stop screenX out of left bound: " + screenX, screenX >= viewport.visibleLeftPx() - 1e-3);
            assertTrue("Stop screenX out of right bound: " + screenX, screenX <= viewport.visibleRightPx() + 1e-3);
            assertTrue("Stop screenY out of top bound: " + screenY, screenY >= viewport.visibleTopPx() - 1e-3);
            assertTrue("Stop screenY out of bottom bound: " + screenY, screenY <= viewport.visibleBottomPx() + 1e-3);
        }
    }

    @Test
    public void calculateCameraTarget_smallerVisibleHeight_zoomsOutAsNeeded() {
        final List<LatLon> stops = List.of(
                new LatLon(52.4900, 13.4000),
                new LatLon(52.5300, 13.4000));
        final ZoomHelper.Viewport collapsedSheet =
                new ZoomHelper.Viewport(1080, 2400, 108, 288, 972, 1800, 3.0f);
        final ZoomHelper.Viewport halfExpandedSheet =
                new ZoomHelper.Viewport(1080, 2400, 108, 288, 972, 1056, 3.0f);

        final ZoomHelper.CameraTarget collapsedTarget =
                ZoomHelper.calculateCameraTarget(stops, collapsedSheet).orElseThrow();
        final ZoomHelper.CameraTarget halfTarget =
                ZoomHelper.calculateCameraTarget(stops, halfExpandedSheet).orElseThrow();

        assertTrue(halfTarget.zoom() <= collapsedTarget.zoom());
        assertTrue(halfTarget.center().lat() < collapsedTarget.center().lat());
    }

    @Test
    public void calculateCameraTarget_veryWideRoute_clampsToMinZoom() {
        final List<LatLon> stops = List.of(
                new LatLon(-40.0, -150.0),
                new LatLon(60.0, 150.0));

        final ZoomHelper.CameraTarget target =
                ZoomHelper.calculateCameraTarget(stops, null).orElseThrow();

        assertEquals(ZoomHelper.MIN_ZOOM, target.zoom());
    }

    @Test
    public void mercatorRoundTrip_preservesLatitude() {
        final double[] latitudes = {-60.0, -33.8688, 0.0, 48.1351, 52.5200, 70.0};
        for (final double lat : latitudes) {
            final double y = ZoomHelper.latToMercatorY(lat);
            assertEquals(lat, ZoomHelper.mercatorYToLat(y), 1e-9);
        }
    }
}
