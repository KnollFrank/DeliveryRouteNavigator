package de.deliveryroutenavigator.organicmaps.routing;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.Optional;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LatLon;
import de.deliveryroutenavigator.organicmaps.sdk.FrameworkHelper;

public class ZoomHelper {

    static final int MIN_ZOOM = 2;
    static final int MAX_ZOOM = 19;
    static final int SINGLE_STOP_ZOOM = 16;
    static final double FRACTIONAL_ZOOM_EPSILON = 0.01;

    private static final double MAX_MERCATOR_LAT = 85.051129;
    private static final double MERCATOR_RANGE_X = 360.0;
    private static final double MERCATOR_MAX_ABS = 180.0;
    private static final double BASE_TILE_SIZE_DP = 256.0;
    private static final double MIN_VISUAL_SCALE = 1.35;
    private static final double MAX_VISUAL_SCALE = 4.0;
    private static final long REFINE_POLL_INTERVAL_MS = 16L;
    private static final int MIN_ALREADY_AT_BASE_ATTEMPTS = 4;
    private static final int MAX_REFINE_ATTEMPTS = 20;
    private static final double CENTER_MATCH_TOLERANCE_PX = 2.0;
    private static final double MIN_CENTER_MATCH_TOLERANCE_MERCATOR = 1e-5;
    private static final Viewport DEFAULT_VIEWPORT = new Viewport(720, 960, 64, 96, 656, 864, 2.0f);

    @Nullable
    private static Handler mainHandler;
    private static long pendingZoomGeneration;
    @Nullable
    private static Runnable pendingRefineRunnable;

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

    public record CameraTarget(
            @NonNull LatLon center,
            int zoom,
            double exactZoom,
            double scaleFactor,
            double focusXPx,
            double focusYPx,
            double baseMercatorPerPx) {

        public boolean requiresFractionalScale() {
            return Math.abs(exactZoom - zoom) >= FRACTIONAL_ZOOM_EPSILON
                    && Double.isFinite(scaleFactor)
                    && scaleFactor > 0.0;
        }
    }

    public static void zoomToFitRoute(@NonNull final Route route) {
        zoomToFitRoute(route, null, null);
    }

    public static void zoomToFitRoute(@NonNull final Route route, @Nullable final Viewport viewport) {
        zoomToFitRoute(route, null, viewport);
    }

    public static void zoomToFitRoute(@NonNull final Route route,
                                      @Nullable final List<List<LatLon>> legPolylines,
                                      @Nullable final Viewport viewport) {
        final List<LatLon> points = combinePoints(getLatLons(getMapObjects(route)), legPolylines);
        zoomToFitPoints(points, viewport);
    }

    public static void zoomToFitStop(@NonNull final Stop stop) {
        zoomToFitStop(stop, null);
    }

    public static void zoomToFitStop(@NonNull final Stop stop, @Nullable final Viewport viewport) {
        zoomToFitPoints(getLatLons(List.of(stop.mapObject())), viewport);
    }

    public static void cancelPendingZoom() {
        pendingZoomGeneration++;
        if (pendingRefineRunnable != null && mainHandler != null) {
            mainHandler.removeCallbacks(pendingRefineRunnable);
            pendingRefineRunnable = null;
        }
    }

    private static List<MapObject> getMapObjects(final Route route) {
        return route
                .stops()
                .stream()
                .map(Stop::mapObject)
                .toList();
    }

    @NonNull
    static List<LatLon> combinePoints(@NonNull final List<LatLon> stopPoints,
                                      @Nullable final List<List<LatLon>> legPolylines) {
        if (legPolylines == null || legPolylines.isEmpty()) {
            return stopPoints;
        }
        int capacity = stopPoints.size();
        for (final List<LatLon> leg : legPolylines) {
            if (leg != null) {
                capacity += leg.size();
            }
        }
        final List<LatLon> combined = new ArrayList<>(capacity);
        combined.addAll(stopPoints);
        for (final List<LatLon> leg : legPolylines) {
            if (leg == null) {
                continue;
            }
            for (final LatLon point : leg) {
                if (point != null) {
                    combined.add(point);
                }
            }
        }
        return combined;
    }

    private static void zoomToFitPoints(@NonNull final List<LatLon> points,
                                        @Nullable final Viewport viewport) {
        ZoomHelper
                .calculateCameraTarget(points, viewport, readCurrentMapAngleRad())
                .ifPresent(ZoomHelper::applyCameraTarget);
    }

