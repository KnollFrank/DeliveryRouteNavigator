package de.deliveryroutenavigator.organicmaps.places.search;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;
import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.BottomSheetScrollable;
import de.deliveryroutenavigator.databinding.FragmentSearchPlacesBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.routing.db.AddressHistoryRepository;

public class SearchPlacesFragment extends Fragment implements BottomSheetScrollable {

    private static final String ARG_REQUEST_KEY = "arg_request_key";
    private static final String ARG_ALLOW_CURRENT_LOCATION = "arg_allow_current_location";
    private static final String ARG_INITIAL_QUERY = "arg_initial_query";
    private static final String STATE_HISTORY_EXPANDED = "state_history_expanded";
    private static final long SEARCH_DEBOUNCE_MS = 250L;
    private static final int INITIAL_HISTORY_VISIBLE_COUNT = 6;
    private static final int MAX_TYPING_HISTORY_SUGGESTIONS = 5;

    private FragmentSearchPlacesBinding binding;
    private PlacesSearchAdapter adapter;
    private AddressHistoryRepository addressHistoryRepository;
    private Runnable searchRunnable;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private List<AddressHistoryEntry> allHistory = List.of();
    private List<SearchResult> latestSearchResults = List.of();
    private String activeQuery = "";
    private boolean searchCompletedForActiveQuery;
    private boolean historyExpanded;
    private boolean fetchingCurrentLocation;
    private int baseScrollPaddingBottom;
    private int bottomSheetBottomInsetPx;

