package de.deliveryroutenavigator.overlay;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import androidx.annotation.NonNull;

public final class NavigationOverlayPermissionHelper {

    private NavigationOverlayPermissionHelper() {
    }

    public static boolean canDrawOverlays(@NonNull final Context context) {
        return Settings.canDrawOverlays(context);
    }

    @NonNull
    public static Intent createOverlayPermissionSettingsIntent(@NonNull final Context context) {
        return new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + context.getPackageName()));
    }
}
