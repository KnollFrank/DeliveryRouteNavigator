package de.deliveryroutenavigator.organicmaps.downloader;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ExpandableListAdapter;
import android.widget.ExpandableListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.routing.RoutingController;
import app.organicmaps.sdk.util.StringUtils;
import de.deliveryroutenavigator.R;

abstract class BaseMapDownloadDialogFragment extends DialogFragment {

    static final String EXTRA_MISSING_MAPS = "MissingMaps";
    static final String EXTRA_WITH_TERRAIN = "WithTerrain";
    static final String EXTRA_FOR_ROUTING = "ForRouting";

    private static final String EXTRA_DOWNLOAD_SIZE = "DownloadSize";

    private static final String GROUP_NAME = "GroupName";
    private static final String GROUP_SIZE = "GroupSize";
    private static final String COUNTRY_NAME = "CountryName";

    final List<CountryItem> missingMaps = new ArrayList<>();
    String[] mapsArray = new String[0];
    boolean withTerrain;
    boolean forRouting = true;

    long downloadSize;
    boolean cancelRoute = true;
    boolean cancelled;

    void beforeDialogCreated(@NonNull final AlertDialog.Builder builder, @Nullable final Bundle savedInstanceState) {
    }

    void bindGroup(@NonNull final View view) {
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable final Bundle savedInstanceState) {
        parseArguments();
        final MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(requireActivity())
                .setCancelable(true)
                .setNegativeButton(android.R.string.cancel, null);
        beforeDialogCreated(builder, savedInstanceState);
        final View view = missingMaps.size() == 1 ? buildSingleMapView(missingMaps.get(0)) : buildMultipleMapView();
        builder.setView(view);
        return builder.create();
    }

    @Override
    public void onStart() {
        super.onStart();
        final AlertDialog dlg = (AlertDialog) getDialog();
        if (dlg == null) {
            return;
        }
        final View negativeButton = dlg.getButton(DialogInterface.BUTTON_NEGATIVE);
        if (negativeButton != null) {
            negativeButton.setOnClickListener(v -> {
                cancelled = true;
                dismiss();
            });
        }
    }

    @Override
    public void onDismiss(@NonNull final DialogInterface dialog) {
        if (cancelled && cancelRoute && forRouting) {
            RoutingController.get().cancel();
        }
        super.onDismiss(dialog);
    }

    void parseArguments() {
        final Bundle args = requireArguments();
        final String[] rawMaps = args.getStringArray(EXTRA_MISSING_MAPS);
        mapsArray = rawMaps != null ? rawMaps : new String[0];
        withTerrain = args.getBoolean(EXTRA_WITH_TERRAIN, false);
        forRouting = args.getBoolean(EXTRA_FOR_ROUTING, true);
        if (!args.containsKey(EXTRA_DOWNLOAD_SIZE)) {
            args.putLong(
                    EXTRA_DOWNLOAD_SIZE,
                    mapsArray.length == 0 ? 0L : MapManager.nativeGetRemainingDownloadSize(mapsArray, withTerrain));
        }
        downloadSize = args.getLong(EXTRA_DOWNLOAD_SIZE);
        missingMaps.clear();
        for (final String map : mapsArray) {
            missingMaps.add(CountryItem.fill(map));
        }
    }

    @NonNull
    View buildSingleMapView(@NonNull final CountryItem map) {
        @SuppressLint("InflateParams")
        final View countryView = View.inflate(requireActivity(), R.layout.dialog_map_download_single, null);
        ((TextView) countryView.findViewById(R.id.tv_title)).setText(map.name);

        final TextView sizeView = countryView.findViewById(R.id.tv_size);
        sizeView.setText(StringUtils.getFileSizeString(requireContext(), downloadSize));
        final ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) sizeView.getLayoutParams();
        lp.setMarginEnd(0);
        sizeView.setLayoutParams(lp);
        return countryView;
    }

    @NonNull
    View buildMultipleMapView() {
        @SuppressLint("InflateParams")
        final View countriesView = View.inflate(requireActivity(), R.layout.dialog_map_download_multiple, null);

        final ExpandableListView listView = countriesView.findViewById(R.id.items_frame);
        if (missingMaps.isEmpty()) {
            cancelRoute = false;
            listView.setVisibility(View.GONE);
            countriesView.findViewById(R.id.divider_top).setVisibility(View.GONE);
            countriesView.findViewById(R.id.divider_bottom).setVisibility(View.GONE);
            return countriesView;
        }

        listView.setAdapter(buildAdapter());
        listView.setChildDivider(new ColorDrawable(requireContext().getColor(android.R.color.transparent)));
        listView.post(() -> {
            final int width = listView.getWidth();
            final int indicatorWidth = getResources().getDimensionPixelSize(R.dimen.dialog_map_indicator_width);
            listView.setIndicatorBoundsRelative(Math.max(0, width - indicatorWidth), width);
        });
        return countriesView;
    }

    private ExpandableListAdapter buildAdapter() {
        final List<Map<String, String>> countries = new ArrayList<>();
        for (final CountryItem item : missingMaps) {
            final Map<String, String> data = new HashMap<>();
            data.put(COUNTRY_NAME, item.name);
            countries.add(data);
        }

        final Map<String, String> group = new HashMap<>();
        group.put(GROUP_NAME, getString(R.string.downloader_status_maps) + " (" + missingMaps.size() + ") ");
        group.put(GROUP_SIZE, StringUtils.getFileSizeString(requireContext(), downloadSize));

        final List<Map<String, String>> groups = new ArrayList<>();
        groups.add(group);

        final List<List<Map<String, String>>> children = new ArrayList<>();
        children.add(countries);

        return new DisabledChildSimpleExpandableListAdapter(
                requireActivity(),
                groups,
                R.layout.item_map_download_group,
                R.layout.item_map_download_group,
                new String[]{GROUP_NAME, GROUP_SIZE},
                new int[]{R.id.tv_title, R.id.tv_size},
                children,
                R.layout.item_map_download,
                new String[]{COUNTRY_NAME},
                new int[]{R.id.tv_title}) {
            @Override
            public View getGroupView(final int groupPosition,
                                     final boolean isExpanded,
                                     final View convertView,
                                     final ViewGroup parent) {
                final View res = super.getGroupView(groupPosition, isExpanded, convertView, parent);
                bindGroup(res);
                return res;
            }
        };
    }
}
