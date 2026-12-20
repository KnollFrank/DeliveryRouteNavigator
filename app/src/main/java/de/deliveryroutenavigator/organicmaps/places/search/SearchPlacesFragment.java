package de.deliveryroutenavigator.organicmaps.places.search;

import android.annotation.SuppressLint;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import java.util.Optional;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.databinding.FragmentSearchPlacesBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;

public class SearchPlacesFragment extends Fragment {

    private static final String ARG_REQUEST_KEY = "arg_request_key";

    private FragmentSearchPlacesBinding binding;
    private PlacesSearchAdapter adapter;
    private Runnable searchRunnable;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());

    public static SearchPlacesFragment newInstance(final String requestKey) {
        final Bundle args = new Bundle();
        args.putString(ARG_REQUEST_KEY, requestKey);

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
        binding.recyclerViewSuggestions.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter =
                new PlacesSearchAdapter(
                        searchResult -> {
                            getParentFragmentManager().setFragmentResult(
                                    getRequestKey(),
                                    SearchPlacesResultHelper.mapObjectToBundle(toMapObject(searchResult)));
                            PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
                        });
        binding.recyclerViewSuggestions.setAdapter(adapter);
        binding.editTextSearch.addTextChangedListener(
                new TextWatcher() {

                    @Override
                    public void beforeTextChanged(final CharSequence s, final int start, final int count, final int after) {
                    }

                    @Override
                    public void onTextChanged(final CharSequence s, final int start, final int before, final int count) {
                        if (searchRunnable != null) {
                            searchHandler.removeCallbacks(searchRunnable);
                        }

                        final String query = s.toString().trim();
                        searchRunnable = () -> performSearch(query);
                        searchHandler.postDelayed(searchRunnable, 250);
                    }

                    @Override
                    public void afterTextChanged(final Editable s) {
                    }
                });
    }

    @Override
    public void onDestroyView() {
        Optional.ofNullable(searchRunnable).ifPresent(searchHandler::removeCallbacks);
        searchRunnable = null;
        super.onDestroyView();
        binding = null;
    }

    private String getRequestKey() {
        return requireArguments().getString(ARG_REQUEST_KEY);
    }

    @SuppressLint("MissingPermission")
    private void performSearch(final String query) {
        new PlacesSearch(requireContext()).search(query, adapter::setSearchResults);
    }

    private static MapObject toMapObject(final SearchResult searchResult) {
        return MapObject.createMapObject(
                MapObject.SEARCH,
                searchResult.name,
                searchResult.description != null ? searchResult.description.localizedFeatureType : "",
                searchResult.lat,
                searchResult.lon);
    }
}
