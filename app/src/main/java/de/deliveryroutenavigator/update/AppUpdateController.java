package de.deliveryroutenavigator.update;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.concurrent.TimeUnit;

import de.deliveryroutenavigator.BuildConfig;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.DialogAppUpdateProgressBinding;
import de.deliveryroutenavigator.settings.SettingsPreferences;

/**
 * Coordinates checking for app updates, presenting Material 3 dialogs, downloading and
 * verifying release APKs, requesting the "Install unknown apps" permission if needed,
 * and launching Android's package installer.
 */
public final class AppUpdateController {

    private static final long AUTO_CHECK_INTERVAL_MS = TimeUnit.HOURS.toMillis(24);

    private final AppCompatActivity activity;
    private final SettingsPreferences preferences;
    private final AppUpdateChecker checker;
    private final AppUpdateDownloader downloader;
    private final ActivityResultLauncher<Intent> unknownSourcesLauncher;

    private boolean autoCheckAttemptedInSession;
    @Nullable
    private AlertDialog activeDialog;
    @Nullable
    private DialogAppUpdateProgressBinding progressBinding;
    @Nullable
    private File pendingInstallApkFile;

    public AppUpdateController(@NonNull final AppCompatActivity activity) {
        this.activity = activity;
        this.preferences = SettingsPreferences.of(activity);
        this.checker = new AppUpdateChecker();
        this.downloader = new AppUpdateDownloader(activity);
        this.unknownSourcesLauncher = activity.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                ignored -> onReturnedFromUnknownSourcesSettings());
    }

    /**
     * Silently checks for a newer release at most once every 24 hours.
     * Shows a dialog only if a newer release is available and has not been dismissed.
     */
    public void checkAutomaticallyIfDue() {
        if (autoCheckAttemptedInSession || !isActivityUsable()) {
            return;
        }
        final long nowMs = System.currentTimeMillis();
        final long lastCheckMs = preferences.getLastAppUpdateCheckMs();
        if (lastCheckMs > 0L && (nowMs - lastCheckMs) < AUTO_CHECK_INTERVAL_MS) {
            return;
        }
        autoCheckAttemptedInSession = true;
        checker.check(result -> {
            if (!isActivityUsable()) {
                return;
            }
            if (result.status() == AppUpdateChecker.Status.ERROR) {
                return;
            }
            preferences.setLastAppUpdateCheckMs(System.currentTimeMillis());
            if (result.status() == AppUpdateChecker.Status.UPDATE_AVAILABLE
                    && result.updateInfo() != null
                    && result.updateInfo().versionCode() > preferences.getDismissedAppUpdateVersionCode()
                    && activity.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED)) {
                showUpdateAvailableDialog(result.updateInfo(), true);
            }
        });
    }

    /**
     * User-initiated update check (e.g. from Settings). Always displays feedback.
     */
    public void checkManually() {
        if (!isActivityUsable()) {
            return;
        }
        showCheckingDialog();
        checker.check(result -> {
            if (!isActivityUsable()) {
                return;
            }
            dismissActiveDialog();
            switch (result.status()) {
                case UPDATE_AVAILABLE -> {
                    preferences.setLastAppUpdateCheckMs(System.currentTimeMillis());
                    preferences.clearDismissedAppUpdateVersionCode();
                    if (result.updateInfo() != null) {
                        showUpdateAvailableDialog(result.updateInfo(), false);
                    }
                }
                case UP_TO_DATE -> {
                    preferences.setLastAppUpdateCheckMs(System.currentTimeMillis());
                    showUpToDateDialog();
                }
                case ERROR -> showCheckErrorDialog(
                        result.errorMessage() != null ? result.errorMessage() : "");
            }
        });
    }

    public void destroy() {
        dismissActiveDialog();
        pendingInstallApkFile = null;
        checker.shutdown();
        downloader.shutdown();
    }

    private void showCheckingDialog() {
        dismissActiveDialog();
        final DialogAppUpdateProgressBinding binding =
                DialogAppUpdateProgressBinding.inflate(LayoutInflater.from(activity));
        binding.tvUpdateStatus.setText(R.string.app_update_checking);
        binding.tvUpdatePercentage.setVisibility(View.INVISIBLE);
        binding.tvUpdateSizeDetail.setVisibility(View.GONE);
        binding.progressUpdate.setIndeterminate(true);

        progressBinding = binding;
        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setView(binding.getRoot())
                .setCancelable(true)
                .setOnCancelListener(dialog -> checker.cancel())
                .setNegativeButton(R.string.cancel, (dialog, which) -> checker.cancel())
                .create();
        activeDialog.show();
    }

    private void showUpToDateDialog() {
        dismissActiveDialog();
        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_up_to_date_title)
                .setMessage(activity.getString(R.string.app_update_up_to_date_message, BuildConfig.VERSION_NAME))
                .setPositiveButton(android.R.string.ok, null)
                .create();
        activeDialog.show();
    }

    private void showCheckErrorDialog(@NonNull final String errorDetail) {
        dismissActiveDialog();
        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_error_title)
                .setMessage(activity.getString(R.string.app_update_check_error_message, errorDetail))
                .setPositiveButton(R.string.app_update_action_retry, (dialog, which) -> checkManually())
                .setNegativeButton(R.string.cancel, null)
                .create();
        activeDialog.show();
    }

    private void showUpdateAvailableDialog(
            @NonNull final AppUpdateInfo updateInfo,
            final boolean rememberDismissal) {
        dismissActiveDialog();
        final StringBuilder message = new StringBuilder();
        message.append(activity.getString(
                R.string.app_update_available_message,
                updateInfo.versionName(),
                BuildConfig.VERSION_NAME));
        if (updateInfo.sizeBytes() > 0L) {
            message.append("\n\n");
            message.append(activity.getString(
                    R.string.app_update_available_size,
                    Formatter.formatShortFileSize(activity, updateInfo.sizeBytes())));
        }
        if (updateInfo.changelog() != null) {
            message.append("\n\n");
            message.append(activity.getString(R.string.app_update_changelog_header));
            message.append('\n');
            message.append(updateInfo.changelog());
        }

        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_available_title)
                .setMessage(message.toString())
                .setPositiveButton(R.string.app_update_action_update, (dialog, which) -> {
                    preferences.clearDismissedAppUpdateVersionCode();
                    startDownload(updateInfo);
                })
                .setNegativeButton(R.string.app_update_action_later, (dialog, which) -> {
                    if (rememberDismissal) {
                        preferences.setDismissedAppUpdateVersionCode(updateInfo.versionCode());
                    }
                })
                .create();
        activeDialog.show();
    }

    private void startDownload(@NonNull final AppUpdateInfo updateInfo) {
        if (!isActivityUsable()) {
            return;
        }
        dismissActiveDialog();
        final DialogAppUpdateProgressBinding binding =
                DialogAppUpdateProgressBinding.inflate(LayoutInflater.from(activity));
        binding.tvUpdateStatus.setText(
                activity.getString(R.string.app_update_downloading, updateInfo.versionName()));
        binding.tvUpdatePercentage.setVisibility(View.INVISIBLE);
        binding.tvUpdateSizeDetail.setVisibility(View.GONE);
        binding.progressUpdate.setIndeterminate(true);

        progressBinding = binding;
        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setView(binding.getRoot())
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (dialog, which) -> downloader.cancel())
                .create();
        activeDialog.show();

        downloader.download(updateInfo, new AppUpdateDownloader.Listener() {
            @Override
            public void onProgress(final long downloadedBytes, final long totalBytes) {
                if (!isActivityUsable() || progressBinding == null) {
                    return;
                }
                if (totalBytes > 0L) {
                    final int percent = (int) Math.max(0L, Math.min(100L, (downloadedBytes * 100L) / totalBytes));
                    progressBinding.tvUpdatePercentage.setVisibility(View.VISIBLE);
                    progressBinding.tvUpdatePercentage.setText(
                            activity.getString(R.string.app_update_download_progress_percent, percent));
                    progressBinding.tvUpdateSizeDetail.setVisibility(View.VISIBLE);
                    progressBinding.tvUpdateSizeDetail.setText(activity.getString(
                            R.string.app_update_download_size_progress,
                            Formatter.formatShortFileSize(activity, downloadedBytes),
                            Formatter.formatShortFileSize(activity, totalBytes)));
                    if (progressBinding.progressUpdate.isIndeterminate()) {
                        progressBinding.progressUpdate.setIndeterminate(false);
                    }
                    progressBinding.progressUpdate.setProgressCompat(percent, false);
                } else if (downloadedBytes > 0L) {
                    progressBinding.tvUpdateSizeDetail.setVisibility(View.VISIBLE);
                    progressBinding.tvUpdateSizeDetail.setText(
                            Formatter.formatShortFileSize(activity, downloadedBytes));
                }
            }

            @Override
            public void onComplete(@NonNull final File apkFile) {
                if (!isActivityUsable()) {
                    return;
                }
                dismissActiveDialog();
                installOrRequestPermission(apkFile);
            }

            @Override
            public void onError(@NonNull final String errorMessage) {
                if (!isActivityUsable()) {
                    return;
                }
                dismissActiveDialog();
                showDownloadErrorDialog(updateInfo, errorMessage);
            }

            @Override
            public void onCancelled() {
                dismissActiveDialog();
            }
        });
    }

    private void showDownloadErrorDialog(
            @NonNull final AppUpdateInfo updateInfo,
            @NonNull final String errorDetail) {
        dismissActiveDialog();
        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_download_error_title)
                .setMessage(activity.getString(R.string.app_update_download_error_message, errorDetail))
                .setPositiveButton(R.string.app_update_action_retry, (dialog, which) -> startDownload(updateInfo))
                .setNegativeButton(R.string.cancel, null)
                .create();
        activeDialog.show();
    }

    private void installOrRequestPermission(@NonNull final File apkFile) {
        if (AppUpdateInstaller.canRequestPackageInstalls(activity)) {
            launchInstallerSafely(apkFile);
            return;
        }
        pendingInstallApkFile = apkFile;
        dismissActiveDialog();
        activeDialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.app_update_permission_title)
                .setMessage(R.string.app_update_permission_message)
                .setPositiveButton(R.string.app_update_permission_open_settings, (dialog, which) ->
                        unknownSourcesLauncher.launch(
                                AppUpdateInstaller.createUnknownAppSourcesSettingsIntent(activity)))
                .setNegativeButton(R.string.cancel, (dialog, which) -> pendingInstallApkFile = null)
                .create();
        activeDialog.show();
    }

    private void onReturnedFromUnknownSourcesSettings() {
        final File apkFile = pendingInstallApkFile;
        pendingInstallApkFile = null;
        if (apkFile != null
                && apkFile.isFile()
                && isActivityUsable()
                && AppUpdateInstaller.canRequestPackageInstalls(activity)) {
            launchInstallerSafely(apkFile);
        }
    }

    private void launchInstallerSafely(@NonNull final File apkFile) {
        try {
            AppUpdateInstaller.launchInstall(activity, apkFile);
        } catch (final ActivityNotFoundException | IllegalArgumentException exception) {
            dismissActiveDialog();
            activeDialog = new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.app_update_download_error_title)
                    .setMessage(activity.getString(
                            R.string.app_update_install_error_message,
                            exception.getMessage() != null ? exception.getMessage() : ""))
                    .setPositiveButton(android.R.string.ok, null)
                    .create();
            activeDialog.show();
        }
    }

    private boolean isActivityUsable() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private void dismissActiveDialog() {
        if (activeDialog != null && activeDialog.isShowing()) {
            activeDialog.dismiss();
        }
        activeDialog = null;
        progressBinding = null;
    }
}
