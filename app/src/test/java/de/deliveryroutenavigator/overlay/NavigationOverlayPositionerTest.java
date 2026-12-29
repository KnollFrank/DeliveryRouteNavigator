package de.deliveryroutenavigator.overlay;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NavigationOverlayPositionerTest {

    @Test
    public void initialPositionCentersHorizontallyNearTopFifth() {
        final NavigationOverlayPositioner.Point point =
                NavigationOverlayPositioner.initialPosition(1080, 2200, 960, 360, 24);

        assertEquals(60, point.x());
        assertEquals(440, point.y());
    }

    @Test
    public void clampKeepsOverlayWithinMargins() {
        final NavigationOverlayPositioner.Point topLeft =
                NavigationOverlayPositioner.clamp(-100, -50, 1080, 2200, 600, 300, 24);
        assertEquals(24, topLeft.x());
        assertEquals(24, topLeft.y());

        final NavigationOverlayPositioner.Point bottomRight =
                NavigationOverlayPositioner.clamp(900, 2100, 1080, 2200, 600, 300, 24);
        assertEquals(456, bottomRight.x());
        assertEquals(1876, bottomRight.y());
    }

    @Test
    public void repositionForWidthChangeAnchorsRightWhenCenteredOrOnRightSide() {
        // Centered expanded overlay (x=60, width=960 -> center=540 == screenWidth/2)
        final NavigationOverlayPositioner.Point collapsed =
                NavigationOverlayPositioner.repositionForWidthChange(
                        60, 440, 960, 600, 1080, 2200, 200, 24);

        // Right edge stays at 60 + 960 = 1020 -> newX = 1020 - 600 = 420
        assertEquals(420, collapsed.x());
        assertEquals(440, collapsed.y());

        // Expanding back from the right side preserves right edge (420 + 600 = 1020 -> 1020 - 960 = 60)
        final NavigationOverlayPositioner.Point expanded =
                NavigationOverlayPositioner.repositionForWidthChange(
                        420, 440, 600, 960, 1080, 2200, 360, 24);

        assertEquals(60, expanded.x());
        assertEquals(440, expanded.y());
    }

    @Test
    public void repositionForWidthChangeAnchorsLeftWhenOnLeftHalf() {
        // Collapsed pill dragged to left side (x=24, width=600 -> center=324 < 540)
        final NavigationOverlayPositioner.Point expanded =
                NavigationOverlayPositioner.repositionForWidthChange(
                        24, 500, 600, 960, 1080, 2200, 360, 24);

        assertEquals(24, expanded.x());
        assertEquals(500, expanded.y());

        // Collapsing while shifted slightly left (x=24, width=900 -> center=474 < 540) stays left-anchored
        final NavigationOverlayPositioner.Point collapsed =
                NavigationOverlayPositioner.repositionForWidthChange(
                        24, 500, 900, 600, 1080, 2200, 200, 24);

        assertEquals(24, collapsed.x());
        assertEquals(500, collapsed.y());
    }
}
