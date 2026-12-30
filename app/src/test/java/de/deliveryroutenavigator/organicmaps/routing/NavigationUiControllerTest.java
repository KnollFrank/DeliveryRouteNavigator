package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NavigationUiControllerTest {

    private static final String ARRIVED_LABEL = "Ziel erreicht";

    @Test
    public void shouldFinishNavigation_onlyReturnsTrueWhenSdkReportsRouteFinished() {
        assertFalse(NavigationUiController.shouldFinishNavigation(false));
        assertTrue(NavigationUiController.shouldFinishNavigation(true));
    }

    @Test
    public void resolveTurnBannerText_keepsShowingDistanceWhenApproachingDestinationBeforeRouteFinished() {
        final NavigationUiController.TurnBannerText banner =
                NavigationUiController.resolveTurnBannerText(
                        false,
                        true,
                        "350 m",
                        "Hauptstraße",
                        "Nebengasse",
                        "Hauptstraße 14",
                        ARRIVED_LABEL);

        assertEquals("350 m", banner.primaryText());
        assertEquals("Hauptstraße", banner.secondaryText());
    }

    @Test
    public void resolveTurnBannerText_fallsBackToTargetStopTitleOnFinalApproachWhenStreetsBlank() {
        final NavigationUiController.TurnBannerText banner =
                NavigationUiController.resolveTurnBannerText(
                        false,
                        true,
                        "80 m",
                        "",
                        "   ",
                        "Burgstraße 14",
                        ARRIVED_LABEL);

        assertEquals("80 m", banner.primaryText());
        assertEquals("Burgstraße 14", banner.secondaryText());
    }

    @Test
    public void resolveTurnBannerText_doesNotUseTargetStopTitleBeforeFinalApproach() {
        final NavigationUiController.TurnBannerText banner =
                NavigationUiController.resolveTurnBannerText(
                        false,
                        false,
                        "200 m",
                        null,
                        "",
                        "Burgstraße 14",
                        ARRIVED_LABEL);

        assertEquals("200 m", banner.primaryText());
        assertEquals("", banner.secondaryText());
    }

    @Test
    public void resolveTurnBannerText_showsArrivedLabelOnlyWhenRouteFinished() {
        final NavigationUiController.TurnBannerText banner =
                NavigationUiController.resolveTurnBannerText(
                        true,
                        true,
                        "10 m",
                        "Hauptstraße",
                        "Hauptstraße",
                        "Hauptstraße 14",
                        ARRIVED_LABEL);

        assertEquals(ARRIVED_LABEL, banner.primaryText());
        assertEquals("", banner.secondaryText());
    }
}
