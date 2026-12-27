package de.deliveryroutenavigator.organicmaps.downloader;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Pair;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.FragmentFactory;
import androidx.fragment.app.FragmentManager;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import de.deliveryroutenavigator.R;

public class MapDownloadPromptDialogFragment extends BaseMapDownloadDialogFragment {

    public static final String TAG = MapDownloadPromptDialogFragment.class.getSimpleName();
    public static final String REQUEST_KEY_DOWNLOAD_DISMISSED = "request_key_map_download_prompt_dismissed";

    private static final String EXTRA_RESULT_CODE = "RouterResultCode";
    private static final String EXTRA_LOCATION_ACTIVE = "LocationActive";
    private static final String EXTRA_CUSTOM_TITLE = "CustomTitle";
    private static final String EXTRA_CUSTOM_MESSAGE = "CustomMessage";

    private int resultCode;
    private boolean locationActive;
    private String message;
    private boolean needMoreMaps;

    @Override
    void beforeDialogCreated(@NonNull final AlertDialog.Builder builder, @Nullable final Bundle savedInstanceState) {
        super.beforeDialogCreated(builder, savedInstanceState);

        final Context context = requireContext();
        final String title;
        final int cancelBtnResId;
        final boolean downloadable;

        if (forRouting) {
            final RoutingResultCodesHelper.ResourcesHolder resHolder =
                    RoutingResultCodesHelper.getDialogTitleSubtitle(
                            context, locationActive, resultCode, missingMaps.size());
            final Pair<String, String> titleMessage = resHolder.getTitleMessage();
            title = titleMessage.first;
            message = titleMessage.second;
            downloadable = RoutingResultCodesHelper.isDownloadable(resultCode, missingMaps.size());
            needMoreMaps = RoutingResultCodesHelper.isMoreMapsNeeded(resultCode);
            cancelBtnResId = needMoreMaps ? R.string.later : resHolder.getCancelBtnResId();
        } else {
            final Bundle args = requireArguments();
            title = args.getString(EXTRA_CUSTOM_TITLE, context.getString(R.string.initial_map_download_title));
            message = args.getString(EXTRA_CUSTOM_MESSAGE, context.getString(R.string.initial_map_download_message));
            downloadable = !missingMaps.isEmpty();
            needMoreMaps = false;
            cancelBtnResId = R.string.later;
        }

        if (!TextUtils.isEmpty(title)) {
            final int horizontalPadding = getResources().getDimensionPixelSize(R.dimen.dialog_map_padding_horizontal);
            final int topPadding = getResources().getDimensionPixelSize(R.dimen.dialog_map_title_top_padding);
            final int bottomPadding = getResources().getDimensionPixelSize(R.dimen.dialog_map_title_bottom_padding);
            final TextView titleView = new TextView(context);
            titleView.setText(title);
            titleView.setPaddingRelative(horizontalPadding, topPadding, horizontalPadding, bottomPadding);
            titleView.setTextSize(18);
            titleView.setMaxLines(4);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            titleView.setTypeface(null, Typeface.BOLD);
            builder.setCustomTitle(titleView);
        }

        builder.setNegativeButton(cancelBtnResId, null);
        if (downloadable) {
            builder.setPositiveButton(R.string.download, null);
        }
    }

    private View addMessage(@NonNull final View frame) {
        final TextView messageView = frame.findViewById(R.id.tv_message);
        if (TextUtils.isEmpty(message)) {
            messageView.setVisibility(View.GONE);
        } else {
            messageView.setText(message);
            messageView.setVisibility(View.VISIBLE);
        }
        return frame;
    }

    @Override
    public void onDismiss(@NonNull final DialogInterface dialog) {
        if (cancelled && mapsArray.length > 0 && isAdded()) {
            final Bundle result = new Bundle();
            result.putStringArray(EXTRA_MISSING_MAPS, mapsArray);
            getParentFragmentManager().setFragmentResult(REQUEST_KEY_DOWNLOAD_DISMISSED, result);
        }
        // Dismissing a missing-maps prompt keeps planning; only a found route can be started.
        if (needMoreMaps && cancelled) {
            cancelled = false;
        }
        super.onDismiss(dialog);
    }

    @NonNull
    @Override
    View buildSingleMapView(@NonNull final CountryItem map) {
        return addMessage(super.buildSingleMapView(map));
    }

    @NonNull
    @Override
    View buildMultipleMapView() {
        return addMessage(super.buildMultipleMapView());
    }

