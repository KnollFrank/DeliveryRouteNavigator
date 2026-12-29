package de.deliveryroutenavigator.overlay;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.deliveryroutenavigator.organicmaps.routing.StopRole;

public class NavigationOverlayDataTest {

    @Test
    public void formatsPrimaryTitleAndDetailedSubtitle() {
        final NavigationOverlayData data = NavigationOverlayData.fromComponents(
                1,
                StopRole.STOP,
                "A",
                "Burgstraße 14",
                "",
                "72070 Tübingen, Deutschland",
                "Burgstraße 14, 72070 Tübingen, Deutschland",
                48.5216,
                9.0576);

        assertEquals(1, data.stopIndex());
        assertEquals(StopRole.STOP, data.stopRole());
        assertEquals("A", data.stopBadge());
        assertEquals("Burgstraße 14", data.primaryTitle());
        assertEquals("72070 Tübingen, Deutschland", data.subtitle());
    }

    @Test
    public void fallsBackToCoordinatesWhenTitleAndAddressAreBlank() {
        final NavigationOverlayData data = NavigationOverlayData.fromComponents(
                0,
                StopRole.END,
                null,
                "  ",
                "",
                "",
                null,
                48.52163,
                9.05764);

        assertEquals(StopRole.END, data.stopRole());
        assertEquals("", data.stopBadge());
        assertEquals("48.52163, 9.05764", data.primaryTitle());
        assertEquals("", data.subtitle());
    }
}
