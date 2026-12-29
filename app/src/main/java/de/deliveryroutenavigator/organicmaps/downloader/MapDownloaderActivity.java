package de.deliveryroutenavigator.organicmaps.downloader;

import static app.organicmaps.sdk.downloader.CountryItem.STATUS_APPLYING;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_DONE;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_DOWNLOADABLE;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_ENQUEUED;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_FAILED;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_PARTLY;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_PROGRESS;
import static app.organicmaps.sdk.downloader.CountryItem.STATUS_UPDATABLE;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.downloader.UpdateInfo;
import app.organicmaps.sdk.search.MapSearchListener;
import app.organicmaps.sdk.search.SearchEngine;
import app.organicmaps.sdk.util.StringUtils;
import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivityMapDownloaderBinding;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;

public class MapDownloaderActivity extends AppCompatActivity implements MapDownloaderAdapter.Host {

    private ActivityMapDownloaderBinding binding;
    @Nullable
    private MapDownloaderAdapter adapter;
    @Nullable
    private MenuItem searchMenuItem;
    @Nullable
    private SearchView searchView;

    private long currentSearchTimestamp;
    private boolean searchRunning;
    private boolean engineReady;
    private int subscriberSlot;

    private final ServerMapCatalogLoader serverCatalogLoader = new ServerMapCatalogLoader();
    @NonNull
    private MapDownloaderAdapter.CatalogState catalogState = MapDownloaderAdapter.CatalogState.NOT_FILTERED;
    @Nullable
    private ServerMapCatalog serverCatalog;
    @Nullable
    private String activeCustomServerUrl;

    private final Runnable updateRunnable = this::updateUi;