    private final ActivityResultLauncher<Intent> scanAddressLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() != Activity.RESULT_OK) {
                            return;
                        }
                        final String scannedAddress = AddressScannerActivity.getScannedAddress(result.getData());
                        if (!TextUtils.isEmpty(scannedAddress)) {
                            applyScannedAddress(scannedAddress);
                        }
                    });

    public static SearchPlacesFragment newInstance(final String requestKey) {
        return newInstance(requestKey, false, null);
    }

    public static SearchPlacesFragment newInstance(final String requestKey,
                                                   final boolean allowCurrentLocation) {
        return newInstance(requestKey, allowCurrentLocation, null);
    }

    public static SearchPlacesFragment newInstance(final String requestKey,
                                                   final boolean allowCurrentLocation,
                                                   @Nullable final String initialQuery) {
        final Bundle args = new Bundle();
        args.putString(ARG_REQUEST_KEY, requestKey);
        args.putBoolean(ARG_ALLOW_CURRENT_LOCATION, allowCurrentLocation);
        if (initialQuery != null && !initialQuery.trim().isEmpty()) {
            args.putString(ARG_INITIAL_QUERY, initialQuery.trim());
        }

        final SearchPlacesFragment fragment = new SearchPlacesFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(final @NonNull LayoutInflater inflater,
                             final @Nullable ViewGroup container,
                             final @Nullable Bundle savedInstanceState) {
        binding = FragmentSearchPlacesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(final @NonNull View view, final @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        baseScrollPaddingBottom = binding.searchPlacesScrollContent.getPaddingBottom();
        updateScrollBottomPadding();
        if (savedInstanceState != null) {
            historyExpanded = savedInstanceState.getBoolean(STATE_HISTORY_EXPANDED, false);
        }
        addressHistoryRepository =
                DeliveryRouteNavigatorApplication.getInstance(requireContext()).getAddressHistoryRepository();
        setupRecyclerView();
        setupSearchControls();
        observeAddressHistory();
        updateCurrentLocationVisibility("");
        if (savedInstanceState == null) {
            final String initialQuery = getInitialQuery();
            if (!initialQuery.isEmpty()) {
                binding.editTextSearch.setText(initialQuery);
                binding.editTextSearch.setSelection(initialQuery.length());
                binding.editTextSearch.requestFocus();
            } else {
                renderList();
            }
        }
    }

    @Override
    public void onSaveInstanceState(final @NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_HISTORY_EXPANDED, historyExpanded);
    }

    private void setupRecyclerView() {
        binding.recyclerViewSuggestions.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerViewSuggestions.addItemDecoration(new SearchDividerItemDecoration(requireContext()));

        adapter = new PlacesSearchAdapter(
                searchResult -> selectAndRecordPlace(toMapObject(searchResult)),
                this::applySuggestion,
                historyEntry -> selectAndRecordPlace(historyEntry.toMapObject()),
                this::confirmDeleteHistoryEntry,
                this::expandHistory);
        binding.recyclerViewSuggestions.setAdapter(adapter);
    }

    private void observeAddressHistory() {
        addressHistoryRepository
                .observeRecentHistory()
                .observe(
                        getViewLifecycleOwner(),
                        entries -> {
                            allHistory = entries != null ? entries : List.of();
                            renderList();
                        });
    }

    private void setupSearchControls() {
        binding.btnSearchBack.setOnClickListener(
                v -> PlacesNavigatorProvider.getPlacesNavigator(this).goBack());
        binding.btnClearSearch.setOnClickListener(v -> binding.editTextSearch.setText(""));
        binding.btnScanAddress.setOnClickListener(
                v -> scanAddressLauncher.launch(AddressScannerActivity.createIntent(requireContext())));
        binding.btnUseCurrentLocation.setOnClickListener(v -> selectCurrentLocation());
        binding.editTextSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                cancelPendingSearch();
                final String query = v.getText().toString().trim();
                updateCurrentLocationVisibility(query);
                if (query.isEmpty()) {
                    clearResults();
                } else {
                    performSearch(query);
                }
                return true;
            }
            return false;
        });
        binding.editTextSearch.addTextChangedListener(
                new TextWatcher() {

                    @Override
                    public void beforeTextChanged(final CharSequence s, final int start, final int count, final int after) {
                    }

                    @Override
                    public void onTextChanged(final CharSequence s, final int start, final int before, final int count) {
                        cancelPendingSearch();
                        final String query = s.toString().trim();
                        binding.btnClearSearch.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                        updateCurrentLocationVisibility(query);
                        if (query.isEmpty()) {
                            clearResults();
                            return;
                        }

                        activeQuery = query;
                        latestSearchResults = List.of();
                        searchCompletedForActiveQuery = false;
                        renderList();
                        searchRunnable = () -> performSearch(query);
                        searchHandler.postDelayed(searchRunnable, SEARCH_DEBOUNCE_MS);
                    }

                    @Override
                    public void afterTextChanged(final Editable s) {
                    }
                });
    }

    @SuppressLint("MissingPermission")
    private void selectCurrentLocation() {
        if (fetchingCurrentLocation || binding == null) {
            return;
        }
        fetchingCurrentLocation = true;
        binding.btnUseCurrentLocation.setEnabled(false);
        binding.progressSearch.setVisibility(View.VISIBLE);
        LocationProvider
                .of(requireContext().getApplicationContext())
                .fetchCurrentLocation(locationOptional -> {
                    fetchingCurrentLocation = false;
                    if (!isAdded() || binding == null) {
                        return;
                    }
                    binding.btnUseCurrentLocation.setEnabled(true);
                    binding.progressSearch.setVisibility(View.GONE);
                    if (locationOptional.isEmpty()) {
                        Toast.makeText(
                                requireContext(),
                                R.string.navigation_location_unavailable,
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    final Location location = locationOptional.orElseThrow();
                    final MapObject myPosition =
                            MapObject.createMapObject(
                                    MapObject.MY_POSITION,
                                    getString(R.string.my_position),
                                    "",
                                    location.getLatitude(),
                                    location.getLongitude());
                    deliverResultAndGoBack(myPosition);
                });
    }

    private void selectAndRecordPlace(@NonNull final MapObject mapObject) {
        if (addressHistoryRepository != null) {
            addressHistoryRepository.recordPlace(mapObject);
        }
        deliverResultAndGoBack(mapObject);
    }

    private void confirmDeleteHistoryEntry(@NonNull final AddressHistoryEntry entry) {
        if (!isAdded()) {
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.search_recent_delete_title)
                .setMessage(getString(R.string.search_recent_delete_message, entry.displayTitle()))
                .setPositiveButton(
                        R.string.search_recent_delete_confirm,
                        (dialog, which) -> {
                            if (addressHistoryRepository != null) {
                                addressHistoryRepository.deleteEntry(entry.dedupKey());
                            }
                        })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void expandHistory() {
        historyExpanded = true;
        renderList();
    }

    private void deliverResultAndGoBack(@NonNull final MapObject mapObject) {
        getParentFragmentManager().setFragmentResult(
                getRequestKey(),
                SearchPlacesResultHelper.mapObjectToBundle(mapObject));
        PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
    }

    private void updateCurrentLocationVisibility(@NonNull final String query) {
        if (binding == null) {
            return;
        }
        final boolean show = isCurrentLocationAllowed() && query.isEmpty();
        binding.btnUseCurrentLocation.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void applyScannedAddress(final @NonNull String scannedAddress) {
        if (binding == null) {
            return;
        }
        final String trimmed = scannedAddress.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        binding.editTextSearch.setText(trimmed);
        binding.editTextSearch.setSelection(trimmed.length());
        cancelPendingSearch();
        performSearch(trimmed);
    }

    private void applySuggestion(final @NonNull SearchResult searchResult) {
        if (binding == null) {
            return;
        }
        final String suggestion = !TextUtils.isEmpty(searchResult.suggestion)
                ? searchResult.suggestion
                : searchResult.getTitle(requireContext());
        binding.editTextSearch.setText(suggestion);
        binding.editTextSearch.setSelection(suggestion.length());
        cancelPendingSearch();
        final String trimmed = suggestion.trim();
        if (trimmed.isEmpty()) {
            clearResults();
        } else {
            performSearch(trimmed);
        }
    }

    private void cancelPendingSearch() {
        Optional.ofNullable(searchRunnable).ifPresent(searchHandler::removeCallbacks);
        searchRunnable = null;
    }

    private void clearResults() {
        activeQuery = "";
        latestSearchResults = List.of();
        searchCompletedForActiveQuery = false;
        if (binding != null) {
            binding.progressSearch.setVisibility(View.GONE);
        }
        renderList();
    }

    private void renderList() {
        if (binding == null || adapter == null) {
            return;
        }
        if (activeQuery.isEmpty()) {
            final int visibleCount = historyExpanded
                    ? allHistory.size()
                    : Math.min(allHistory.size(), INITIAL_HISTORY_VISIBLE_COUNT);
            final boolean hasMore = !historyExpanded && allHistory.size() > INITIAL_HISTORY_VISIBLE_COUNT;
            adapter.showHistory(allHistory.subList(0, visibleCount), hasMore);
            binding.layoutSearchEmpty.setVisibility(View.GONE);
            return;
        }

        final List<AddressHistoryEntry> matchingHistory =
                AddressHistoryMatcher.filter(allHistory, activeQuery, MAX_TYPING_HISTORY_SUGGESTIONS);
        final List<SearchResult> deduplicatedResults =
                filterDuplicateSearchResults(latestSearchResults, matchingHistory);
        adapter.showQueryResults(activeQuery, matchingHistory, deduplicatedResults);
        final boolean showEmpty =
                searchCompletedForActiveQuery
                        && matchingHistory.isEmpty()
                        && deduplicatedResults.isEmpty();
        binding.layoutSearchEmpty.setVisibility(showEmpty ? View.VISIBLE : View.GONE);
    }

    @NonNull
    private static List<SearchResult> filterDuplicateSearchResults(
            @NonNull final List<SearchResult> results,
            @NonNull final List<AddressHistoryEntry> displayedHistory) {
        if (results.isEmpty() || displayedHistory.isEmpty()) {
            return results;
        }
        final List<SearchResult> filtered = new ArrayList<>(results.size());
        for (final SearchResult result : results) {
            if (result.type == SearchResult.TYPE_SUGGEST || result.type == SearchResult.TYPE_PURE_SUGGEST) {
                filtered.add(result);
                continue;
            }
            final String title = extractTitle(result);
            final String address = extractAddress(result);
            if (!AddressHistoryMatcher.isDuplicatePlace(title, address, result.lat, result.lon, displayedHistory)) {
                filtered.add(result);
            }
        }
        return filtered;
    }

    @Override
    public void onDestroyView() {
        cancelPendingSearch();
        activeQuery = "";
        latestSearchResults = List.of();
        searchCompletedForActiveQuery = false;
        fetchingCurrentLocation = false;
        baseScrollPaddingBottom = 0;
        super.onDestroyView();
        binding = null;
    }

    @Override
    public void applyBottomSheetBottomInset(final int bottomInsetPx) {
        bottomSheetBottomInsetPx = Math.max(0, bottomInsetPx);
        updateScrollBottomPadding();
    }

    @Override
    public void scrollToTop() {
        if (binding != null) {
            binding.searchPlacesScroll.scrollTo(0, 0);
        }
    }

    private void updateScrollBottomPadding() {
        if (binding == null) {
            return;
        }
        final int desiredPaddingBottom = baseScrollPaddingBottom + bottomSheetBottomInsetPx;
        if (binding.searchPlacesScrollContent.getPaddingBottom() == desiredPaddingBottom) {
            return;
        }
        if (binding.searchPlacesScrollContent.isInLayout()) {
            binding.searchPlacesScrollContent.post(this::updateScrollBottomPadding);
            return;
        }
        binding.searchPlacesScrollContent.setPadding(
                binding.searchPlacesScrollContent.getPaddingLeft(),
                binding.searchPlacesScrollContent.getPaddingTop(),
                binding.searchPlacesScrollContent.getPaddingRight(),
                desiredPaddingBottom);
    }

    private String getRequestKey() {
        return requireArguments().getString(ARG_REQUEST_KEY);
    }

    private boolean isCurrentLocationAllowed() {
        return requireArguments().getBoolean(ARG_ALLOW_CURRENT_LOCATION, false);
    }

    @NonNull
    private String getInitialQuery() {
        final String initialQuery = requireArguments().getString(ARG_INITIAL_QUERY);
        return initialQuery != null ? initialQuery.trim() : "";
    }

    @SuppressLint("MissingPermission")
    private void performSearch(final @NonNull String query) {
        if (binding == null) {
            return;
        }
        activeQuery = query;
        searchCompletedForActiveQuery = false;
        binding.progressSearch.setVisibility(View.VISIBLE);
        renderList();
        new PlacesSearch(requireContext()).search(query, results -> {
            if (binding == null || !query.equals(activeQuery)) {
                return;
            }
            binding.progressSearch.setVisibility(View.GONE);
            latestSearchResults = results;
            searchCompletedForActiveQuery = true;
            renderList();
        });
    }

    @NonNull
    private static String extractTitle(@NonNull final SearchResult searchResult) {
        final String subtitle = searchResult.description != null && searchResult.description.localizedFeatureType != null
                ? searchResult.description.localizedFeatureType
                : "";
        return !TextUtils.isEmpty(searchResult.name) ? searchResult.name : subtitle;
    }

    @NonNull
    private static String extractAddress(@NonNull final SearchResult searchResult) {
        return searchResult.description != null && searchResult.description.region != null
                ? searchResult.description.region
                : "";
    }

    private static MapObject toMapObject(final SearchResult searchResult) {
        final String subtitle = searchResult.description != null && searchResult.description.localizedFeatureType != null
                ? searchResult.description.localizedFeatureType
                : "";
        final String title = extractTitle(searchResult);
        final String address = extractAddress(searchResult);
        return new MapObject(
                MapObject.SEARCH,
                title,
                "",
                subtitle,
                address,
                searchResult.lat,
                searchResult.lon,
                "",
                null,
                MapObject.OPENING_MODE_PREVIEW,
                "",
                "",
                RoadWarningMarkType.UNKNOWN.ordinal(),
                new String[0]);
    }
}
