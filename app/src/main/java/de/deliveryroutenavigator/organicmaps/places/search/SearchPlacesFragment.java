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

import com.google.android.material.divider.MaterialDividerItemDecoration;

import java.util.List;
import java.util.Optional;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.bookmarks.data.RoadWarningMarkType;
import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.databinding.FragmentSearchPlacesBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;

public class SearchPlacesFragment extends Fragment {

    private static final String ARG_REQUEST_KEY = "arg_request_key";
    private static final String ARG_ALLOW_CURRENT_LOCATION = "arg_allow_current_location";
    private static final String ARG_INITIAL_QUERY = "arg_initial_query";
    private static final long SEARCH_DEBOUNCE_MS = 250L;

    private FragmentSearchPlacesBinding binding;
    private PlacesSearchAdapter adapter;
    private Runnable searchRunnable;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private String activeQuery = "";
    private boolean fetchingCurrentLocation;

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
        setupRecyclerView();
        setupSearchControls();
        updateCurrentLocationVisibility("");
        if (savedInstanceState == null) {
            final String initialQuery = getInitialQuery();
            if (!initialQuery.isEmpty()) {
                binding.editTextSearch.setText(initialQuery);
                binding.editTextSearch.setSelection(initialQuery.length());
                binding.editTextSearch.requestFocus();
            }
        }
    }

    private void setupRecyclerView() {
        binding.recyclerViewSuggestions.setLayoutManager(new LinearLayoutManager(requireContext()));
        final MaterialDividerItemDecoration divider =
                new MaterialDividerItemDecoration(requireContext(), MaterialDividerItemDecoration.VERTICAL);
        final int inset = getResources().getDimensionPixelSize(R.dimen.search_margin_base);
        divider.setDividerInsetStart(inset);
        divider.setDividerInsetEnd(inset);
        divider.setLastItemDecorated(false);
        binding.recyclerViewSuggestions.addItemDecoration(divider);

        adapter = new PlacesSearchAdapter(
                searchResult -> deliverResultAndGoBack(toMapObject(searchResult)),
                this::applySuggestion);
        binding.recyclerViewSuggestions.setAdapter(adapter);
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
        adapter.setSearchResults(List.of());
        if (binding != null) {
            binding.progressSearch.setVisibility(View.GONE);
            binding.layoutSearchEmpty.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        cancelPendingSearch();
        activeQuery = "";
        fetchingCurrentLocation = false;
        super.onDestroyView();
        binding = null;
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
        binding.progressSearch.setVisibility(View.VISIBLE);
        binding.layoutSearchEmpty.setVisibility(View.GONE);
        new PlacesSearch(requireContext()).search(query, results -> {
            if (binding == null || !query.equals(activeQuery)) {
                return;
            }
            binding.progressSearch.setVisibility(View.GONE);
            adapter.setSearchResults(results);
            binding.layoutSearchEmpty.setVisibility(results.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    private static MapObject toMapObject(final SearchResult searchResult) {
        final String subtitle = searchResult.description != null && searchResult.description.localizedFeatureType != null
                ? searchResult.description.localizedFeatureType
                : "";
        final String title = !TextUtils.isEmpty(searchResult.name) ? searchResult.name : subtitle;
        final String address = searchResult.description != null && searchResult.description.region != null
                ? searchResult.description.region
                : "";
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
