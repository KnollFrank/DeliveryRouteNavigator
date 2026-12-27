package de.deliveryroutenavigator.organicmaps.downloader;

import android.content.Context;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentFactory;

import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.routing.RoutingController;
import de.deliveryroutenavigator.R;

public class MapDownloadProgressDialogFragment extends BaseMapDownloadDialogFragment {

    public static final String TAG = MapDownloadProgressDialogFragment.class.getSimpleName();
    public static final String REQUEST_KEY_DOWNLOAD_COMPLETED = "request_key_map_download_completed";
    public static final String REQUEST_KEY_DOWNLOAD_CANCELLED = "request_key_map_download_cancelled";

    private final Set<String> maps = new HashSet<>();
    private int subscribeSlot;
    private WeakReference<CircularProgressIndicator> progressIndicatorRef;
    private WeakReference<TextView> statusTextRef;

    @Override
    void beforeDialogCreated(@NonNull final AlertDialog.Builder builder, @Nullable final Bundle savedInstanceState) {
        super.beforeDialogCreated(builder, savedInstanceState);
        builder.setTitle(R.string.downloading);

        maps.clear();
        mapsArray = new String[missingMaps.size()];
        for (int i = 0; i < missingMaps.size(); i++) {
            final CountryItem item = missingMaps.get(i);
            maps.add(item.id);
            mapsArray[i] = item.id;
        }

        if (savedInstanceState == null) {
            MapDownloadHelper.startDownloads(mapsArray, withTerrain);
        }
    }

    @NonNull
    private View setupFrame(@NonNull final View frame) {
        frame.findViewById(R.id.tv_message).setVisibility(View.GONE);
        return frame;
    }

    @NonNull
    @Override
    View buildSingleMapView(@NonNull final CountryItem map) {
        final View res = setupFrame(super.buildSingleMapView(map));
        bindGroup(res);
        return res;
    }

    @NonNull
    @Override
    View buildMultipleMapView() {
        return setupFrame(super.buildMultipleMapView());
    }

    private void updateProgressUi() {
        final CircularProgressIndicator indicator =
                progressIndicatorRef != null ? progressIndicatorRef.get() : null;
        final TextView statusText = statusTextRef != null ? statusTextRef.get() : null;
        if (indicator == null && statusText == null) {
            return;
        }

        final long[] bytes = MapManager.getOverallProgressBytes(mapsArray);
        final long downloaded = bytes[0];
        final long total = bytes[1];
        final int progress = total == 0 ? 0 : (int) Math.min(100, Math.round(100.0 * downloaded / total));

        if (indicator != null) {
            if (total == 0 || downloaded == 0) {
                if (!indicator.isIndeterminate()) {
                    indicator.setVisibility(View.INVISIBLE);
                    indicator.setIndeterminate(true);
                    indicator.setVisibility(View.VISIBLE);
                }
            } else {
                indicator.setProgressCompat(progress, true);
            }
        }

        if (statusText != null && isAdded()) {
            if (total == 0 || downloaded == 0) {
                statusText.setText(R.string.downloader_queued);
            } else {
                statusText.setText(getString(R.string.download_percent, progress));
            }
        }
    }

    @Override
    void bindGroup(@NonNull final View view) {
        final CircularProgressIndicator indicator = view.findViewById(R.id.progress_indicator);
        final TextView statusText = view.findViewById(R.id.tv_size);
        indicator.setVisibility(View.VISIBLE);
        progressIndicatorRef = new WeakReference<>(indicator);
        statusTextRef = new WeakReference<>(statusText);
        updateProgressUi();
    }

    @Override
    public void onDismiss(@NonNull final DialogInterface dialog) {
        if (cancelled) {
            for (final String item : maps) {
                MapManager.cancel(item, withTerrain);
            }
            if (isAdded() && mapsArray.length > 0) {
                final Bundle result = new Bundle();
                result.putStringArray(EXTRA_MISSING_MAPS, mapsArray);
                getParentFragmentManager().setFragmentResult(REQUEST_KEY_DOWNLOAD_CANCELLED, result);
            }
        }
        super.onDismiss(dialog);
    }

    @Override
    public void onStart() {
        super.onStart();
        setCancelable(false);

        maps.removeIf(MapManager::nativeHasLatestVersion);
        if (finishIfComplete()) {
            return;
        }

        updateProgressUi();
        subscribeSlot = MapManager.nativeSubscribe(new MapManager.StorageCallback() {
            @Override
            public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
                boolean relevant = false;
                for (final MapManager.StorageCallbackData item : data) {
                    if (!maps.contains(item.countryId)) {
                        continue;
                    }
                    relevant = true;
                    if (MapManager.nativeHasLatestVersion(item.countryId)) {
                        maps.remove(item.countryId);
                        if (finishIfComplete()) {
                            return;
                        }
                    } else if (item.newStatus == CountryItem.STATUS_FAILED && isAdded()) {
                        MapDownloadHelper.showError(requireContext(), item, retry -> {
                            if (!retry && isAdded()) {
                                cancelled = true;
                                dismissAllowingStateLoss();
                            }
                        });
                    }
                }
                if (relevant) {
                    updateProgressUi();
                }
            }

            @Override
            public void onProgress(final String countryId, final MapManager.Progress progress) {
                if (progress.getTotalBytes() == 0) {
                    return;
                }
                if (maps.contains(countryId)) {
                    updateProgressUi();
                }
            }
        });
    }

    private boolean finishIfComplete() {
        if (!maps.isEmpty()) {
            return false;
        }
        cancelled = false;
        if (forRouting) {
            RoutingController.get().checkAndBuildRoute();
        }
        if (isAdded()) {
            getParentFragmentManager().setFragmentResult(REQUEST_KEY_DOWNLOAD_COMPLETED, new Bundle());
        }
        dismissAllowingStateLoss();
        return true;
    }

    @Override
    public void onStop() {
        super.onStop();
        if (subscribeSlot != 0) {
            MapManager.nativeUnsubscribe(subscribeSlot);
            subscribeSlot = 0;
        }
    }

    @NonNull
    public static MapDownloadProgressDialogFragment create(@NonNull final FragmentFactory factory,
                                                           @NonNull final Context context,
                                                           @NonNull final String[] missingMaps,
                                                           final boolean withTerrain,
                                                           final boolean forRouting) {
        final Bundle args = new Bundle();
        args.putStringArray(EXTRA_MISSING_MAPS, missingMaps);
        args.putBoolean(EXTRA_WITH_TERRAIN, withTerrain);
        args.putBoolean(EXTRA_FOR_ROUTING, forRouting);
        final MapDownloadProgressDialogFragment fragment = (MapDownloadProgressDialogFragment) factory.instantiate(
                context.getClassLoader(), MapDownloadProgressDialogFragment.class.getName());
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    public static String[] extractMissingMaps(@NonNull final Bundle result) {
        final String[] maps = result.getStringArray(EXTRA_MISSING_MAPS);
        return maps != null ? maps : new String[0];
    }
}