    private static double readCurrentMapAngleRad() {
        if (!Map.isEngineCreated()) {
            return 0.0;
        }
        final double angleRad = FrameworkHelper.nativeGetMapAngle();
        return Double.isFinite(angleRad) ? angleRad : 0.0;
    }

    private static void applyCameraTarget(@NonNull final CameraTarget target) {
        cancelPendingZoom();
        FrameworkHelper.nativeStopLocationFollow();
        if (!target.requiresFractionalScale()) {
            FrameworkHelper.nativeSetViewportCenter(target.center(), target.zoom());
            return;
        }
        final long generation = pendingZoomGeneration;
        final boolean alreadyAtBase = isAtBaseTarget(target);
        FrameworkHelper.nativeZoomToPoint(target.center(), target.zoom(), false);
        scheduleFractionalScale(target, generation, alreadyAtBase, 0);
    }

    private static void scheduleFractionalScale(@NonNull final CameraTarget target,
                                                final long generation,
                                                final boolean alreadyAtBase,
                                                final int attempt) {
        final Handler handler = getMainHandler();
        final Runnable runnable = () -> {
            if (generation != pendingZoomGeneration || !Map.isEngineCreated()) {
                return;
            }
            final int nextAttempt = attempt + 1;
            final boolean settleComplete = !alreadyAtBase || nextAttempt >= MIN_ALREADY_AT_BASE_ATTEMPTS;
            if (settleComplete && isAtBaseTarget(target)) {
                pendingRefineRunnable = null;
                FrameworkHelper.scaleMap(
                        target.scaleFactor(),
                        target.focusXPx(),
                        target.focusYPx(),
                        false);
                return;
            }
            if (nextAttempt < MAX_REFINE_ATTEMPTS) {
                scheduleFractionalScale(target, generation, alreadyAtBase, nextAttempt);
            } else {
                pendingRefineRunnable = null;
            }
        };
        pendingRefineRunnable = runnable;
        handler.postDelayed(runnable, REFINE_POLL_INTERVAL_MS);
    }

    private static boolean isAtBaseTarget(@NonNull final CameraTarget target) {
        if (!Map.isEngineCreated()) {
            return false;
        }
        if (FrameworkHelper.nativeGetDrawScale() != target.zoom()) {
            return false;
        }
        final double[] currentCenter = FrameworkHelper.nativeGetScreenRectCenter();
        if (currentCenter == null || currentCenter.length < 2) {
            return false;
        }
        return isCenterClose(
                currentCenter[0],
                currentCenter[1],
                target.center(),
                target.baseMercatorPerPx());
    }

    static boolean isCenterClose(final double currentLat,
                                 final double currentLon,
                                 @NonNull final LatLon targetCenter,
                                 final double mercatorPerPx) {
        final double tolerance = Math.max(
                MIN_CENTER_MATCH_TOLERANCE_MERCATOR,
                CENTER_MATCH_TOLERANCE_PX * Math.max(0.0, mercatorPerPx));
        final double deltaX = Math.abs(wrapDeltaLon(
                clamp(currentLon, -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS)
                        - clamp(targetCenter.lon(), -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS)));
        final double deltaY = Math.abs(
                latToMercatorY(currentLat) - latToMercatorY(targetCenter.lat()));
        return deltaX <= tolerance && deltaY <= tolerance;
    }

    private static double wrapDeltaLon(final double deltaLon) {
        if (deltaLon > MERCATOR_MAX_ABS) {
            return deltaLon - MERCATOR_RANGE_X;
        }
        if (deltaLon < -MERCATOR_MAX_ABS) {
            return deltaLon + MERCATOR_RANGE_X;
        }
        return deltaLon;
    }

    @NonNull
    private static Handler getMainHandler() {
        if (mainHandler == null) {
            mainHandler = new Handler(Looper.getMainLooper());
        }
        return mainHandler;
    }

    static Optional<CameraTarget> calculateCameraTarget(@NonNull final List<LatLon> points,
                                                        @Nullable final Viewport viewport) {
        return calculateCameraTarget(points, viewport, 0.0);
    }

