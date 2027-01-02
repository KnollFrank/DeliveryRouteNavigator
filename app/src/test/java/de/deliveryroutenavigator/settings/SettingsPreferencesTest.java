package de.deliveryroutenavigator.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public class SettingsPreferencesTest {

    @Test
    public void defaultsToInternalNavigationApp() {
        final SettingsPreferences preferences = new SettingsPreferences(new InMemorySharedPreferences());

        assertEquals(NavigationAppSelection.internal(), preferences.getSingleStopNavigationApp());
    }

    @Test
    public void persistsAndSwitchesBetweenInternalAndExternalApps() {
        final SettingsPreferences preferences = new SettingsPreferences(new InMemorySharedPreferences());

        final NavigationAppSelection googleMaps =
                NavigationAppSelection.external("com.google.android.apps.maps", "Google Maps");
        preferences.setSingleStopNavigationApp(googleMaps);
        assertEquals(googleMaps, preferences.getSingleStopNavigationApp());

        final NavigationAppSelection waze = NavigationAppSelection.external("com.waze", "Waze");
        preferences.setSingleStopNavigationApp(waze);
        assertEquals(waze, preferences.getSingleStopNavigationApp());

        preferences.setSingleStopNavigationApp(NavigationAppSelection.internal());
        assertEquals(NavigationAppSelection.internal(), preferences.getSingleStopNavigationApp());
    }

    @Test
    public void persistsAddressScannerLanguage() {
        final SettingsPreferences preferences = new SettingsPreferences(new InMemorySharedPreferences());

        assertNull(preferences.getAddressScannerLanguage());

        preferences.setAddressScannerLanguage("german");
        assertEquals("german", preferences.getAddressScannerLanguage());

        preferences.setAddressScannerLanguage("french");
        assertEquals("french", preferences.getAddressScannerLanguage());
    }

    @Test
    public void externalNavigationOverlayDefaultsToEnabledAndPersists() {
        final SettingsPreferences preferences = new SettingsPreferences(new InMemorySharedPreferences());

        assertTrue(preferences.isExternalNavigationOverlayEnabled());

        preferences.setExternalNavigationOverlayEnabled(false);
        assertFalse(preferences.isExternalNavigationOverlayEnabled());

        preferences.setExternalNavigationOverlayEnabled(true);
        assertTrue(preferences.isExternalNavigationOverlayEnabled());
    }

    @Test
    public void defaultStopServiceDuration_defaultsToTwoMinutesPersistsAndClamps() {
        final SettingsPreferences preferences = new SettingsPreferences(new InMemorySharedPreferences());

        assertEquals(
                SettingsPreferences.DEFAULT_STOP_SERVICE_DURATION_SECONDS,
                preferences.getDefaultStopServiceDurationSeconds());
        assertEquals(120, preferences.getDefaultStopServiceDurationSeconds());

        preferences.setDefaultStopServiceDurationSeconds(300);
        assertEquals(300, preferences.getDefaultStopServiceDurationSeconds());

        preferences.setDefaultStopServiceDurationSeconds(0);
        assertEquals(0, preferences.getDefaultStopServiceDurationSeconds());

        preferences.setDefaultStopServiceDurationSeconds(-50);
        assertEquals(
                SettingsPreferences.MIN_STOP_SERVICE_DURATION_SECONDS,
                preferences.getDefaultStopServiceDurationSeconds());

        preferences.setDefaultStopServiceDurationSeconds(99_999);
        assertEquals(
                SettingsPreferences.MAX_STOP_SERVICE_DURATION_SECONDS,
                preferences.getDefaultStopServiceDurationSeconds());
    }

    private static final class InMemorySharedPreferences implements SharedPreferences {

        private final Map<String, Object> values = new HashMap<>();

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(values);
        }

        @Nullable
        @Override
        public String getString(final String key, @Nullable final String defValue) {
            final Object value = values.get(key);
            return value instanceof String stringValue ? stringValue : defValue;
        }

        @Nullable
        @Override
        public Set<String> getStringSet(final String key, @Nullable final Set<String> defValues) {
            return defValues;
        }

        @Override
        public int getInt(final String key, final int defValue) {
            final Object value = values.get(key);
            return value instanceof Integer intValue ? intValue : defValue;
        }

        @Override
        public long getLong(final String key, final long defValue) {
            return defValue;
        }

        @Override
        public float getFloat(final String key, final float defValue) {
            return defValue;
        }

        @Override
        public boolean getBoolean(final String key, final boolean defValue) {
            final Object value = values.get(key);
            return value instanceof Boolean booleanValue ? booleanValue : defValue;
        }

        @Override
        public boolean contains(final String key) {
            return values.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new InMemoryEditor(values);
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(final OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(final OnSharedPreferenceChangeListener listener) {
        }
    }

    private static final class InMemoryEditor implements SharedPreferences.Editor {

        private final Map<String, Object> target;
        private final Map<String, Object> pendingWrites = new HashMap<>();
        private final Set<String> pendingRemovals = new java.util.HashSet<>();

        private InMemoryEditor(final Map<String, Object> target) {
            this.target = target;
        }

        @Override
        public SharedPreferences.Editor putString(final String key, @Nullable final String value) {
            pendingRemovals.remove(key);
            pendingWrites.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putStringSet(final String key, @Nullable final Set<String> values) {
            return this;
        }

        @Override
        public SharedPreferences.Editor putInt(final String key, final int value) {
            pendingRemovals.remove(key);
            pendingWrites.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor putLong(final String key, final long value) {
            return this;
        }

        @Override
        public SharedPreferences.Editor putFloat(final String key, final float value) {
            return this;
        }

        @Override
        public SharedPreferences.Editor putBoolean(final String key, final boolean value) {
            pendingRemovals.remove(key);
            pendingWrites.put(key, value);
            return this;
        }

        @Override
        public SharedPreferences.Editor remove(final String key) {
            pendingWrites.remove(key);
            pendingRemovals.add(key);
            return this;
        }

        @Override
        public SharedPreferences.Editor clear() {
            target.clear();
            return this;
        }

        @Override
        public boolean commit() {
            apply();
            return true;
        }

        @Override
        public void apply() {
            for (final String key : pendingRemovals) {
                target.remove(key);
            }
            for (final Map.Entry<String, Object> entry : pendingWrites.entrySet()) {
                if (entry.getValue() == null) {
                    target.remove(entry.getKey());
                } else {
                    target.put(entry.getKey(), entry.getValue());
                }
            }
        }
    }
}
