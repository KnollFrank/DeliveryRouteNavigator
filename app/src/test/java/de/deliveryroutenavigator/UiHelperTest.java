package de.deliveryroutenavigator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UiHelperTest {

    @Test
    public void computeEntireRouteButtonPlacement_tracksCollapsedAndHalfExpandedSheet() {
        final int buttonLayoutTop = 2232;
        final int buttonHeight = 168;
        final int minTop = 348;
        final int gapPx = 36;

        final UiHelper.EntireRouteButtonPlacement collapsed =
                UiHelper.computeEntireRouteButtonPlacement(buttonLayoutTop, buttonHeight, 1896, minTop, gapPx);
        assertEquals(1896 - gapPx - buttonHeight - buttonLayoutTop, collapsed.translationY(), 1e-4f);
        assertEquals(1.0f, collapsed.alpha(), 1e-4f);
        assertTrue(collapsed.interactive());

        final UiHelper.EntireRouteButtonPlacement halfExpanded =
                UiHelper.computeEntireRouteButtonPlacement(buttonLayoutTop, buttonHeight, 1200, minTop, gapPx);
        assertEquals(1200 - gapPx - buttonHeight - buttonLayoutTop, halfExpanded.translationY(), 1e-4f);
        assertEquals(1.0f, halfExpanded.alpha(), 1e-4f);
        assertTrue(halfExpanded.interactive());
    }

    @Test
    public void computeEntireRouteButtonPlacement_clampsAtMinTopAndFadesWhenCoveredByExpandedSheet() {
        final int buttonLayoutTop = 2232;
        final int buttonHeight = 168;
        final int minTop = 348;
        final int gapPx = 36;

        // Sheet halfway across the clamped button height: overlap = 84px = 50% of buttonHeight.
        final int halfOverlappedSheetTop = minTop + gapPx + buttonHeight / 2;
        final UiHelper.EntireRouteButtonPlacement partial =
                UiHelper.computeEntireRouteButtonPlacement(
                        buttonLayoutTop, buttonHeight, halfOverlappedSheetTop, minTop, gapPx);
        assertEquals(minTop - buttonLayoutTop, partial.translationY(), 1e-4f);
        assertEquals(0.5f, partial.alpha(), 1e-4f);
        assertTrue(partial.interactive());

        // Fully expanded sheet above minTop.
        final UiHelper.EntireRouteButtonPlacement expanded =
                UiHelper.computeEntireRouteButtonPlacement(buttonLayoutTop, buttonHeight, 144, minTop, gapPx);
        assertEquals(minTop - buttonLayoutTop, expanded.translationY(), 1e-4f);
        assertEquals(0.0f, expanded.alpha(), 1e-4f);
        assertFalse(expanded.interactive());
    }
}
