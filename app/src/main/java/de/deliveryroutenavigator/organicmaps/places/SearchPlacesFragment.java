package de.deliveryroutenavigator.organicmaps.places;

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

import de.deliveryroutenavigator.databinding.FragmentSearchPlacesBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorFactory;

public class SearchPlacesFragment extends Fragment {

    private FragmentSearchPlacesBinding binding;
    private PlacesSearchAdapter adapter;
    private Runnable searchRunnable;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());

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
                            final SearchResultViewModel searchResultViewModel = SearchResultViewModel.of(requireActivity());
                            searchResultViewModel.selectSearchResult(searchResult);
                            PlacesNavigatorFactory.createPlacesNavigator(this).goBack();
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

    @SuppressLint("MissingPermission")
    private void performSearch(final String query) {
        new PlacesSearch(requireContext()).search(query, adapter::setSearchResults);
    }
}