    private final OnBackPressedCallback searchBackPressedCallback = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            if (searchMenuItem != null && searchMenuItem.isActionViewExpanded()) {
                searchMenuItem.collapseActionView();
            }
        }
    };

    private final MapSearchListener searchListener = new MapSearchListener() {
        @Override
        public void onMapSearchResults(@NonNull final Result[] results,
                                       final long timestamp,
                                       final boolean isLast) {
            if (!searchRunning || timestamp != currentSearchTimestamp) {
                return;
            }

            final List<CountryItem> matches = new ArrayList<>(results.length);
            for (final Result result : results) {
                final CountryItem item = CountryItem.fill(result.countryId());
                item.searchResultName = result.matchedString();
                matches.add(item);
            }

            if (adapter != null && searchView != null) {
                adapter.setSearchResultsMode(matches, searchView.getQuery().toString());
            }

            if (isLast) {
                endSearch();
            }
        }
    };

    private final MapManager.StorageCallback statusObserver = new MapManager.StorageCallback() {
        @Override
        public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
            final View root = binding.getRoot();
            // Return from native callback before querying storage again and collapse notification bursts.
            root.removeCallbacks(updateRunnable);
            root.post(updateRunnable);
        }

        @Override
        public void onProgress(final String countryId, final MapManager.Progress progress) {
        }
    };

    public static void start(@NonNull final Context context) {
        context.startActivity(new Intent(context, MapDownloaderActivity.class));
    }

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMapDownloaderBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        applyInsets();
        setupToolbar();

        binding.recyclerMaps.setLayoutManager(new LinearLayoutManager(this));
        binding.recyclerMaps.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull final RecyclerView recyclerView, final int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && searchView != null) {
                    searchView.clearFocus();
                }
            }
        });
        binding.fabAddMap.setOnClickListener(v -> {
            if (adapter != null) {
                adapter.setAvailableMapsMode();
            }
        });

        getOnBackPressedDispatcher().addCallback(this, searchBackPressedCallback);

        final OrganicMaps organicMaps = DeliveryRouteNavigatorApplication.getInstance(this).getOrganicMaps();
        if (Map.isEngineCreated()) {
            onEngineReady(organicMaps);
        } else {
            OrganicMapsInitializer.initializeOrganicMapsAndThen(this, organicMaps, this::onEngineReady);
        }
    }

    private void onEngineReady(@NonNull final OrganicMaps organicMaps) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        engineReady = true;
        adapter = new MapDownloaderAdapter(this, binding.recyclerMaps, organicMaps.getLocationHelper(), this);
        binding.recyclerMaps.setAdapter(adapter);
        getOnBackPressedDispatcher().addCallback(this, adapter.getBackPressedCallback());
        if (getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
            subscribe();
            refreshServerCatalog();
        }
        updateUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (engineReady) {
            subscribe();
            refreshServerCatalog();
            updateUi();
        }
    }

    @Override
    protected void onStop() {
        serverCatalogLoader.cancel();
        unsubscribe();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        serverCatalogLoader.shutdown();
        super.onDestroy();
    }

    private void refreshServerCatalog() {
        if (adapter == null) {
            return;
        }
        final String downloadServer = MapManager.getDownloadServer();
        activeCustomServerUrl = downloadServer;
        if (downloadServer == null) {
            serverCatalogLoader.cancel();
            catalogState = MapDownloaderAdapter.CatalogState.NOT_FILTERED;
            serverCatalog = null;
            adapter.setServerCatalogState(catalogState, null);
            updateProgressVisibility();
            updateUi();
            return;
        }

        catalogState = MapDownloaderAdapter.CatalogState.LOADING;
        serverCatalog = null;
        adapter.setServerCatalogState(catalogState, null);
        updateProgressVisibility();
        updateUi();

        final long localDataVersion = ServerMapCatalogLoader.getLocalDataVersion();
        serverCatalogLoader.load(downloadServer, localDataVersion, result -> {
            if (isFinishing() || isDestroyed() || adapter == null) {
                return;
            }
            if (result.isSuccess()) {
                ServerMapCatalogLoader.applyUpdatedCountriesIfPossible(result);
                catalogState = MapDownloaderAdapter.CatalogState.LOADED;
                serverCatalog = result.catalog();
            } else {
                catalogState = MapDownloaderAdapter.CatalogState.FAILED;
                serverCatalog = null;
            }
            adapter.setServerCatalogState(catalogState, serverCatalog);
            updateProgressVisibility();
            updateUi();
        });
    }

    private void updateProgressVisibility() {
        final boolean showProgress = searchRunning || catalogState == MapDownloaderAdapter.CatalogState.LOADING;
        binding.searchProgress.setVisibility(showProgress ? View.VISIBLE : View.GONE);
    }

    private void subscribe() {
        if (subscriberSlot == 0) {
            subscriberSlot = MapManager.nativeSubscribe(statusObserver);
        }
        SearchEngine.INSTANCE.addMapListener(searchListener);
        if (adapter != null) {
            adapter.attach();
        }
    }

    private void unsubscribe() {
        binding.getRoot().removeCallbacks(updateRunnable);
        if (subscriberSlot != 0) {
            MapManager.nativeUnsubscribe(subscriberSlot);
            subscriberSlot = 0;
        }
        SearchEngine.INSTANCE.removeMapListener(searchListener);
        if (adapter != null) {
            adapter.detach();
        }
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.downloaderRoot, (view, insets) -> {
            final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            final Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            final int bottomInset = Math.max(systemBars.bottom, ime.bottom);
            binding.appBar.setPadding(0, systemBars.top, 0, 0);
            view.setPadding(systemBars.left, 0, systemBars.right, bottomInset);
            return insets.inset(systemBars.left, systemBars.top, systemBars.right, bottomInset);
        });
        ViewCompat.requestApplyInsets(binding.downloaderRoot);
    }

    private void setupToolbar() {
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        searchMenuItem = binding.toolbar.getMenu().findItem(R.id.action_search);
        searchView = searchMenuItem != null ? (SearchView) searchMenuItem.getActionView() : null;
        if (searchView != null) {
            searchView.setQueryHint(getString(R.string.downloader_search_field_hint));
            searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
                @Override
                public boolean onQueryTextSubmit(final String query) {
                    handleSearchQuery(query);
                    searchView.clearFocus();
                    return true;
                }

                @Override
                public boolean onQueryTextChange(final String newText) {
                    handleSearchQuery(newText);
                    return true;
                }
            });
        }

        if (searchMenuItem != null) {
            searchMenuItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
                @Override
                public boolean onMenuItemActionExpand(@NonNull final MenuItem item) {
                    searchBackPressedCallback.setEnabled(true);
                    return true;
                }

                @Override
                public boolean onMenuItemActionCollapse(@NonNull final MenuItem item) {
                    searchBackPressedCallback.setEnabled(false);
                    cancelSearch();
                    return true;
                }
            });
        }
    }

    private void handleSearchQuery(@Nullable final String query) {
        if (!engineReady || adapter == null) {
            return;
        }
        final String trimmed = query != null ? query.trim() : "";
        if (TextUtils.isEmpty(trimmed)) {
            cancelSearch();
            return;
        }
        if (!CountryItem.isRoot(adapter.getCurrentRootId())) {
            return;
        }
        searchRunning = true;
        currentSearchTimestamp = System.nanoTime();
        SearchEngine.searchMaps(this, trimmed, currentSearchTimestamp);
        updateProgressVisibility();
    }

    private void cancelSearch() {
        if (adapter != null && adapter.isSearchResultsMode()) {
            adapter.resetSearchResultsMode();
        }
        endSearch();
    }

    private void endSearch() {
        searchRunning = false;
        updateProgressVisibility();
        updateUi();
    }

    private void updateUi() {
        if (adapter == null || !engineReady) {
            return;
        }
        final String rootId = adapter.getCurrentRootId();
        final String rootName = adapter.getCurrentRootName();
        binding.toolbar.setTitle(TextUtils.isEmpty(rootName) ? getString(R.string.download_maps) : rootName);

        final boolean showSearch = CountryItem.isRoot(rootId);
        if (searchMenuItem != null) {
            searchMenuItem.setVisible(showSearch);
        }

        updateBottomPanel(rootId);
    }

    private void updateBottomPanel(@NonNull final String rootId) {
        if (adapter == null) {
            return;
        }
        boolean showFab = false;
        boolean showButton = false;

        if (!adapter.isSearchResultsMode()) {
            final boolean myMapsMode = adapter.isMyMapsMode();
            showButton = myMapsMode || !CountryItem.isRoot(rootId);
            if (showButton && !myMapsMode && catalogState != MapDownloaderAdapter.CatalogState.NOT_FILTERED) {
                showButton = configureHostedGroupBottomAction(rootId);
            } else if (showButton) {
                final int status = MapManager.nativeGetStatus(rootId);
                // Hide FAB when all maps are already downloaded.
                showFab = myMapsMode && status != STATUS_DONE;
                switch (status) {
                    case STATUS_UPDATABLE -> {
                        final UpdateInfo info = MapManager.nativeGetUpdateInfo(rootId);
                        final String label = info != null
                                ? StringUtils.formatUsingUsLocale(
                                        "%s (%s)",
                                        getString(R.string.downloader_update_all_button),
                                        StringUtils.getFileSizeString(this, info.totalSize))
                                : getString(R.string.downloader_update_all_button);
                        binding.btnBottomAction.setText(label);
                        binding.btnBottomAction.setOnClickListener(v ->
                                MapDownloadHelper.warnOn3gUpdate(this, rootId, () -> MapManager.startUpdate(rootId)));
                    }
                    case STATUS_PROGRESS, STATUS_APPLYING, STATUS_ENQUEUED -> {
                        binding.btnBottomAction.setText(R.string.downloader_cancel_all);
                        binding.btnBottomAction.setOnClickListener(v -> {
                            MapManager.cancel(rootId);
                            adapter.refreshData();
                            updateUi();
                        });
                    }
                    case STATUS_FAILED -> {
                        binding.btnBottomAction.setText(R.string.downloader_retry);
                        binding.btnBottomAction.setOnClickListener(v ->
                                MapDownloadHelper.warnOn3g(this, rootId, () -> MapManager.retryDownload(rootId)));
                    }
                    case STATUS_DONE -> showButton = false;
                    case STATUS_DOWNLOADABLE, STATUS_PARTLY -> {
                        if (myMapsMode) {
                            showButton = false;
                        } else {
                            setDownloadAllAction(rootId);
                        }
                    }
                    default -> {
                        if (myMapsMode) {
                            showButton = false;
                        } else {
                            setDownloadAllAction(rootId);
                        }
                    }
                }
            }
        }

        binding.fabAddMap.setVisibility(showFab ? View.VISIBLE : View.GONE);
        binding.bottomActionContainer.setVisibility(showButton ? View.VISIBLE : View.GONE);
    }

    private boolean configureHostedGroupBottomAction(@NonNull final String rootId) {
        if (catalogState != MapDownloaderAdapter.CatalogState.LOADED || serverCatalog == null || adapter == null) {
            return false;
        }
        final List<String> hostedLeaves = serverCatalog.getHostedLeafIds(rootId);
        final MapDownloaderAdapter.GroupSummary summary =
                MapDownloaderAdapter.computeHostedGroupSummary(serverCatalog, rootId);
        if (hostedLeaves.isEmpty() || summary == null) {
            return false;
        }

        final String[] leafArray = hostedLeaves.toArray(new String[0]);
        switch (summary.status()) {
            case STATUS_UPDATABLE -> {
                final String label = summary.displaySizeBytes() > 0
                        ? StringUtils.formatUsingUsLocale(
                                "%s (%s)",
                                getString(R.string.downloader_update_all_button),
                                StringUtils.getFileSizeString(this, summary.displaySizeBytes()))
                        : getString(R.string.downloader_update_all_button);
                binding.btnBottomAction.setText(label);
                binding.btnBottomAction.setOnClickListener(v ->
                        MapDownloadHelper.warnOn3g(
                                this,
                                summary.displaySizeBytes(),
                                () -> MapDownloadHelper.startDownloads(leafArray, false)));
                return true;
            }
            case STATUS_PROGRESS, STATUS_APPLYING, STATUS_ENQUEUED -> {
                binding.btnBottomAction.setText(R.string.downloader_cancel_all);
                binding.btnBottomAction.setOnClickListener(v -> {
                    for (final String leafId : hostedLeaves) {
                        MapManager.cancel(leafId);
                    }
                    adapter.refreshData();
                    updateUi();
                });
                return true;
            }
            case STATUS_FAILED -> {
                binding.btnBottomAction.setText(R.string.downloader_retry);
                binding.btnBottomAction.setOnClickListener(v ->
                        MapDownloadHelper.warnOn3g(
                                this,
                                summary.displaySizeBytes(),
                                () -> MapDownloadHelper.startDownloads(leafArray, false)));
                return true;
            }
            case STATUS_DONE -> {
                return false;
            }
            default -> {
                binding.btnBottomAction.setText(R.string.downloader_download_all_button);
                binding.btnBottomAction.setOnClickListener(v ->
                        MapDownloadHelper.warnOn3g(
                                this,
                                summary.displaySizeBytes(),
                                () -> MapDownloadHelper.startDownloads(leafArray, false)));
                return true;
            }
        }
    }

    private void setDownloadAllAction(@NonNull final String rootId) {
        binding.btnBottomAction.setText(R.string.downloader_download_all_button);
        binding.btnBottomAction.setOnClickListener(v ->
                MapDownloadHelper.warnOn3g(this, rootId, () -> MapManager.startDownload(rootId)));
    }

    @Override
    public void onHierarchyChanged() {
        updateUi();
    }

    @Override
    public void onClearSearchQuery() {
        endSearch();
        if (searchView != null) {
            searchView.setQuery("", false);
        }
        if (searchMenuItem != null && searchMenuItem.isActionViewExpanded()) {
            searchMenuItem.collapseActionView();
        }
    }

    @Override
    public void onPlaceholderChanged(final boolean isEmpty, final boolean isSearchMode) {
        binding.placeholder.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        if (!isEmpty) {
            return;
        }
        if (isSearchMode) {
            binding.tvPlaceholderTitle.setText(R.string.downloader_search_not_found);
            binding.tvPlaceholderMessage.setText(R.string.downloader_search_not_found_query);
        } else if (adapter != null && !adapter.isMyMapsMode()
                && catalogState != MapDownloaderAdapter.CatalogState.NOT_FILTERED) {
            final String serverLabel = activeCustomServerUrl != null ? activeCustomServerUrl : "";
            switch (catalogState) {
                case LOADING -> {
                    binding.tvPlaceholderTitle.setText(R.string.downloader_loading_server_catalog_title);
                    binding.tvPlaceholderMessage.setText(serverLabel);
                }
                case FAILED -> {
                    binding.tvPlaceholderTitle.setText(R.string.downloader_server_unavailable_title);
                    binding.tvPlaceholderMessage.setText(
                            getString(R.string.downloader_server_unavailable_message, serverLabel));
                }
                default -> {
                    binding.tvPlaceholderTitle.setText(R.string.downloader_server_empty_title);
                    binding.tvPlaceholderMessage.setText(serverLabel);
                }
            }
        } else {
            binding.tvPlaceholderTitle.setText(R.string.downloader_no_downloaded_maps_title);
            binding.tvPlaceholderMessage.setText(R.string.downloader_no_downloaded_maps_message);
        }
    }
}
