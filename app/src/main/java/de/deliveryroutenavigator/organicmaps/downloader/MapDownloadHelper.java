package de.deliveryroutenavigator.organicmaps.downloader;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;
import androidx.core.util.Consumer;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.util.ConnectionState;
import de.deliveryroutenavigator.R;

public final class MapDownloadHelper {

    private static WeakReference<AlertDialog> currentErrorDialog;

    private MapDownloadHelper() {
    }

    @StringRes
    public static int getErrorMessageRes(final int errorCode) {
        return switch (errorCode) {
            case CountryItem.ERROR_OOM -> R.string.downloader_error_oom;
            case CountryItem.ERROR_NO_INTERNET -> R.string.downloader_error_no_internet;
            default -> R.string.downloader_error_unknown;
        };
    }

    public static void showError(@NonNull final Context context,
                                 @NonNull final MapManager.StorageCallbackData errorData,
                                 @Nullable final Consumer<Boolean> dialogClickListener) {
        if (!MapManager.isAutoRetryFailed()) {
            return;
        }
        showErrorDialog(context, errorData, dialogClickListener);
    }

    public static void showErrorDialog(@NonNull final Context context,
                                       @NonNull final MapManager.StorageCallbackData errorData,
                                       @Nullable final Consumer<Boolean> dialogClickListener) {
        if (currentErrorDialog != null) {
            final AlertDialog existing = currentErrorDialog.get();
            if (existing != null && existing.isShowing()) {
                return;
            }
        }

        final AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.country_status_download_failed)
                .setMessage(getErrorMessageRes(errorData.errorCode))
                .setNegativeButton(android.R.string.cancel, (d, which) -> {
                    currentErrorDialog = null;
                    if (dialogClickListener != null) {
                        dialogClickListener.accept(false);
                    }
                })
                .setPositiveButton(R.string.downloader_retry, (d, which) -> {
                    currentErrorDialog = null;
                    warnOn3g(context, errorData.countryId, () -> {
                        MapManager.retryDownload(errorData.countryId);
                        if (dialogClickListener != null) {
                            dialogClickListener.accept(true);
                        }
                    });
                })
                .create();
        dialog.setCanceledOnTouchOutside(false);
        dialog.show();
        currentErrorDialog = new WeakReference<>(dialog);
    }

    private static void showNoSpaceDialog(@NonNull final Context context) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.downloader_no_space_title)
                .setMessage(R.string.downloader_no_space_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private static boolean warnOn3gInternal(@NonNull final Context context,
                                            @NonNull final Runnable onAcceptListener) {
        if (MapManager.nativeIsDownloadOn3gEnabled() || !ConnectionState.INSTANCE.isMobileConnected()) {
            onAcceptListener.run();
            return false;
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.download_over_mobile_header)
                .setMessage(R.string.download_over_mobile_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dlg, which) -> {
                    MapManager.nativeEnableDownloadOn3g();
                    onAcceptListener.run();
                })
                .show();
        return true;
    }

    public static boolean warnOn3gUpdate(@NonNull final Context context,
                                         @Nullable final String countryId,
                                         @NonNull final Runnable onAcceptListener) {
        if (countryId != null && !countryId.isEmpty() && !MapManager.nativeHasSpaceToUpdate(countryId)) {
            showNoSpaceDialog(context);
            return true;
        }
        return warnOn3gInternal(context, onAcceptListener);
    }

    public static boolean warnOn3g(@NonNull final Context context,
                                   @Nullable final String countryId,
                                   @NonNull final Runnable onAcceptListener) {
        if (countryId != null && !countryId.isEmpty() && !MapManager.nativeHasSpaceToDownloadCountry(countryId)) {
            showNoSpaceDialog(context);
            return true;
        }
        return warnOn3gInternal(context, onAcceptListener);
    }

    public static boolean warnOn3g(@NonNull final Context context,
                                   final long size,
                                   @NonNull final Runnable onAcceptListener) {
        if (!MapManager.nativeHasSpaceToDownloadAmount(size)) {
            showNoSpaceDialog(context);
            return true;
        }
        return warnOn3gInternal(context, onAcceptListener);
    }

    public static void startDownloads(@NonNull final String[] countries, final boolean withTerrain) {
        final List<String> toDownload = new ArrayList<>();
        for (final String countryId : countries) {
            if (MapManager.nativeHasLatestVersion(countryId)) {
                continue;
            }
            final CountryItem item = CountryItem.fill(countryId);
            switch (item.status) {
                case CountryItem.STATUS_ENQUEUED,
                     CountryItem.STATUS_PROGRESS,
                     CountryItem.STATUS_APPLYING -> {
                    // Already downloading or queued.
                }
                case CountryItem.STATUS_UPDATABLE -> MapManager.startUpdate(countryId);
                case CountryItem.STATUS_FAILED -> MapManager.retryDownload(countryId);
                default -> toDownload.add(countryId);
            }
        }
        if (!toDownload.isEmpty()) {
            MapManager.startDownload(toDownload.toArray(new String[0]), withTerrain);
        }
    }
}
