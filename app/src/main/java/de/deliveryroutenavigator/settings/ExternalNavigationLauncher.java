package de.deliveryroutenavigator.settings;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.R;

public final class ExternalNavigationLauncher {

    private static final String TAG = ExternalNavigationLauncher.class.getSimpleName();

    private ExternalNavigationLauncher() {
    }

    public static boolean launch(@NonNull final Context context,
                                 @NonNull final NavigationAppSelection selection,
                                 @NonNull final MapObject destination) {
        final String packageName = selection.targetPackageName();
        if (packageName == null) {
            return false;
        }
        final double latitude = destination.getLat();
        final double longitude = destination.getLon();
        final String label = extractLabel(destination);

        final Intent navigationIntent =
                createPackageViewIntent(buildTurnByTurnNavigationUri(latitude, longitude), packageName);
        if (tryStartActivity(context, navigationIntent)) {
            return true;
        }

        final Intent geoIntent =
                createPackageViewIntent(buildGeoUri(latitude, longitude, label), packageName);
        if (tryStartActivity(context, geoIntent)) {
            return true;
        }

        final String appLabel = InstalledNavigationAppsResolver.resolveDisplayLabel(context, selection);
        Toast
                .makeText(
                        context,
                        context.getString(R.string.navigation_external_app_unavailable, appLabel),
                        Toast.LENGTH_LONG)
                .show();
        return false;
    }

    @NonNull
    public static String buildTurnByTurnNavigationUri(final double latitude, final double longitude) {
        return String.format(Locale.US, "google.navigation:q=%.6f,%.6f", latitude, longitude);
    }

    @NonNull
    public static String buildGeoUri(final double latitude,
                                     final double longitude,
                                     @Nullable final String label) {
        final String trimmedLabel = label != null ? label.trim() : "";
        if (trimmedLabel.isEmpty()) {
            return String.format(Locale.US, "geo:%.6f,%.6f?q=%.6f,%.6f", latitude, longitude, latitude, longitude);
        }
        final String encodedLabel =
                URLEncoder.encode(trimmedLabel, StandardCharsets.UTF_8).replace("+", "%20");
        return String.format(
                Locale.US,
                "geo:%.6f,%.6f?q=%.6f,%.6f(%s)",
                latitude,
                longitude,
                latitude,
                longitude,
                encodedLabel);
    }

    @NonNull
    private static String extractLabel(@NonNull final MapObject destination) {
        final String title = destination.getTitle();
        if (!title.trim().isEmpty()) {
            return title.trim();
        }
        final String address = destination.getAddress();
        if (!address.trim().isEmpty()) {
            return address.trim();
        }
        return "";
    }

    @NonNull
    private static Intent createPackageViewIntent(@NonNull final String uriString,
                                                  @NonNull final String packageName) {
        final Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uriString));
        intent.setPackage(packageName);
        return intent;
    }

    private static boolean tryStartActivity(@NonNull final Context context, @NonNull final Intent intent) {
        if (!canResolve(context.getPackageManager(), intent)) {
            return false;
        }
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            context.startActivity(intent);
            return true;
        } catch (final ActivityNotFoundException e) {
            Log.w(TAG, "Unable to start external navigation intent: " + intent, e);
            return false;
        }
    }

    private static boolean canResolve(@NonNull final PackageManager packageManager,
                                      @NonNull final Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return packageManager.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY)) != null;
        }
        return resolveActivityLegacy(packageManager, intent);
    }

    private static boolean resolveActivityLegacy(@NonNull final PackageManager packageManager,
                                                 @NonNull final Intent intent) {
        return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null;
    }
}
