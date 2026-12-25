package de.deliveryroutenavigator.settings;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.deliveryroutenavigator.R;

public final class InstalledNavigationAppsResolver {

    private static final String ANDROID_SYSTEM_PACKAGE = "android";

    private InstalledNavigationAppsResolver() {
    }

    @NonNull
    public static List<InstalledNavigationApp> getInstalledNavigationApps(@NonNull final Context context) {
        final PackageManager packageManager = context.getPackageManager();
        final String selfPackage = context.getPackageName();
        final Map<String, InstalledNavigationApp> appsByPackage = new LinkedHashMap<>();

        collectAppsForUri(packageManager, selfPackage, "google.navigation:q=0,0", appsByPackage);
        collectAppsForUri(packageManager, selfPackage, "geo:0,0?q=0,0", appsByPackage);

        final List<InstalledNavigationApp> apps = new ArrayList<>(appsByPackage.values());
        final Collator collator = Collator.getInstance(Locale.getDefault());
        collator.setStrength(Collator.PRIMARY);
        apps.sort((first, second) -> {
            final int byLabel = collator.compare(first.label(), second.label());
            if (byLabel != 0) {
                return byLabel;
            }
            return first.packageName().compareTo(second.packageName());
        });
        return apps;
    }

    @NonNull
    public static String resolveDisplayLabel(@NonNull final Context context,
                                             @NonNull final NavigationAppSelection selection) {
        if (selection.isInternal()) {
            return context.getString(R.string.settings_navigation_app_internal);
        }
        final String packageName = selection.packageName();
        if (packageName != null) {
            final String installedLabel = loadAppLabel(context.getPackageManager(), packageName);
            if (installedLabel != null && !installedLabel.isEmpty()) {
                return normalizeDisplayLabel(packageName, installedLabel);
            }
        }
        if (selection.label() != null && !selection.label().isEmpty()) {
            return normalizeDisplayLabel(packageName, selection.label());
        }
        if (packageName != null) {
            return normalizeDisplayLabel(packageName, packageName);
        }
        return context.getString(R.string.settings_navigation_app_internal);
    }

    @NonNull
    static String normalizeDisplayLabel(@Nullable final String packageName, @NonNull final String rawLabel) {
        if (NavigationAppSelection.GOOGLE_MAPS_PACKAGE.equals(packageName)) {
            return NavigationAppSelection.GOOGLE_MAPS_DISPLAY_NAME;
        }
        return rawLabel;
    }

    private static void collectAppsForUri(@NonNull final PackageManager packageManager,
                                          @NonNull final String selfPackage,
                                          @NonNull final String uriString,
                                          @NonNull final Map<String, InstalledNavigationApp> appsByPackage) {
        final Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uriString));
        final List<ResolveInfo> resolvedActivities = queryIntentActivities(packageManager, intent);
        for (final ResolveInfo resolveInfo : resolvedActivities) {
            final ActivityInfo activityInfo = resolveInfo.activityInfo;
            if (activityInfo == null || !activityInfo.exported) {
                continue;
            }
            final String packageName = activityInfo.packageName;
            if (packageName == null
                    || packageName.isEmpty()
                    || selfPackage.equals(packageName)
                    || ANDROID_SYSTEM_PACKAGE.equals(packageName)
                    || appsByPackage.containsKey(packageName)) {
                continue;
            }
            final String label = resolveLabel(packageManager, resolveInfo, packageName);
            appsByPackage.put(packageName, new InstalledNavigationApp(packageName, label));
        }
    }

    @NonNull
    private static List<ResolveInfo> queryIntentActivities(@NonNull final PackageManager packageManager,
                                                           @NonNull final Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY));
        }
        return queryIntentActivitiesLegacy(packageManager, intent);
    }

    @NonNull
    private static List<ResolveInfo> queryIntentActivitiesLegacy(@NonNull final PackageManager packageManager,
                                                                 @NonNull final Intent intent) {
        return packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
    }

    @NonNull
    private static String resolveLabel(@NonNull final PackageManager packageManager,
                                       @NonNull final ResolveInfo resolveInfo,
                                       @NonNull final String packageName) {
        final String appLabel = loadAppLabel(packageManager, packageName);
        if (appLabel != null && !appLabel.isEmpty()) {
            return normalizeDisplayLabel(packageName, appLabel);
        }
        final String activityLabel = resolveInfo.loadLabel(packageManager).toString().trim();
        if (!activityLabel.isEmpty()) {
            return normalizeDisplayLabel(packageName, activityLabel);
        }
        return normalizeDisplayLabel(packageName, packageName);
    }

    @Nullable
    private static String loadAppLabel(@NonNull final PackageManager packageManager,
                                       @NonNull final String packageName) {
        try {
            final ApplicationInfo applicationInfo = getApplicationInfo(packageManager, packageName);
            final CharSequence label = packageManager.getApplicationLabel(applicationInfo);
            final String trimmed = label.toString().trim();
            return trimmed.isEmpty() ? null : trimmed;
        } catch (final PackageManager.NameNotFoundException ignored) {
            return null;
        }
    }

    @NonNull
    private static ApplicationInfo getApplicationInfo(@NonNull final PackageManager packageManager,
                                                      @NonNull final String packageName)
            throws PackageManager.NameNotFoundException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0));
        }
        return getApplicationInfoLegacy(packageManager, packageName);
    }

    @NonNull
    private static ApplicationInfo getApplicationInfoLegacy(@NonNull final PackageManager packageManager,
                                                            @NonNull final String packageName)
            throws PackageManager.NameNotFoundException {
        return packageManager.getApplicationInfo(packageName, 0);
    }
}
