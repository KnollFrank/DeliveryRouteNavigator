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
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorFactory;

public class SearchPlacesFragment extends Fragment {

    private PlacesSearchAdapter adapter;
    private Runnable searchRunnable;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(final @NonNull LayoutInflater inflater,
                             final @Nullable ViewGroup container,
                             final @Nullable Bundle savedInstanceState) {
        // FK-TODO: use FragmentSearchPlacesBinding analogous to StopOverviewFragment
        return inflater.inflate(R.layout.fragment_search_places, container, false);
    }

    @Override
    public void onViewCreated(final @NonNull View view, final @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final RecyclerView recyclerView = view.findViewById(R.id.recycler_view_suggestions);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter =
                new PlacesSearchAdapter(
                        searchResult -> {
                            final SearchResultViewModel searchResultViewModel = SearchResultViewModel.of(requireActivity());
                            searchResultViewModel.selectSearchResult(searchResult);
                            PlacesNavigatorFactory.createPlacesNavigator(this).goBack();
                        });
        recyclerView.setAdapter(adapter);
        view
                .<EditText>findViewById(R.id.edit_text_search)
                .addTextChangedListener(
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