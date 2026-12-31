package de.deliveryroutenavigator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UiHelperTest {

    @Test
    public void computeMapButtonsPlacement_tracksCollapsedAndHalfExpandedSheet() {
        final int containerLayoutTop = 2112;
        final int containerHeight = 288;
        final int minTop = 144;
        final int gapPx = 24;

        final UiHelper.MapButtonsPlacement collapsed =
                UiHelper.computeMapButtonsPlacement(containerLayoutTop, containerHeight, 1896, minTop, gapPx);
        assertEquals(1896 - gapPx - containerHeight - containerLayoutTop, collapsed.translationY(), 1e-4f);
        assertEquals(1.0f, collapsed.alpha(), 1e-4f);
        assertTrue(collapsed.interactive());

        final UiHelper.MapButtonsPlacement halfExpanded =
                UiHelper.computeMapButtonsPlacement(containerLayoutTop, containerHeight, 1200, minTop, gapPx);
        assertEquals(1200 - gapPx - containerHeight - containerLayoutTop, halfExpanded.translationY(), 1e-4f);
        assertEquals(1.0f, halfExpanded.alpha(), 1e-4f);
        assertTrue(halfExpanded.interactive());
    }

    @Test
    public void computeMapButtonsPlacement_clampsAtMinTopAndFadesWhenCoveredByExpandedSheet() {
        final int containerLayoutTop = 2112;
        final int containerHeight = 288;
        final int minTop = 144;
        final int gapPx = 24;

        // Sheet halfway across the clamped container height: overlap = 144px = 50% of containerHeight.
        final int halfOverlappedSheetTop = minTop + gapPx + containerHeight / 2;
        final UiHelper.MapButtonsPlacement partial =
                UiHelper.computeMapButtonsPlacement(
                        containerLayoutTop, containerHeight, halfOverlappedSheetTop, minTop, gapPx);
        assertEquals(minTop - containerLayoutTop, partial.translationY(), 1e-4f);
        assertEquals(0.5f, partial.alpha(), 1e-4f);
        assertTrue(partial.interactive());

        // Fully expanded sheet above minTop.
        final UiHelper.MapButtonsPlacement expanded =
                UiHelper.computeMapButtonsPlacement(containerLayoutTop, containerHeight, 120, minTop, gapPx);
        assertEquals(minTop - containerLayoutTop, expanded.translationY(), 1e-4f);
        assertEquals(0.0f, expanded.alpha(), 1e-4f);
        assertFalse(expanded.interactive());
    }

    @Test
    public void computeStopNavigationArrowsTranslationY_centersInCurrentVisibleBottomSheetHeight() {
        final int rootHeight = 2400;
        final int bodyTopInSheet = 168;
        final int bottomInset = 72;
        final int buttonHeight = 144;

        // Expanded sheet: visibleSheetHeight = 2400 - 144 - 72 = 2184 -> center at 1092 in sheet.
        final float expandedTop =
                UiHelper.computeStopNavigationArrowsTranslationY(
                        rootHeight, 144, bodyTopInSheet, bottomInset, buttonHeight);
        assertEquals(1092f, bodyTopInSheet + expandedTop + buttonHeight / 2f, 1e-4f);

        // Half-expanded sheet: visibleSheetHeight = 2400 - 1200 - 72 = 1128 -> center at 564 in sheet.
        final float halfExpandedTop =
                UiHelper.computeStopNavigationArrowsTranslationY(
                        rootHeight, 1200, bodyTopInSheet, bottomInset, buttonHeight);
        assertEquals(564f, bodyTopInSheet + halfExpandedTop + buttonHeight / 2f, 1e-4f);

        // Collapsed sheet: visibleSheetHeight = 360 -> clamps cleanly below drag handle (top = 0 in body).
        final float collapsedTop =
                UiHelper.computeStopNavigationArrowsTranslationY(
                        rootHeight, 1968, bodyTopInSheet, bottomInset, buttonHeight);
        assertEquals(0f, collapsedTop, 1e-4f);
    }

    @Test
    public void computeRemainingImeBottomInset_subtractsReservedSystemBarHeightAndClampsAtZero() {
        assertEquals(0, UiHelper.computeRemainingImeBottomInset(0, 144));
        assertEquals(0, UiHelper.computeRemainingImeBottomInset(144, 144));
        assertEquals(756, UiHelper.computeRemainingImeBottomInset(900, 144));
    }

    @Test
    public void computeVisibleMapViewport_usesCurrentObstructionsOrFallsBackToCollapsedSheet() {
        final var normal = UiHelper.computeVisibleMapViewport(
                1080, 2400, 72, 180, 72, 360, 1968, 1968, 3.0f).orElseThrow();
        assertEquals(72, normal.visibleLeftPx());
        assertEquals(1008, normal.visibleRightPx());
        assertEquals(180, normal.visibleTopPx());
        assertEquals(1896, normal.visibleBottomPx());

        final var expandedSheetFallback = UiHelper.computeVisibleMapViewport(
                1080, 2400, 72, 180, 72, 360, 240, 1968, 3.0f).orElseThrow();
        assertEquals(180, expandedSheetFallback.visibleTopPx());
        assertEquals(1896, expandedSheetFallback.visibleBottomPx());
    }
}
