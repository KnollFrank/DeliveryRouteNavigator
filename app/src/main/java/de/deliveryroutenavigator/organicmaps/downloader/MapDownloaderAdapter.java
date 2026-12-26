package de.deliveryroutenavigator.organicmaps.downloader;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.location.Location;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.AttrRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.CircularProgressIndicator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.routing.RoutingController;
import app.organicmaps.sdk.util.StringUtils;
import de.deliveryroutenavigator.R;

class MapDownloaderAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    enum CatalogState {
        NOT_FILTERED,
        LOADING,
        LOADED,
        FAILED
    }

    record GroupSummary(int downloadedCount, int totalCount, long displaySizeBytes, int status) {
    }

    interface Host {
        void onHierarchyChanged();

        void onClearSearchQuery();

        void onPlaceholderChanged(boolean isEmpty, boolean isSearchMode);
    }

    private static final int TYPE_COUNTRY = 0;
    private static final int TYPE_HEADER = 1;

    private final Activity activity;
    private final RecyclerView recyclerView;
    private final LocationHelper locationHelper;
    private final Host host;

    private boolean myMapsMode = true;
    private boolean searchResultsMode;
    @Nullable
    private String searchQuery;
    @NonNull
    private CatalogState catalogState = CatalogState.NOT_FILTERED;
    @Nullable
    private ServerMapCatalog serverCatalog;
    @Nullable
    private List<CountryItem> unfilteredSearchResults;

    private final List<GenericItem> itemsAndHeaders = new ArrayList<>();
    private final List<CountryItem> items = new ArrayList<>();
    private final Map<String, List<CountryItem>> countryIndex = new HashMap<>();
    private final Deque<PathEntry> path = new ArrayDeque<>();

    private int listenerSlot;

    private final OnBackPressedCallback backPressedCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            goUpwards();
            setEnabled(canGoUpwards());
        }
    };

    private final MapManager.StorageCallback storageCallback = new MapManager.StorageCallback() {
        @Override
        public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
            for (final MapManager.StorageCallbackData item : data) {
                if (item.isLeafNode && item.newStatus == CountryItem.STATUS_FAILED) {
                    MapDownloadHelper.showError(activity, item, null);
                    break;
                }
            }

            for (final MapManager.StorageCallbackData item : data) {
                final List<CountryItem> countries = countryIndex.get(item.countryId);
                if (countries == null) {
                    continue;
                }
                for (final CountryItem country : countries) {
                    country.update();
                }
                rebindVisibleItem(item.countryId);
            }
        }

        @Override
        public void onProgress(final String countryId, final MapManager.Progress progress) {
            final List<CountryItem> countries = countryIndex.get(countryId);
            if (countries == null) {
                return;
            }
            for (final CountryItem country : countries) {
                country.updateProgress(progress);
            }
            rebindVisibleItem(countryId);
        }
    };

    private record GenericItem(@Nullable String headerText, @Nullable CountryItem item) {
    }

    private record PathEntry(CountryItem item, boolean myMapsMode, int topPosition, int topOffset) {
    }

    MapDownloaderAdapter(@NonNull final Activity activity,
                         @NonNull final RecyclerView recyclerView,
                         @NonNull final LocationHelper locationHelper,
                         @NonNull final Host host) {
        this.activity = activity;
        this.recyclerView = recyclerView;
        this.locationHelper = locationHelper;
        this.host = host;
    }

    void attach() {
        if (listenerSlot == 0) {
            listenerSlot = MapManager.nativeSubscribe(storageCallback);
        }
    }

    void detach() {
        if (listenerSlot != 0) {
            MapManager.nativeUnsubscribe(listenerSlot);
            listenerSlot = 0;
        }
    }

    @NonNull
    OnBackPressedCallback getBackPressedCallback() {
        return backPressedCallback;
    }

    boolean isMyMapsMode() {
        return myMapsMode;
    }

    boolean isSearchResultsMode() {
        return searchResultsMode;
    }

    boolean canGoUpwards() {
        return !path.isEmpty();
    }

    @NonNull
    String getCurrentRootId() {
        return canGoUpwards() ? path.peek().item.id : CountryItem.getRootId();
    }

    @Nullable
    String getCurrentRootName() {
        return canGoUpwards() ? path.peek().item.name : null;
    }

    void setAvailableMapsMode() {
        final CountryItem currentItem = canGoUpwards()
                ? path.peek().item
                : CountryItem.fill(CountryItem.getRootId());
        goDeeper(currentItem, false);
        myMapsMode = false;
        refreshData();
        host.onHierarchyChanged();
    }

    void setServerCatalogState(@NonNull final CatalogState state, @Nullable final ServerMapCatalog catalog) {
        catalogState = state;
        serverCatalog = catalog;
        if (searchResultsMode && unfilteredSearchResults != null) {
            applyFilteredSearchResults(unfilteredSearchResults);
        } else {
            refreshData();
        }
    }

    void refreshData() {
        items.clear();
        final String parent = getCurrentRootId();
        if (!myMapsMode && (catalogState == CatalogState.LOADING || catalogState == CatalogState.FAILED)) {
            processData();
            return;
        }
        boolean hasLocation = false;
        double lat = 0.0;
        double lon = 0.0;

        if (!myMapsMode && CountryItem.isRoot(parent)) {
            final Location loc = locationHelper.getSavedLocation();
            hasLocation = loc != null;
            if (hasLocation) {
                lat = loc.getLatitude();
                lon = loc.getLongitude();
            }
        }

        MapManager.nativeListItems(parent, lat, lon, hasLocation, myMapsMode, items);
        if (!myMapsMode && catalogState == CatalogState.LOADED && serverCatalog != null) {
            items.removeIf(item -> !serverCatalog.isVisibleNode(item.id));
        }
        processData();
    }

    void setSearchResultsMode(@NonNull final Collection<CountryItem> results, @NonNull final String query) {
        searchResultsMode = true;
        searchQuery = StringUtils.toLowerCase(query);
        unfilteredSearchResults = new ArrayList<>(results);
        applyFilteredSearchResults(unfilteredSearchResults);
    }

    private void applyFilteredSearchResults(@NonNull final Collection<CountryItem> results) {
        items.clear();
        for (final CountryItem item : results) {
            if (isVisibleInSearch(item)) {
                items.add(item);
            }
        }
        processData();
    }

    private boolean isVisibleInSearch(@NonNull final CountryItem item) {
        if (catalogState == CatalogState.NOT_FILTERED) {
            return true;
        }
        if (item.present) {
            return true;
        }
        return catalogState == CatalogState.LOADED
                && serverCatalog != null
                && serverCatalog.isVisibleNode(item.id);
    }

    void resetSearchResultsMode() {
        searchResultsMode = false;
        searchQuery = null;
        unfilteredSearchResults = null;
        refreshData();
    }

    boolean goUpwards() {
        if (!canGoUpwards()) {
            return false;
        }
        final PathEntry entry = path.pop();
        myMapsMode = entry.myMapsMode;
        backPressedCallback.setEnabled(canGoUpwards());
        refreshData();

        final RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (lm instanceof LinearLayoutManager linearLayoutManager) {
            linearLayoutManager.scrollToPositionWithOffset(entry.topPosition, entry.topOffset);
        }
        host.onHierarchyChanged();
        return true;
    }

    private void goDeeper(@NonNull final CountryItem child, final boolean refresh) {
        final RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        int position = 0;
        int offset = 0;
        if (lm instanceof LinearLayoutManager linearLayoutManager) {
            position = linearLayoutManager.findFirstVisibleItemPosition();
            if (position > RecyclerView.NO_POSITION) {
                final View firstView = linearLayoutManager.findViewByPosition(position);
                offset = firstView != null ? firstView.getTop() : 0;
            } else {
                position = 0;
            }
        }

        final boolean wasEmpty = path.isEmpty();
        path.push(new PathEntry(child, myMapsMode, position, offset));
        myMapsMode &= (!searchResultsMode || child.childCount > 0);
        backPressedCallback.setEnabled(true);

        if (wasEmpty) {
            host.onClearSearchQuery();
        }
        if (lm != null) {
            lm.scrollToPosition(0);
        }
        if (!refresh) {
            return;
        }

        if (searchResultsMode) {
            resetSearchResultsMode();
        } else {
            refreshData();
        }
        host.onHierarchyChanged();
    }

    private void processData() {
        if (!searchResultsMode) {
            Collections.sort(items);
        }
        collectHeaders();

        countryIndex.clear();
        for (final CountryItem ci : items) {
            countryIndex.computeIfAbsent(ci.id, ignored -> new ArrayList<>()).add(ci);
        }

        host.onPlaceholderChanged(items.isEmpty(), searchResultsMode);
        notifyDataSetChanged();
    }

    private void collectHeaders() {
        itemsAndHeaders.clear();
        int headerId = 0;
        int prevCategory = -1;

        for (final CountryItem ci : items) {
            if (!searchResultsMode) {
                switch (ci.category) {
                    case CountryItem.CATEGORY_NEAR_ME -> {
                        if (ci.category != prevCategory) {
                            headerId = CountryItem.CATEGORY_NEAR_ME;
                            itemsAndHeaders.add(new GenericItem(
                                    activity.getString(R.string.downloader_near_me_subtitle), null));
                            prevCategory = ci.category;
                        }
                    }
                    case CountryItem.CATEGORY_DOWNLOADED -> {
                        if (ci.category != prevCategory) {
                            headerId = CountryItem.CATEGORY_DOWNLOADED;
                            itemsAndHeaders.add(new GenericItem(
                                    activity.getString(R.string.downloader_downloaded_subtitle), null));
                            prevCategory = ci.category;
                        }
                    }
                    default -> {
                        final int prevHeader = headerId;
                        if (!TextUtils.isEmpty(ci.name)) {
                            headerId = CountryItem.CATEGORY_AVAILABLE + Character.toUpperCase(ci.name.charAt(0));
                            if (headerId != prevHeader) {
                                itemsAndHeaders.add(new GenericItem(
                                        StringUtils.toUpperCase(ci.name.substring(0, 1)), null));
                            }
                        }
                        prevCategory = ci.category;
                    }
                }
                ci.headerId = headerId;
            }
            itemsAndHeaders.add(new GenericItem(null, ci));
        }
    }

    private void rebindVisibleItem(@NonNull final String countryId) {
        final RecyclerView.LayoutManager lm = recyclerView.getLayoutManager();
        if (!(lm instanceof LinearLayoutManager linearLayoutManager)) {
            return;
        }
        final int first = linearLayoutManager.findFirstVisibleItemPosition();
        final int last = linearLayoutManager.findLastVisibleItemPosition();
        if (first == RecyclerView.NO_POSITION || last == RecyclerView.NO_POSITION) {
            return;
        }
        for (int i = first; i <= last; i++) {
            final RecyclerView.ViewHolder vh = recyclerView.findViewHolderForAdapterPosition(i);
            if (vh instanceof CountryViewHolder countryVh
                    && countryVh.currentItem != null
                    && countryId.equals(countryVh.currentItem.id)) {
                countryVh.bind(countryVh.currentItem);
            }
        }
    }

    @Override
    public int getItemViewType(final int position) {
        return itemsAndHeaders.get(position).item != null ? TYPE_COUNTRY : TYPE_HEADER;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_COUNTRY) {
            return new CountryViewHolder(inflater.inflate(R.layout.item_downloader_country, parent, false));
        }
        return new HeaderViewHolder(inflater.inflate(R.layout.item_downloader_header, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, final int position) {
        final GenericItem entry = itemsAndHeaders.get(position);
        if (holder instanceof CountryViewHolder countryVh && entry.item != null) {
            countryVh.bind(entry.item);
        } else if (holder instanceof HeaderViewHolder headerVh && entry.headerText != null) {
            headerVh.bind(entry.headerText);
        }
    }

    @Override
    public int getItemCount() {
        return itemsAndHeaders.size();
    }

    @Nullable
    private GroupSummary getHostedGroupSummaryIfApplicable(@NonNull final CountryItem item) {
        if (myMapsMode || !item.isExpandable() || catalogState != CatalogState.LOADED || serverCatalog == null) {
            return null;
        }
        return computeHostedGroupSummary(serverCatalog, item.id);
    }

    @Nullable
    static GroupSummary computeHostedGroupSummary(@NonNull final ServerMapCatalog catalog,
                                                  @NonNull final String groupId) {
        final List<String> leafIds = catalog.getHostedLeafIds(groupId);
        if (leafIds.isEmpty()) {
            return null;
        }
        int downloadedCount = 0;
        boolean hasInProgress = false;
        boolean hasFailed = false;
        boolean hasUpdatable = false;
        long downloadedSizeBytes = 0L;
        long downloadSizeBytes = 0L;

        for (final String leafId : leafIds) {
            final CountryItem leaf = CountryItem.fill(leafId);
            if (leaf.status == CountryItem.STATUS_DONE) {
                downloadedCount++;
                downloadedSizeBytes += leaf.size;
            } else {
                final long leafSize = leaf.downloadSize > 0
                        ? leaf.downloadSize
                        : Math.max(0L, catalog.getSizeForNode(leafId));
                downloadSizeBytes += leafSize;
                if (leaf.status == CountryItem.STATUS_PROGRESS
                        || leaf.status == CountryItem.STATUS_APPLYING
                        || leaf.status == CountryItem.STATUS_ENQUEUED) {
                    hasInProgress = true;
                } else if (leaf.status == CountryItem.STATUS_FAILED) {
                    hasFailed = true;
                } else if (leaf.status == CountryItem.STATUS_UPDATABLE) {
                    hasUpdatable = true;
                    if (leaf.present) {
                        downloadedCount++;
                    }
                }
            }
        }

        final int status;
        if (hasInProgress) {
            status = CountryItem.STATUS_PROGRESS;
        } else if (hasFailed) {
            status = CountryItem.STATUS_FAILED;
        } else if (hasUpdatable) {
            status = CountryItem.STATUS_UPDATABLE;
        } else if (downloadedCount == leafIds.size()) {
            status = CountryItem.STATUS_DONE;
        } else if (downloadedCount > 0) {
            status = CountryItem.STATUS_PARTLY;
        } else {
            status = CountryItem.STATUS_DOWNLOADABLE;
        }
        final long displaySize = status == CountryItem.STATUS_DONE ? downloadedSizeBytes : downloadSizeBytes;
        return new GroupSummary(downloadedCount, leafIds.size(), displaySize, status);
    }

    private void startDownloadForNode(@NonNull final CountryItem item) {
        if (!myMapsMode && item.isExpandable() && catalogState == CatalogState.LOADED && serverCatalog != null) {
            final List<String> leafIds = serverCatalog.getHostedLeafIds(item.id);
            if (leafIds.isEmpty()) {
                return;
            }
            final GroupSummary summary = computeHostedGroupSummary(serverCatalog, item.id);
            final long requiredSize = summary != null ? summary.displaySizeBytes() : 0L;
            MapDownloadHelper.warnOn3g(
                    activity,
                    requiredSize,
                    () -> MapDownloadHelper.startDownloads(leafIds.toArray(new String[0]), false));
            return;
        }
        MapDownloadHelper.warnOn3g(activity, item.id, () -> MapManager.startDownload(item.id));
    }

    private void retryDownloadForNode(@NonNull final CountryItem item) {
        if (!myMapsMode && item.isExpandable() && catalogState == CatalogState.LOADED && serverCatalog != null) {
            final List<String> leafIds = serverCatalog.getHostedLeafIds(item.id);
            if (leafIds.isEmpty()) {
                return;
            }
            final GroupSummary summary = computeHostedGroupSummary(serverCatalog, item.id);
            final long requiredSize = summary != null ? summary.displaySizeBytes() : 0L;
            MapDownloadHelper.warnOn3g(
                    activity,
                    requiredSize,
                    () -> MapDownloadHelper.startDownloads(leafIds.toArray(new String[0]), false));
            return;
        }
        MapDownloadHelper.warnOn3g(activity, item.id, () -> MapManager.retryDownload(item.id));
    }

    private void cancelForNode(@NonNull final CountryItem item) {
        if (!myMapsMode && item.isExpandable() && catalogState == CatalogState.LOADED && serverCatalog != null) {
            for (final String leafId : serverCatalog.getHostedLeafIds(item.id)) {
                MapManager.cancel(leafId);
            }
        } else {
            MapManager.cancel(item.id);
        }
        refreshData();
        host.onHierarchyChanged();
    }

    private void showItemActions(@NonNull final CountryItem item) {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        final GroupSummary hostedGroup = getHostedGroupSummaryIfApplicable(item);
        final int effectiveStatus = hostedGroup != null ? hostedGroup.status() : item.status;

        switch (effectiveStatus) {
            case CountryItem.STATUS_DOWNLOADABLE -> {
                labels.add(activity.getString(R.string.downloader_download_map));
                actions.add(() -> startDownloadForNode(item));
            }
            case CountryItem.STATUS_UPDATABLE -> {
                labels.add(activity.getString(R.string.downloader_update_map));
                actions.add(() -> onUpdateAction(item));
                if (!item.id.startsWith("World")) {
                    labels.add(activity.getString(R.string.delete));
                    actions.add(() -> onDeleteAction(item));
                }
            }
            case CountryItem.STATUS_DONE -> {
                if (!item.id.startsWith("World")) {
                    labels.add(activity.getString(R.string.delete));
                    actions.add(() -> onDeleteAction(item));
                }
            }
            case CountryItem.STATUS_FAILED -> {
                labels.add(activity.getString(R.string.downloader_retry));
                actions.add(() -> retryDownloadForNode(item));
                labels.add(activity.getString(android.R.string.cancel));
                actions.add(() -> cancelForNode(item));
                if (item.present && !item.id.startsWith("World")) {
                    labels.add(activity.getString(R.string.delete));
                    actions.add(() -> onDeleteAction(item));
                }
            }
            case CountryItem.STATUS_PROGRESS, CountryItem.STATUS_APPLYING, CountryItem.STATUS_ENQUEUED -> {
                labels.add(activity.getString(android.R.string.cancel));
                actions.add(() -> cancelForNode(item));
            }
            case CountryItem.STATUS_PARTLY -> {
                labels.add(activity.getString(R.string.downloader_download_map));
                actions.add(() -> startDownloadForNode(item));
                if (!item.id.startsWith("World")) {
                    labels.add(activity.getString(R.string.delete));
                    actions.add(() -> onDeleteAction(item));
                }
            }
            default -> {
                return;
            }
        }

        if (actions.isEmpty()) {
            return;
        }

        new MaterialAlertDialogBuilder(activity)
                .setTitle(item.name)
                .setItems(labels.toArray(new String[0]), (dialog, which) -> actions.get(which).run())
                .show();
    }

    private void onUpdateAction(@NonNull final CountryItem item) {
        if (!myMapsMode && item.isExpandable() && catalogState == CatalogState.LOADED && serverCatalog != null) {
            final List<String> leafIds = serverCatalog.getHostedLeafIds(item.id);
            final GroupSummary summary = computeHostedGroupSummary(serverCatalog, item.id);
            if (leafIds.isEmpty() || summary == null || summary.status() != CountryItem.STATUS_UPDATABLE) {
                return;
            }
            MapDownloadHelper.warnOn3g(
                    activity,
                    summary.displaySizeBytes(),
                    () -> MapDownloadHelper.startDownloads(leafIds.toArray(new String[0]), false));
            return;
        }
        item.update();
        if (item.status != CountryItem.STATUS_UPDATABLE) {
            return;
        }
        MapDownloadHelper.warnOn3gUpdate(activity, item.id, () -> MapManager.startUpdate(item.id));
    }

    private void onDeleteAction(@NonNull final CountryItem item) {
        if (RoutingController.get().isNavigating()) {
            new MaterialAlertDialogBuilder(activity)
                    .setTitle(R.string.downloader_delete_map)
                    .setMessage(R.string.downloader_delete_map_while_routing_dialog)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }

        if (!MapManager.nativeHasUnsavedEditorChanges(item.id)) {
            deleteNode(item);
            return;
        }

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.downloader_delete_map)
                .setMessage(R.string.downloader_delete_map_dialog)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> deleteNode(item))
                .show();
    }

    private void deleteNode(@NonNull final CountryItem item) {
        MapManager.cancel(item.id);
        MapManager.nativeDelete(item.id);
        refreshData();
        host.onHierarchyChanged();
    }

    private int resolveThemeColor(@NonNull final Context context, @AttrRes final int attrRes) {
        final TypedValue typedValue = new TypedValue();
        context.getTheme().resolveAttribute(attrRes, typedValue, true);
        return typedValue.data;
    }

    private final class CountryViewHolder extends RecyclerView.ViewHolder {

        private final View statusFrame;
        private final ImageView statusIcon;
        private final CircularProgressIndicator progressIndicator;
        private final ImageView cancelIcon;
        private final TextView foundName;
        private final TextView name;
        private final TextView subtitle;
        private final TextView size;

        @Nullable
        private CountryItem currentItem;

        CountryViewHolder(@NonNull final View itemView) {
            super(itemView);
            statusFrame = itemView.findViewById(R.id.status_frame);
            statusIcon = itemView.findViewById(R.id.iv_status_icon);
            progressIndicator = itemView.findViewById(R.id.progress_indicator);
            cancelIcon = itemView.findViewById(R.id.iv_cancel_icon);
            foundName = itemView.findViewById(R.id.tv_found_name);
            name = itemView.findViewById(R.id.tv_name);
            subtitle = itemView.findViewById(R.id.tv_subtitle);
            size = itemView.findViewById(R.id.tv_size);

            statusFrame.setOnClickListener(v -> {
                if (currentItem != null) {
                    handleClick(currentItem, true);
                }
            });
            itemView.setOnClickListener(v -> {
                if (currentItem == null) {
                    return;
                }
                if (currentItem.isExpandable()) {
                    goDeeper(currentItem, true);
                } else {
                    handleClick(currentItem, false);
                }
            });
            itemView.setOnLongClickListener(v -> {
                if (currentItem != null) {
                    showItemActions(currentItem);
                }
                return true;
            });
        }

        private void handleClick(@NonNull final CountryItem item, final boolean clickOnStatus) {
            final GroupSummary hostedGroup = getHostedGroupSummaryIfApplicable(item);
            final int effectiveStatus = hostedGroup != null ? hostedGroup.status() : item.status;
            switch (effectiveStatus) {
                case CountryItem.STATUS_DONE -> showItemActions(item);
                case CountryItem.STATUS_PROGRESS, CountryItem.STATUS_APPLYING, CountryItem.STATUS_ENQUEUED -> {
                    if (clickOnStatus) {
                        cancelForNode(item);
                    } else {
                        showItemActions(item);
                    }
                }
                case CountryItem.STATUS_DOWNLOADABLE, CountryItem.STATUS_PARTLY -> {
                    if (!clickOnStatus) {
                        showItemActions(item);
                    } else if (item.isExpandable()) {
                        goDeeper(item, true);
                    } else {
                        startDownloadForNode(item);
                    }
                }
                case CountryItem.STATUS_FAILED -> retryDownloadForNode(item);
                case CountryItem.STATUS_UPDATABLE -> onUpdateAction(item);
                default -> {
                    // Nothing to do.
                }
            }
        }

        void bind(@NonNull final CountryItem item) {
            currentItem = item;
            name.setText(item.name);
            final GroupSummary hostedGroup = getHostedGroupSummaryIfApplicable(item);
            final int effectiveStatus = hostedGroup != null ? hostedGroup.status() : item.status;

            String subtitleText = null;
            if (searchResultsMode && !TextUtils.isEmpty(item.searchResultName)) {
                final String lowerFound = StringUtils.toLowerCase(item.searchResultName);
                final SpannableStringBuilder builder = new SpannableStringBuilder(item.searchResultName);
                if (!TextUtils.isEmpty(searchQuery)) {
                    final int start = lowerFound.indexOf(searchQuery);
                    if (start >= 0) {
                        builder.setSpan(
                                new StyleSpan(Typeface.BOLD),
                                start,
                                Math.min(builder.length(), start + searchQuery.length()),
                                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    }
                }
                foundName.setText(builder);
                foundName.setVisibility(View.VISIBLE);
                if (!item.isExpandable()) {
                    subtitleText = item.topmostParentName;
                }
            } else {
                foundName.setVisibility(View.GONE);
                if (!item.isExpandable()) {
                    subtitleText = item.description;
                }
            }

            if (item.isExpandable()) {
                final int shownCount = hostedGroup != null ? hostedGroup.downloadedCount() : item.childCount;
                final int totalCount = hostedGroup != null ? hostedGroup.totalCount() : item.totalChildCount;
                subtitleText = activity.getString(R.string.downloader_status_maps)
                        + ": "
                        + activity.getString(R.string.downloader_of, shownCount, totalCount);
            }

            if (TextUtils.isEmpty(subtitleText)) {
                subtitle.setVisibility(View.GONE);
            } else {
                subtitle.setText(subtitleText);
                subtitle.setVisibility(View.VISIBLE);
            }

            final boolean isInProgress = effectiveStatus == CountryItem.STATUS_ENQUEUED
                    || effectiveStatus == CountryItem.STATUS_PROGRESS
                    || effectiveStatus == CountryItem.STATUS_APPLYING;

            if (isInProgress) {
                final int progress = Math.round(item.progress);
                statusIcon.setVisibility(View.GONE);
                progressIndicator.setVisibility(View.VISIBLE);
                cancelIcon.setVisibility(View.VISIBLE);
                if (effectiveStatus == CountryItem.STATUS_ENQUEUED || item.bytesToDownload == 0 || item.downloadedBytes == 0) {
                    if (!progressIndicator.isIndeterminate()) {
                        progressIndicator.setVisibility(View.INVISIBLE);
                        progressIndicator.setIndeterminate(true);
                        progressIndicator.setVisibility(View.VISIBLE);
                    }
                    size.setText(R.string.downloader_queued);
                } else {
                    progressIndicator.setProgressCompat(Math.max(1, Math.min(100, progress)), true);
                    size.setText(activity.getString(R.string.download_percent, Math.min(100, progress)));
                }
            } else {
                progressIndicator.setVisibility(View.GONE);
                cancelIcon.setVisibility(View.GONE);
                statusIcon.setVisibility(View.VISIBLE);

                final int iconRes;
                final int tintAttr;
                switch (effectiveStatus) {
                    case CountryItem.STATUS_DONE -> {
                        iconRes = item.isExpandable() ? R.drawable.ic_folder : R.drawable.ic_check_circle;
                        tintAttr = androidx.appcompat.R.attr.colorPrimary;
                    }
                    case CountryItem.STATUS_UPDATABLE -> {
                        iconRes = R.drawable.ic_update;
                        tintAttr = androidx.appcompat.R.attr.colorPrimary;
                    }
                    case CountryItem.STATUS_FAILED -> {
                        iconRes = R.drawable.ic_error;
                        tintAttr = androidx.appcompat.R.attr.colorError;
                    }
                    default -> {
                        iconRes = item.isExpandable() ? R.drawable.ic_folder : R.drawable.ic_download;
                        tintAttr = item.isExpandable() && myMapsMode
                                ? androidx.appcompat.R.attr.colorPrimary
                                : com.google.android.material.R.attr.colorOnSurfaceVariant;
                    }
                }
                statusIcon.setImageResource(iconRes);
                statusIcon.setImageTintList(ColorStateList.valueOf(resolveThemeColor(activity, tintAttr)));

                final long displaySize = hostedGroup != null
                        ? hostedGroup.displaySizeBytes()
                        : item.getDisplaySize(!searchResultsMode && myMapsMode);
                size.setText(StringUtils.getFileSizeString(activity, displaySize));
            }
        }
    }

    private static final class HeaderViewHolder extends RecyclerView.ViewHolder {

        private final TextView title;

        HeaderViewHolder(@NonNull final View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.tv_header_title);
        }

        void bind(@NonNull final String text) {
            title.setText(text);
        }
    }
}
