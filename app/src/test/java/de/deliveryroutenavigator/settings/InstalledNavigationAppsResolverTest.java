package de.deliveryroutenavigator.settings;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class InstalledNavigationAppsResolverTest {

    @Test
    public void normalizeDisplayLabel_mapsGoogleMapsPackageToGoogleMaps() {
        assertEquals(
                "Google Maps",
                InstalledNavigationAppsResolver.normalizeDisplayLabel(
                        NavigationAppSelection.GOOGLE_MAPS_PACKAGE,
                        "Maps"));
        assertEquals(
                "Google Maps",
                InstalledNavigationAppsResolver.normalizeDisplayLabel(
                        NavigationAppSelection.GOOGLE_MAPS_PACKAGE,
                        NavigationAppSelection.GOOGLE_MAPS_PACKAGE));
    }

    @Test
    public void normalizeDisplayLabel_keepsOtherAppLabelsUnchanged() {
        assertEquals(
                "Organic Maps",
                InstalledNavigationAppsResolver.normalizeDisplayLabel(
                        "app.organicmaps",
                        "Organic Maps"));
        assertEquals(
                "Maps",
                InstalledNavigationAppsResolver.normalizeDisplayLabel(
                        "com.example.maps",
                        "Maps"));
    }
}
