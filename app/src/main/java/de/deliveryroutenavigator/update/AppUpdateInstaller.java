package de.deliveryroutenavigator.update;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;

import java.io.File;

/**
 * Helper for checking Android's "Install unknown apps" permission and launching
 * the system package installer for a verified local APK via {@link FileProvider}.
 */
public final class AppUpdateInstaller {

    private static final String APK_MIME_TYPE = "application/vnd.android.package-archive";
    private static final String FILE_PROVIDER_SUFFIX = ".fileprovider";

    private AppUpdateInstaller() {
    }

    public static boolean canRequestPackageInstalls(@NonNull final Context context) {
        return context.getPackageManager().canRequestPackageInstalls();
    }

    @NonNull
    public static Intent createUnknownAppSourcesSettingsIntent(@NonNull final Context context) {
        return new Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.getPackageName()));
    }

    @NonNull
    public static Intent createInstallApkIntent(@NonNull final Context context, @NonNull final File apkFile) {
        final String authority = context.getPackageName() + FILE_PROVIDER_SUFFIX;
        final Uri apkUri = FileProvider.getUriForFile(context, authority, apkFile);
        final Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(apkUri, APK_MIME_TYPE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }

    public static void launchInstall(@NonNull final Context context, @NonNull final File apkFile) {
        context.startActivity(createInstallApkIntent(context, apkFile));
    }
}
