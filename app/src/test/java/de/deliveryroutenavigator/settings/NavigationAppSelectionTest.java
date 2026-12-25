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
    public void externalSelection_preservesPackageAndLabel() {
        final NavigationAppSelection selection =
                NavigationAppSelection.external(" net.osmand.plus ", " OsmAnd+ ");

        assertEquals(NavigationAppSelection.Type.EXTERNAL, selection.type());
        assertFalse(selection.isInternal());
        assertTrue(selection.isExternal());
        assertEquals("net.osmand.plus", selection.packageName());
        assertEquals("net.osmand.plus", selection.targetPackageName());
        assertEquals("OsmAnd+", selection.label());
    }

    @Test(expected = IllegalArgumentException.class)
    public void externalSelection_rejectsBlankPackageName() {
        NavigationAppSelection.external("   ", "App");
    }

    @Test
    public void fromStorage_roundTripsAllTypesAndSupportsLegacyKeys() {
        assertEquals(
                NavigationAppSelection.internal(),
                NavigationAppSelection.fromStorage(null, null, null));
        assertEquals(
                NavigationAppSelection.internal(),
                NavigationAppSelection.fromStorage("unknown_key", null, null));
        assertEquals(
                NavigationAppSelection.internal(),
                NavigationAppSelection.fromStorage(
                        NavigationAppSelection.Type.EXTERNAL.storageKey(), null, "Missing"));
        assertEquals(
                NavigationAppSelection.external("com.waze", "Waze"),
                NavigationAppSelection.fromStorage(
                        NavigationAppSelection.Type.EXTERNAL.storageKey(),
                        "com.waze",
                        "Waze"));
        assertEquals(
                NavigationAppSelection.external("com.google.android.apps.maps", "Google Maps"),
                NavigationAppSelection.fromStorage("google_maps", null, null));
        assertEquals(
                NavigationAppSelection.external("net.osmand.plus", "OsmAnd+"),
                NavigationAppSelection.fromStorage("other", "net.osmand.plus", "OsmAnd+"));
    }
}
