package de.deliveryroutenavigator.overlay;

import androidx.annotation.NonNull;

public final class NavigationOverlayPositioner {

    private static final float INITIAL_Y_FRACTION = 0.20f;

    public record Point(int x, int y) {
    }

    private NavigationOverlayPositioner() {
    }

    @NonNull
    public static Point initialPosition(final int screenWidth,
                                        final int screenHeight,
                                        final int overlayWidth,
                                        final int overlayHeight,
                                        final int marginPx) {
        final int centeredX = (screenWidth - overlayWidth) / 2;
        final int targetY = Math.round(screenHeight * INITIAL_Y_FRACTION);
        return clamp(centeredX, targetY, screenWidth, screenHeight, overlayWidth, overlayHeight, marginPx);
    }

    @NonNull
    public static Point clamp(final int x,
                              final int y,
                              final int screenWidth,
                              final int screenHeight,
                              final int overlayWidth,
                              final int overlayHeight,
                              final int marginPx) {
        final int safeMargin = Math.max(0, marginPx);
        final int maxX = Math.max(safeMargin, screenWidth - overlayWidth - safeMargin);
        final int maxY = Math.max(safeMargin, screenHeight - overlayHeight - safeMargin);
        final int clampedX = Math.max(safeMargin, Math.min(x, maxX));
        final int clampedY = Math.max(safeMargin, Math.min(y, maxY));
        return new Point(clampedX, clampedY);
    }

    @NonNull
    public static Point repositionForWidthChange(final int currentX,
                                                 final int currentY,
                                                 final int previousWidth,
                                                 final int newWidth,
                                                 final int screenWidth,
                                                 final int screenHeight,
                                                 final int overlayHeight,
                                                 final int marginPx) {
        final int centerX = currentX + (previousWidth / 2);
        final boolean anchorRight = centerX >= (screenWidth / 2);
        final int targetX = anchorRight
                ? currentX + previousWidth - newWidth
                : currentX;
        return clamp(targetX, currentY, screenWidth, screenHeight, newWidth, overlayHeight, marginPx);
    }
}
