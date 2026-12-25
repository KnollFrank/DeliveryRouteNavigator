package de.deliveryroutenavigator.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NavigationAppSelectionTest {

    @Test
    public void internalSelection_hasExpectedDefaults() {
        final NavigationAppSelection selection = NavigationAppSelection.internal();

        assertEquals(NavigationAppSelection.Type.DELIVERY_ROUTE_NAVIGATOR, selection.type());
        assertTrue(selection.isInternal());
        assertFalse(selection.isExternal());
        assertNull(selection.packageName());
        assertNull(selection.targetPackageName());
        assertNull(selection.label());
    }

    @Test
    public void googleMapsSelection_targetsGoogleMapsPackage() {
        final NavigationAppSelection selection = NavigationAppSelection.googleMaps();

        assertEquals(NavigationAppSelection.Type.GOOGLE_MAPS, selection.type());
        assertFalse(selection.isInternal());
        assertTrue(selection.isExternal());
        assertEquals(NavigationAppSelection.GOOGLE_MAPS_PACKAGE, selection.targetPackageName());
    }

    @Test
    public void otherSelection_preservesPackageAndLabel() {
        final NavigationAppSelection selection =
                NavigationAppSelection.other(" net.osmand.plus ", " OsmAnd+ ");

        assertEquals(NavigationAppSelection.Type.OTHER, selection.type());
        assertTrue(selection.isExternal());
        assertEquals("net.osmand.plus", selection.packageName());
        assertEquals("net.osmand.plus", selection.targetPackageName());
        assertEquals("OsmAnd+", selection.label());
    }

    @Test(expected = IllegalArgumentException.class)
    public void otherSelection_rejectsBlankPackageName() {
        NavigationAppSelection.other("   ", "App");
    }

    @Test
    public void fromStorage_roundTripsAllTypesAndFallsBackSafely() {
        assertEquals(
                NavigationAppSelection.internal(),
                NavigationAppSelection.fromStorage(null, null, null));
        assertEquals(
                NavigationAppSelection.internal(),
                NavigationAppSelection.fromStorage("unknown_key", null, null));
        assertEquals(
                NavigationAppSelection.internal(),
                NavigationAppSelection.fromStorage(
                        NavigationAppSelection.Type.OTHER.storageKey(), null, "Missing"));
        assertEquals(
                NavigationAppSelection.googleMaps(),
                NavigationAppSelection.fromStorage(
                        NavigationAppSelection.Type.GOOGLE_MAPS.storageKey(), null, null));
        assertEquals(
                NavigationAppSelection.googleMaps(),
                NavigationAppSelection.fromStorage(
                        NavigationAppSelection.Type.OTHER.storageKey(),
                        NavigationAppSelection.GOOGLE_MAPS_PACKAGE,
                        "Google Maps"));
        assertEquals(
                NavigationAppSelection.other("com.waze", "Waze"),
                NavigationAppSelection.fromStorage(
                        NavigationAppSelection.Type.OTHER.storageKey(),
                        "com.waze",
                        "Waze"));
    }
}
