package de.deliveryroutenavigator.settings;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class SettingsPreferences {

    public static final int DEFAULT_STOP_SERVICE_DURATION_SECONDS = 120;
    public static final int MIN_STOP_SERVICE_DURATION_SECONDS = 0;
    public static final int MAX_STOP_SERVICE_DURATION_SECONDS = 3600;

    private static final String PREFS_NAME = "delivery_route_navigator_settings";
    private static final String KEY_SINGLE_STOP_NAV_APP_TYPE = "single_stop_navigation_app_type";
    private static final String KEY_SINGLE_STOP_NAV_APP_PACKAGE = "single_stop_navigation_app_package";
    private static final String KEY_SINGLE_STOP_NAV_APP_LABEL = "single_stop_navigation_app_label";
    private static final String KEY_EXTERNAL_NAV_OVERLAY_ENABLED = "external_navigation_overlay_enabled";
    private static final String KEY_ADDRESS_SCANNER_LANGUAGE = "address_scanner_language";
    private static final String KEY_DEFAULT_STOP_SERVICE_DURATION_SECONDS = "default_stop_service_duration_seconds";
    private static final String KEY_DOWNLOAD_SERVER_INITIALIZED = "map_download_server_initialized";
    private static final String KEY_LAST_APP_UPDATE_CHECK_MS = "last_app_update_check_ms";
    private static final String KEY_DISMISSED_APP_UPDATE_VERSION_CODE = "dismissed_app_update_version_code";

    private final SharedPreferences sharedPreferences;

    public SettingsPreferences(@NonNull final SharedPreferences sharedPreferences) {
        this.sharedPreferences = sharedPreferences;
    }

    @NonNull
    public static SettingsPreferences of(@NonNull final Context context) {
        final SharedPreferences prefs =
                context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return new SettingsPreferences(prefs);
    }

    @NonNull
    public NavigationAppSelection getSingleStopNavigationApp() {
        final String typeKey = sharedPreferences.getString(KEY_SINGLE_STOP_NAV_APP_TYPE, null);
        final String packageName = sharedPreferences.getString(KEY_SINGLE_STOP_NAV_APP_PACKAGE, null);
        final String label = sharedPreferences.getString(KEY_SINGLE_STOP_NAV_APP_LABEL, null);
        return NavigationAppSelection.fromStorage(typeKey, packageName, label);
    }

    public void setSingleStopNavigationApp(@NonNull final NavigationAppSelection selection) {
        final SharedPreferences.Editor editor =
                sharedPreferences.edit().putString(KEY_SINGLE_STOP_NAV_APP_TYPE, selection.type().storageKey());
        if (selection.packageName() != null) {
            editor.putString(KEY_SINGLE_STOP_NAV_APP_PACKAGE, selection.packageName());
        } else {
            editor.remove(KEY_SINGLE_STOP_NAV_APP_PACKAGE);
        }
        if (selection.label() != null) {
            editor.putString(KEY_SINGLE_STOP_NAV_APP_LABEL, selection.label());
        } else {
            editor.remove(KEY_SINGLE_STOP_NAV_APP_LABEL);
        }
        editor.apply();
    }

    public boolean isExternalNavigationOverlayEnabled() {
        return sharedPreferences.getBoolean(KEY_EXTERNAL_NAV_OVERLAY_ENABLED, true);
    }

    public void setExternalNavigationOverlayEnabled(final boolean enabled) {
        sharedPreferences.edit().putBoolean(KEY_EXTERNAL_NAV_OVERLAY_ENABLED, enabled).apply();
    }

    @Nullable
    public String getAddressScannerLanguage() {
        return sharedPreferences.getString(KEY_ADDRESS_SCANNER_LANGUAGE, null);
    }

    public void setAddressScannerLanguage(@NonNull final String modelId) {
        sharedPreferences.edit().putString(KEY_ADDRESS_SCANNER_LANGUAGE, modelId).apply();
    }

    public boolean isDownloadServerInitialized() {
        return sharedPreferences.getBoolean(KEY_DOWNLOAD_SERVER_INITIALIZED, false);
    }

    public void markDownloadServerInitialized() {
        sharedPreferences.edit().putBoolean(KEY_DOWNLOAD_SERVER_INITIALIZED, true).apply();
    }

    public long getLastAppUpdateCheckMs() {
        return sharedPreferences.getLong(KEY_LAST_APP_UPDATE_CHECK_MS, 0L);
    }

    public void setLastAppUpdateCheckMs(final long timestampMs) {
        sharedPreferences.edit().putLong(KEY_LAST_APP_UPDATE_CHECK_MS, timestampMs).apply();
    }

    public int getDismissedAppUpdateVersionCode() {
        return sharedPreferences.getInt(KEY_DISMISSED_APP_UPDATE_VERSION_CODE, 0);
    }

    public void setDismissedAppUpdateVersionCode(final int versionCode) {
        sharedPreferences.edit().putInt(KEY_DISMISSED_APP_UPDATE_VERSION_CODE, versionCode).apply();
    }

    public void clearDismissedAppUpdateVersionCode() {
        sharedPreferences.edit().remove(KEY_DISMISSED_APP_UPDATE_VERSION_CODE).apply();
    }

    public int getDefaultStopServiceDurationSeconds() {
        final int stored = sharedPreferences.getInt(
                KEY_DEFAULT_STOP_SERVICE_DURATION_SECONDS,
                DEFAULT_STOP_SERVICE_DURATION_SECONDS);
        return clampStopServiceDurationSeconds(stored);
    }

    public void setDefaultStopServiceDurationSeconds(final int durationSeconds) {
        sharedPreferences.edit()
                .putInt(
                        KEY_DEFAULT_STOP_SERVICE_DURATION_SECONDS,
                        clampStopServiceDurationSeconds(durationSeconds))
                .apply();
    }

    public static int clampStopServiceDurationSeconds(final int durationSeconds) {
        return Math.max(
                MIN_STOP_SERVICE_DURATION_SECONDS,
                Math.min(MAX_STOP_SERVICE_DURATION_SECONDS, durationSeconds));
    }
}
