package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Optional;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LatLon;
import de.deliveryroutenavigator.organicmaps.sdk.FrameworkHelper;

public class ZoomHelper {

    static final int MIN_ZOOM = 2;
    static final int MAX_ZOOM = 16;
    static final int SINGLE_STOP_ZOOM = 16;

    private static final double MAX_MERCATOR_LAT = 85.051129;
    private static final double MERCATOR_RANGE_X = 360.0;
    private static final double MERCATOR_MAX_ABS = 180.0;
    private static final double BASE_TILE_SIZE_DP = 256.0;
    private static final double MIN_VISUAL_SCALE = 1.35;
    private static final double MAX_VISUAL_SCALE = 4.0;
    private static final Viewport DEFAULT_VIEWPORT = new Viewport(720, 960, 64, 96, 656, 864, 2.0f);

    public record Viewport(
            int mapWidthPx,
            int mapHeightPx,
            int visibleLeftPx,
            int visibleTopPx,
            int visibleRightPx,
            int visibleBottomPx,
            float density) {

        public boolean isValid() {
            return mapWidthPx > 0
                    && mapHeightPx > 0
                    && density > 0.0f
                    && visibleRightPx > visibleLeftPx
                    && visibleBottomPx > visibleTopPx;
        }
    }

    public record CameraTarget(@NonNull LatLon center, int zoom) {
    }

    public static void zoomToFitRoute(@NonNull final Route route) {
        zoomToFitRoute(route, null);
    }

    public static void zoomToFitRoute(@NonNull final Route route, @Nullable final Viewport viewport) {
        zoomToFitStops(getMapObjects(route), viewport);
    }

    public static void zoomToFitStop(@NonNull final Stop stop) {
        zoomToFitStop(stop, null);
    }

    public static void zoomToFitStop(@NonNull final Stop stop, @Nullable final Viewport viewport) {
        zoomToFitStops(List.of(stop.mapObject()), viewport);
    }

    private static List<MapObject> getMapObjects(final Route route) {
        return route
                .stops()
                .stream()
                .map(Stop::mapObject)
                .toList();
    }

    private static void zoomToFitStops(final List<MapObject> stops, @Nullable final Viewport viewport) {
        ZoomHelper
                .calculateCameraTarget(getLatLons(stops), viewport)
                .ifPresent(target -> {
                    FrameworkHelper.nativeStopLocationFollow();
                    FrameworkHelper.nativeSetViewportCenter(target.center(), target.zoom());
                });
    }

    static Optional<CameraTarget> calculateCameraTarget(@NonNull final List<LatLon> points,
                                                        @Nullable final Viewport viewport) {
        if (points.isEmpty()) {
            return Optional.empty();
        }
        final DoubleSummaryStatistics xStats = new DoubleSummaryStatistics();
        final DoubleSummaryStatistics yStats = new DoubleSummaryStatistics();
        for (final LatLon point : points) {
            xStats.accept(clamp(point.lon(), -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS));
            yStats.accept(latToMercatorY(point.lat()));
        }

        final double spanX = xStats.getMax() - xStats.getMin();
        final double spanY = yStats.getMax() - yStats.getMin();
        final double centerX = (xStats.getMin() + xStats.getMax()) / 2.0;
        final double centerY = (yStats.getMin() + yStats.getMax()) / 2.0;

        final boolean hasActualViewport = viewport != null && viewport.isValid();
        final Viewport effectiveViewport = hasActualViewport ? viewport : DEFAULT_VIEWPORT;
        final double visualScale = clamp(effectiveViewport.density(), MIN_VISUAL_SCALE, MAX_VISUAL_SCALE);
        final double visibleWidthVisualPx =
                (effectiveViewport.visibleRightPx() - effectiveViewport.visibleLeftPx()) / visualScale;
        final double visibleHeightVisualPx =
                (effectiveViewport.visibleBottomPx() - effectiveViewport.visibleTopPx()) / visualScale;

        final int zoom;
        if (spanX <= 0.0 && spanY <= 0.0) {
            zoom = SINGLE_STOP_ZOOM;
        } else {
            final double requiredMercatorPerVisualPx = Math.max(
                    spanX / visibleWidthVisualPx,
                    spanY / visibleHeightVisualPx);
            final double exactZoom =
                    Math.log(MERCATOR_RANGE_X / (BASE_TILE_SIZE_DP * requiredMercatorPerVisualPx)) / Math.log(2.0);
            zoom = (int) clamp(Math.floor(exactZoom), MIN_ZOOM, MAX_ZOOM);
        }

        final double targetX;
        final double targetY;
        if (hasActualViewport) {
            final double mercatorPerPx = MERCATOR_RANGE_X / (BASE_TILE_SIZE_DP * Math.pow(2.0, zoom) * visualScale);
            final double mapCenterXPx = viewport.mapWidthPx() / 2.0;
            final double mapCenterYPx = viewport.mapHeightPx() / 2.0;
            final double visibleCenterXPx = (viewport.visibleLeftPx() + viewport.visibleRightPx()) / 2.0;
            final double visibleCenterYPx = (viewport.visibleTopPx() + viewport.visibleBottomPx()) / 2.0;
            final double pixelOffsetX = mapCenterXPx - visibleCenterXPx;
            final double pixelOffsetY = mapCenterYPx - visibleCenterYPx;
            targetX = clamp(centerX + pixelOffsetX * mercatorPerPx, -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS);
            targetY = clamp(centerY - pixelOffsetY * mercatorPerPx, -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS);
        } else {
            targetX = centerX;
            targetY = centerY;
        }

        return Optional.of(new CameraTarget(new LatLon(mercatorYToLat(targetY), targetX), zoom));
    }

    static double latToMercatorY(final double lat) {
        final double clampedLat = clamp(lat, -MAX_MERCATOR_LAT, MAX_MERCATOR_LAT);
        final double latRad = Math.toRadians(clampedLat);
        return Math.toDegrees(Math.log(Math.tan(Math.PI / 4.0 + latRad / 2.0)));
    }

    static double mercatorYToLat(final double y) {
        final double clampedY = clamp(y, -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS);
        return Math.toDegrees(2.0 * Math.atan(Math.exp(Math.toRadians(clampedY))) - Math.PI / 2.0);
    }

    private static double clamp(final double value, final double min, final double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static List<LatLon> getLatLons(final List<MapObject> stops) {
        return stops
                .stream()
                .map(stop -> new LatLon(stop.getLat(), stop.getLon()))
                .toList();
    }
}