    static Optional<CameraTarget> calculateCameraTarget(@NonNull final List<LatLon> points,
                                                        @Nullable final Viewport viewport,
                                                        final double mapAngleRad) {
        if (points.isEmpty()) {
            return Optional.empty();
        }
        final double cosA = Math.cos(mapAngleRad);
        final double sinA = Math.sin(mapAngleRad);
        final DoubleSummaryStatistics uStats = new DoubleSummaryStatistics();
        final DoubleSummaryStatistics vStats = new DoubleSummaryStatistics();
        for (final LatLon point : points) {
            final double x = clamp(point.lon(), -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS);
            final double y = latToMercatorY(point.lat());
            // Project onto screen-aligned axes matching Organic Maps' ScreenBase::UpdateDependentParameters:
            // screen-right = (cosA, sinA), screen-up = (-sinA, cosA).
            uStats.accept(x * cosA + y * sinA);
            vStats.accept(-x * sinA + y * cosA);
        }

        final double spanU = uStats.getMax() - uStats.getMin();
        final double spanV = vStats.getMax() - vStats.getMin();
        final double centerU = (uStats.getMin() + uStats.getMax()) / 2.0;
        final double centerV = (vStats.getMin() + vStats.getMax()) / 2.0;
        final double centerX = clamp(centerU * cosA - centerV * sinA, -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS);
        final double centerY = clamp(centerU * sinA + centerV * cosA, -MERCATOR_MAX_ABS, MERCATOR_MAX_ABS);

        final boolean hasActualViewport = viewport != null && viewport.isValid();
        final Viewport effectiveViewport = hasActualViewport ? viewport : DEFAULT_VIEWPORT;
        final double visualScale = clamp(effectiveViewport.density(), MIN_VISUAL_SCALE, MAX_VISUAL_SCALE);
        final double visibleWidthVisualPx =
                (effectiveViewport.visibleRightPx() - effectiveViewport.visibleLeftPx()) / visualScale;
        final double visibleHeightVisualPx =
                (effectiveViewport.visibleBottomPx() - effectiveViewport.visibleTopPx()) / visualScale;

        final double exactZoom;
        final int baseZoom;
        final double scaleFactor;
        if (spanU <= 0.0 && spanV <= 0.0) {
            exactZoom = SINGLE_STOP_ZOOM;
            baseZoom = SINGLE_STOP_ZOOM;
            scaleFactor = 1.0;
        } else {
            final double requiredMercatorPerVisualPx = Math.max(
                    spanU / visibleWidthVisualPx,
                    spanV / visibleHeightVisualPx);
            final double rawZoom =
                    Math.log(MERCATOR_RANGE_X / (BASE_TILE_SIZE_DP * requiredMercatorPerVisualPx)) / Math.log(2.0);
            if (hasActualViewport) {
                exactZoom = clamp(rawZoom, MIN_ZOOM, MAX_ZOOM);
                baseZoom = (int) clamp(Math.round(exactZoom), MIN_ZOOM, MAX_ZOOM);
                scaleFactor = Math.pow(2.0, exactZoom - baseZoom);
            } else {
                baseZoom = (int) clamp(Math.floor(rawZoom), MIN_ZOOM, MAX_ZOOM);
                exactZoom = baseZoom;
                scaleFactor = 1.0;
            }
        }

        final double baseMercatorPerPx =
                MERCATOR_RANGE_X / (BASE_TILE_SIZE_DP * Math.pow(2.0, baseZoom) * visualScale);
        final double focusX;
        final double focusY;
        final double targetX;
        final double targetY;
        if (hasActualViewport) {
            final double mapCenterXPx = viewport.mapWidthPx() / 2.0;
            final double mapCenterYPx = viewport.mapHeightPx() / 2.0;
            focusX = (viewport.visibleLeftPx() + viewport.visibleRightPx()) / 2.0;
            focusY = (viewport.visibleTopPx() + viewport.visibleBottomPx()) / 2.0;
            final double pixelOffsetX = mapCenterXPx - focusX;
            final double pixelOffsetY = mapCenterYPx - focusY;
            targetX = clamp(
                    centerX + baseMercatorPerPx * (pixelOffsetX * cosA + pixelOffsetY * sinA),
                    -MERCATOR_MAX_ABS,
                    MERCATOR_MAX_ABS);
            targetY = clamp(
                    centerY + baseMercatorPerPx * (pixelOffsetX * sinA - pixelOffsetY * cosA),
                    -MERCATOR_MAX_ABS,
                    MERCATOR_MAX_ABS);
        } else {
            focusX = effectiveViewport.mapWidthPx() / 2.0;
            focusY = effectiveViewport.mapHeightPx() / 2.0;
            targetX = centerX;
            targetY = centerY;
        }

        return Optional.of(new CameraTarget(
                new LatLon(mercatorYToLat(targetY), targetX),
                baseZoom,
                exactZoom,
                scaleFactor,
                focusX,
                focusY,
                baseMercatorPerPx));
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
