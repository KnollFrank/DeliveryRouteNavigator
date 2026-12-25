package de.deliveryroutenavigator.settings;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ExternalNavigationLauncherTest {

    @Test
    public void buildTurnByTurnNavigationUri_formatsWithDotDecimalSeparator() {
        final String uri = ExternalNavigationLauncher.buildTurnByTurnNavigationUri(48.4771234, 8.9345678);

        assertEquals("google.navigation:q=48.477123,8.934568", uri);
    }

    @Test
    public void buildGeoUri_withLabel_encodesSpacesAndSpecialCharacters() {
        final String uri =
                ExternalNavigationLauncher.buildGeoUri(48.477123, 8.934567, "Hauptstraße 1 (Bäckerei)");

        assertEquals(
                "geo:48.477123,8.934567?q=48.477123,8.934567(Hauptstra%C3%9Fe%201%20%28B%C3%A4ckerei%29)",
                uri);
    }

    @Test
    public void buildGeoUri_withoutLabel_omitsParentheses() {
        assertEquals(
                "geo:48.477123,8.934567?q=48.477123,8.934567",
                ExternalNavigationLauncher.buildGeoUri(48.477123, 8.934567, null));
        assertEquals(
                "geo:48.477123,8.934567?q=48.477123,8.934567",
                ExternalNavigationLauncher.buildGeoUri(48.477123, 8.934567, "   "));
    }
}