    private void startDownload() {
        if (missingMaps.isEmpty()) {
            dismiss();
            return;
        }

        final long requiredBytes = MapManager.nativeGetDownloadSize(mapsArray, withTerrain);
        MapDownloadHelper.warnOn3g(requireActivity(), requiredBytes, () -> {
            // The mobile-data confirmation may outlive this dialog fragment.
            if (!isAdded()) {
                return;
            }
            final FragmentManager manager = getParentFragmentManager();
            if (manager.isStateSaved() || manager.isDestroyed()) {
                return;
            }
            if (manager.findFragmentByTag(MapDownloadProgressDialogFragment.TAG) == null) {
                final MapDownloadProgressDialogFragment downloader =
                        MapDownloadProgressDialogFragment.create(
                                manager.getFragmentFactory(),
                                requireContext().getApplicationContext(),
                                mapsArray,
                                withTerrain,
                                forRouting);
                downloader.show(manager, MapDownloadProgressDialogFragment.TAG);
            }
            cancelled = false;
            dismiss();
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        final AlertDialog dlg = (AlertDialog) getDialog();
        if (dlg == null) {
            return;
        }
        final Button button = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button != null) {
            button.setOnClickListener(v -> startDownload());
        }
    }

    @Override
    public void onCancel(@NonNull final DialogInterface dialog) {
        cancelled = true;
        super.onCancel(dialog);
    }

    @Override
    void parseArguments() {
        super.parseArguments();
        final Bundle args = requireArguments();
        resultCode = args.getInt(EXTRA_RESULT_CODE);
        locationActive = args.getBoolean(EXTRA_LOCATION_ACTIVE);
    }

    @NonNull
    public static MapDownloadPromptDialogFragment forRoutingError(@NonNull final FragmentFactory factory,
                                                                  @NonNull final Context context,
                                                                  final int resultCode,
                                                                  @Nullable final String[] missingMaps,
                                                                  final boolean isLocationActive) {
        final Bundle args = new Bundle();
        args.putInt(EXTRA_RESULT_CODE, resultCode);
        args.putBoolean(EXTRA_LOCATION_ACTIVE, isLocationActive);
        args.putStringArray(EXTRA_MISSING_MAPS, missingMaps != null ? missingMaps : new String[0]);
        args.putBoolean(EXTRA_WITH_TERRAIN, false);
        args.putBoolean(EXTRA_FOR_ROUTING, true);
        final MapDownloadPromptDialogFragment fragment = (MapDownloadPromptDialogFragment) factory.instantiate(
                context.getClassLoader(), MapDownloadPromptDialogFragment.class.getName());
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    public static MapDownloadPromptDialogFragment forInitialMap(@NonNull final FragmentFactory factory,
                                                                @NonNull final Context context,
                                                                @NonNull final String countryId) {
        final Bundle args = new Bundle();
        args.putStringArray(EXTRA_MISSING_MAPS, new String[]{countryId});
        args.putBoolean(EXTRA_WITH_TERRAIN, true);
        args.putBoolean(EXTRA_FOR_ROUTING, false);
        args.putString(EXTRA_CUSTOM_TITLE, context.getString(R.string.initial_map_download_title));
        args.putString(EXTRA_CUSTOM_MESSAGE, context.getString(R.string.initial_map_download_message));
        final MapDownloadPromptDialogFragment fragment = (MapDownloadPromptDialogFragment) factory.instantiate(
                context.getClassLoader(), MapDownloadPromptDialogFragment.class.getName());
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    public static MapDownloadPromptDialogFragment forRouteMissingMaps(@NonNull final FragmentFactory factory,
                                                                      @NonNull final Context context,
                                                                      @NonNull final String[] missingMaps) {
        final Bundle args = new Bundle();
        args.putStringArray(EXTRA_MISSING_MAPS, missingMaps);
        args.putBoolean(EXTRA_WITH_TERRAIN, false);
        args.putBoolean(EXTRA_FOR_ROUTING, false);
        args.putString(EXTRA_CUSTOM_TITLE, context.getString(R.string.routing_download_maps_along));
        args.putString(EXTRA_CUSTOM_MESSAGE, context.getString(R.string.route_missing_maps_message));
        final MapDownloadPromptDialogFragment fragment = (MapDownloadPromptDialogFragment) factory.instantiate(
                context.getClassLoader(), MapDownloadPromptDialogFragment.class.getName());
        fragment.setArguments(args);
        return fragment;
    }

    @NonNull
    public static String[] extractMissingMaps(@NonNull final Bundle result) {
        final String[] maps = result.getStringArray(EXTRA_MISSING_MAPS);
        return maps != null ? maps : new String[0];
    }
}
