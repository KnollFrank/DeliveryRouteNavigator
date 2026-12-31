package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
        final ZoomHelper.CameraTarget cameraTarget = target.orElseThrow();
        assertEquals(ZoomHelper.SINGLE_STOP_ZOOM, cameraTarget.zoom());
        assertEquals(ZoomHelper.SINGLE_STOP_ZOOM, cameraTarget.exactZoom(), 1e-9);
        assertEquals(1.0, cameraTarget.scaleFactor(), 1e-9);
        assertFalse(cameraTarget.requiresFractionalScale());
        assertEquals(point.lat(), cameraTarget.center().lat(), 1e-6);
        assertEquals(point.lon(), cameraTarget.center().lon(), 1e-6);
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
        assertFalse(target.requiresFractionalScale());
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
    public void calculateCameraTarget_multipleStops_fillsVisibleViewportExactlyAfterFractionalScale() {
        final List<LatLon> stops = List.of(
                new LatLon(52.5000, 13.3500),
                new LatLon(52.5350, 13.4100),
                new LatLon(52.5150, 13.4650));
        final ZoomHelper.Viewport viewport =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1800, 3.0f);

        final ZoomHelper.CameraTarget target =
                ZoomHelper.calculateCameraTarget(stops, viewport).orElseThrow();

        assertTrue(target.scaleFactor() >= Math.sqrt(0.5) - 1e-9);
        assertTrue(target.scaleFactor() <= Math.sqrt(2.0) + 1e-9);
        assertEquals(
                (viewport.visibleLeftPx() + viewport.visibleRightPx()) / 2.0,
                target.focusXPx(),
                1e-6);
        assertEquals(
                (viewport.visibleTopPx() + viewport.visibleBottomPx()) / 2.0,
                target.focusYPx(),
                1e-6);

        // Step 1: screen after nativeZoomToPoint(target.center(), target.zoom(), false).
        final double baseMercatorPerPx =
                360.0 / (256.0 * Math.pow(2.0, target.zoom()) * viewport.density());
        final double mapCenterX = viewport.mapWidthPx() / 2.0;
        final double mapCenterY = viewport.mapHeightPx() / 2.0;
        final double baseCenterX = target.center().lon();
        final double baseCenterY = ZoomHelper.latToMercatorY(target.center().lat());

        // Step 2: Map.onScale(scaleFactor, focusXPx, focusYPx) pins anchor under focus point and divides scale by factor.
        final double anchorX = baseCenterX + (target.focusXPx() - mapCenterX) * baseMercatorPerPx;
        final double anchorY = baseCenterY - (target.focusYPx() - mapCenterY) * baseMercatorPerPx;
        final double finalMercatorPerPx = baseMercatorPerPx / target.scaleFactor();

        double minScreenX = Double.POSITIVE_INFINITY;
        double maxScreenX = Double.NEGATIVE_INFINITY;
        double minScreenY = Double.POSITIVE_INFINITY;
        double maxScreenY = Double.NEGATIVE_INFINITY;

        for (final LatLon stop : stops) {
            final double screenX = target.focusXPx() + (stop.lon() - anchorX) / finalMercatorPerPx;
            final double screenY =
                    target.focusYPx() - (ZoomHelper.latToMercatorY(stop.lat()) - anchorY) / finalMercatorPerPx;
            assertTrue("Stop screenX out of left bound: " + screenX, screenX >= viewport.visibleLeftPx() - 1e-3);
            assertTrue("Stop screenX out of right bound: " + screenX, screenX <= viewport.visibleRightPx() + 1e-3);
            assertTrue("Stop screenY out of top bound: " + screenY, screenY >= viewport.visibleTopPx() - 1e-3);
            assertTrue("Stop screenY out of bottom bound: " + screenY, screenY <= viewport.visibleBottomPx() + 1e-3);
            minScreenX = Math.min(minScreenX, screenX);
            maxScreenX = Math.max(maxScreenX, screenX);
            minScreenY = Math.min(minScreenY, screenY);
            maxScreenY = Math.max(maxScreenY, screenY);
        }

        final double visibleWidth = viewport.visibleRightPx() - viewport.visibleLeftPx();
        final double visibleHeight = viewport.visibleBottomPx() - viewport.visibleTopPx();
        final double widthFill = (maxScreenX - minScreenX) / visibleWidth;
        final double heightFill = (maxScreenY - minScreenY) / visibleHeight;
        assertEquals(
                "Limiting axis should fill 100% of the visible viewport",
                1.0,
                Math.max(widthFill, heightFill),
                1e-4);
        assertEquals(
                target.focusXPx(),
                (minScreenX + maxScreenX) / 2.0,
                1e-3);
        assertEquals(
                target.focusYPx(),
                (minScreenY + maxScreenY) / 2.0,
                1e-3);
    }

    @Test
    public void calculateCameraTarget_shortRoute_zoomsCloserThanZoom16() {
        final List<LatLon> stops = List.of(
                new LatLon(52.5200, 13.4050),
                new LatLon(52.5210, 13.4068));
        final ZoomHelper.Viewport viewport =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1800, 3.0f);

        final ZoomHelper.CameraTarget target =
                ZoomHelper.calculateCameraTarget(stops, viewport).orElseThrow();

        assertTrue("Short route should zoom closer than zoom 16, was " + target.exactZoom(), target.exactZoom() > 16.5);
        assertTrue(target.exactZoom() <= ZoomHelper.MAX_ZOOM);
    }

    @Test
    public void calculateCameraTarget_smallerVisibleHeight_zoomsOutAsNeeded() {
        final List<LatLon> stops = List.of(
                new LatLon(52.4900, 13.4000),
                new LatLon(52.5300, 13.4000));
        final ZoomHelper.Viewport collapsedSheet =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1800, 3.0f);
        final ZoomHelper.Viewport halfExpandedSheet =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1056, 3.0f);

        final ZoomHelper.CameraTarget collapsedTarget =
                ZoomHelper.calculateCameraTarget(stops, collapsedSheet).orElseThrow();
        final ZoomHelper.CameraTarget halfTarget =
                ZoomHelper.calculateCameraTarget(stops, halfExpandedSheet).orElseThrow();

        assertTrue(halfTarget.exactZoom() < collapsedTarget.exactZoom());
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
        assertFalse(target.requiresFractionalScale());
    }

    @Test
    public void combinePoints_includesLegPolylinesSoRouteCurveFitsViewport() {
        final List<LatLon> stops = List.of(
                new LatLon(52.5000, 13.4000),
                new LatLon(52.5000, 13.4200));
        final LatLon detourVertex = new LatLon(52.5250, 13.4100);
        final List<List<LatLon>> polylines = List.of(List.of(stops.get(0), detourVertex, stops.get(1)));
        final ZoomHelper.Viewport viewport =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1800, 3.0f);

        final ZoomHelper.CameraTarget stopsOnly =
                ZoomHelper.calculateCameraTarget(stops, viewport).orElseThrow();
        final ZoomHelper.CameraTarget withPolylines =
                ZoomHelper.calculateCameraTarget(ZoomHelper.combinePoints(stops, polylines), viewport).orElseThrow();

        assertTrue(
                "Including a wide polyline curve should zoom out enough to keep the curve visible",
                withPolylines.exactZoom() < stopsOnly.exactZoom());
    }

    @Test
    public void isCenterClose_respectsPixelToleranceAndAntimeridianWrap() {
        final double mercatorPerPx = 0.0001;
        final LatLon target = new LatLon(52.5200, 13.4050);

        assertTrue(ZoomHelper.isCenterClose(52.5200, 13.4051, target, mercatorPerPx));
        assertFalse(ZoomHelper.isCenterClose(52.5200, 13.4060, target, mercatorPerPx));

        final LatLon nearDateLine = new LatLon(10.0, 179.99995);
        assertTrue(ZoomHelper.isCenterClose(10.0, -179.99995, nearDateLine, mercatorPerPx));
    }

    @Test
    public void mercatorRoundTrip_preservesLatitude() {
        final double[] latitudes = {-60.0, -33.8688, 0.0, 48.1351, 52.5200, 70.0};
        for (final double lat : latitudes) {
            final double y = ZoomHelper.latToMercatorY(lat);
            assertEquals(lat, ZoomHelper.mercatorYToLat(y), 1e-9);
        }
    }

    @Test
    public void calculateCameraTarget_rotatedMap_fillsVisibleViewportExactlyAfterFractionalScale() {
        final List<LatLon> stops = List.of(
                new LatLon(52.5000, 13.3500),
                new LatLon(52.5350, 13.4100),
                new LatLon(52.5150, 13.4650),
                new LatLon(52.5450, 13.4400));
        // Asymmetric viewport (bottom sheet + wider left margin) to verify rotated center offset too.
        final ZoomHelper.Viewport viewport =
                new ZoomHelper.Viewport(1080, 2400, 120, 180, 1008, 1320, 3.0f);
        final double[] anglesDeg = {0.0, 30.0, 45.0, 90.0, 135.0, 180.0, -65.0, -135.0};

        for (final double angleDeg : anglesDeg) {
            final double angleRad = Math.toRadians(angleDeg);
            final ZoomHelper.CameraTarget target =
                    ZoomHelper.calculateCameraTarget(stops, viewport, angleRad).orElseThrow();

            // Simulate Organic Maps ScreenBase::UpdateDependentParameters + ApplyScale at m_Angle = angleRad.
            final double cosA = Math.cos(angleRad);
            final double sinA = Math.sin(angleRad);
            final double baseMercatorPerPx =
                    360.0 / (256.0 * Math.pow(2.0, target.zoom()) * viewport.density());
            final double mapCenterX = viewport.mapWidthPx() / 2.0;
            final double mapCenterY = viewport.mapHeightPx() / 2.0;
            final double baseOrgX = target.center().lon();
            final double baseOrgY = ZoomHelper.latToMercatorY(target.center().lat());

            // PtoG(focusX, focusY) before Map.onScale:
            final double dxFocus = target.focusXPx() - mapCenterX;
            final double dyFocus = target.focusYPx() - mapCenterY;
            final double anchorX = baseOrgX + baseMercatorPerPx * (dxFocus * cosA + dyFocus * sinA);
            final double anchorY = baseOrgY + baseMercatorPerPx * (dxFocus * sinA - dyFocus * cosA);
            final double finalMercatorPerPx = baseMercatorPerPx / target.scaleFactor();

            // After Map.onScale(scaleFactor, focusX, focusY), PtoG(focusX, focusY) remains (anchorX, anchorY).
            final double finalOrgX = anchorX - finalMercatorPerPx * (dxFocus * cosA + dyFocus * sinA);
            final double finalOrgY = anchorY - finalMercatorPerPx * (dxFocus * sinA - dyFocus * cosA);

            double minScreenX = Double.POSITIVE_INFINITY;
            double maxScreenX = Double.NEGATIVE_INFINITY;
            double minScreenY = Double.POSITIVE_INFINITY;
            double maxScreenY = Double.NEGATIVE_INFINITY;

            for (final LatLon stop : stops) {
                final double rx = stop.lon() - finalOrgX;
                final double ry = ZoomHelper.latToMercatorY(stop.lat()) - finalOrgY;
                // GtoP(x, y):
                final double screenX = mapCenterX + (rx * cosA + ry * sinA) / finalMercatorPerPx;
                final double screenY = mapCenterY + (rx * sinA - ry * cosA) / finalMercatorPerPx;
                assertTrue(
                        "angle=" + angleDeg + " screenX out of left bound: " + screenX,
                        screenX >= viewport.visibleLeftPx() - 1e-3);
                assertTrue(
                        "angle=" + angleDeg + " screenX out of right bound: " + screenX,
                        screenX <= viewport.visibleRightPx() + 1e-3);
                assertTrue(
                        "angle=" + angleDeg + " screenY out of top bound: " + screenY,
                        screenY >= viewport.visibleTopPx() - 1e-3);
                assertTrue(
                        "angle=" + angleDeg + " screenY out of bottom bound: " + screenY,
                        screenY <= viewport.visibleBottomPx() + 1e-3);
                minScreenX = Math.min(minScreenX, screenX);
                maxScreenX = Math.max(maxScreenX, screenX);
                minScreenY = Math.min(minScreenY, screenY);
                maxScreenY = Math.max(maxScreenY, screenY);
            }

            final double visibleWidth = viewport.visibleRightPx() - viewport.visibleLeftPx();
            final double visibleHeight = viewport.visibleBottomPx() - viewport.visibleTopPx();
            final double widthFill = (maxScreenX - minScreenX) / visibleWidth;
            final double heightFill = (maxScreenY - minScreenY) / visibleHeight;
            assertEquals(
                    "angle=" + angleDeg + ": limiting axis should fill 100% of visible viewport",
                    1.0,
                    Math.max(widthFill, heightFill),
                    1e-4);
            assertEquals(
                    "angle=" + angleDeg + ": rotated bbox center X should land on focusX",
                    target.focusXPx(),
                    (minScreenX + maxScreenX) / 2.0,
                    1e-3);
            assertEquals(
                    "angle=" + angleDeg + ": rotated bbox center Y should land on focusY",
                    target.focusYPx(),
                    (minScreenY + maxScreenY) / 2.0,
                    1e-3);
        }
    }

    @Test
    public void calculateCameraTarget_eastWestRouteRotated90Degrees_zoomsCloserOnPortraitViewport() {
        final List<LatLon> eastWestStops = List.of(
                new LatLon(52.5200, 13.3000),
                new LatLon(52.5200, 13.5000));
        // Tall portrait visible area: width = 936, height = 1620.
        final ZoomHelper.Viewport portraitViewport =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1800, 3.0f);

        final ZoomHelper.CameraTarget northUp =
                ZoomHelper.calculateCameraTarget(eastWestStops, portraitViewport, 0.0).orElseThrow();
        final ZoomHelper.CameraTarget rotated90 =
                ZoomHelper.calculateCameraTarget(eastWestStops, portraitViewport, Math.PI / 2.0).orElseThrow();

        final double expectedZoomDelta = Math.log(1620.0 / 936.0) / Math.log(2.0);
        assertEquals(expectedZoomDelta, rotated90.exactZoom() - northUp.exactZoom(), 1e-4);
    }

    @Test
    public void calculateCameraTarget_diagonalRouteRotated45Degrees_zoomsCloserThanNorthUpBbox() {
        // Line oriented at +45 degrees in Mercator space: screen-aligned when rotated by 45 degrees.
        final double centerLat = 52.5200;
        final double centerY = ZoomHelper.latToMercatorY(centerLat);
        final double halfDelta = 0.02;
        final List<LatLon> diagonalStops = List.of(
                new LatLon(ZoomHelper.mercatorYToLat(centerY - halfDelta), 13.4000 - halfDelta),
                new LatLon(ZoomHelper.mercatorYToLat(centerY + halfDelta), 13.4000 + halfDelta));
        // Portrait visible area: height (1620) > width (936).
        final ZoomHelper.Viewport portraitViewport =
                new ZoomHelper.Viewport(1080, 2400, 72, 180, 1008, 1800, 3.0f);

        final ZoomHelper.CameraTarget northUp =
                ZoomHelper.calculateCameraTarget(diagonalStops, portraitViewport, 0.0).orElseThrow();
        final ZoomHelper.CameraTarget alignedVertical =
                ZoomHelper.calculateCameraTarget(diagonalStops, portraitViewport, -Math.PI / 4.0).orElseThrow();

        assertTrue(
                "Aligning diagonal route along portrait height should zoom closer than North-up",
                alignedVertical.exactZoom() > northUp.exactZoom() + 0.25);
    }

    @Test
    public void calculateCameraTarget_singlePointRotated180Degrees_shiftsCenterNorthForBottomSheet() {
        final LatLon point = new LatLon(52.5200, 13.4050);
        final ZoomHelper.Viewport halfSheetViewport =
                new ZoomHelper.Viewport(1080, 2400, 108, 288, 972, 1056, 3.0f);

        final ZoomHelper.CameraTarget target =
                ZoomHelper.calculateCameraTarget(List.of(point), halfSheetViewport, Math.PI).orElseThrow();

        assertTrue(
                "When map is upside-down, camera center must shift north so stop renders above bottom sheet",
                target.center().lat() > point.lat());
        assertEquals(point.lon(), target.center().lon(), 1e-6);
    }
}
