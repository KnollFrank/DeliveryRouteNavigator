package de.deliveryroutenavigator.organicmaps.places;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import de.deliveryroutenavigator.R;

public class PhotonSuggestionsFragment extends Fragment {

    private PhotonSearchAdapter adapter;
    private List<PhotonPlace> pendingPlaces;
    private Runnable searchRunnable;
    private final Handler searchHandler = new Handler(Looper.getMainLooper());
    private ItemViewModel viewModel;

    @Nullable
    @Override
    public View onCreateView(final @NonNull LayoutInflater inflater,
                             final @Nullable ViewGroup container,
                             final @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_search_places, container, false);
    }

    @Override
    public void onViewCreated(final @NonNull View view, final @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = ItemViewModel.of(requireActivity());
        final RecyclerView recyclerView = view.findViewById(R.id.recycler_view_suggestions);
        recyclerView.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter =
                new PhotonSearchAdapter(
                        new PhotonSearchAdapter.OnPlaceClickListener() {

                            @Override
                            public void onPlaceClick(final PhotonPlace place) {
                                viewModel.selectItem(place);
                            }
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
                                searchRunnable = () -> performPhotonLiveSearch(query, view);
                                searchHandler.postDelayed(searchRunnable, 250);
                            }

                            @Override
                            public void afterTextChanged(final Editable s) {
                            }
                        });
        if (pendingPlaces != null) {
            adapter.setPlaces(pendingPlaces);
        }
    }

    public void setSuggestions(final List<PhotonPlace> places) {
        pendingPlaces = places;
        if (adapter != null) {
            adapter.setPlaces(places);
        }
    }

    private void performPhotonLiveSearch(final String query, final View view) {
        PhotonSearchHelper.search(
                query,
                new PhotonSearchHelper.PhotonCallback() {

                    @Override
                    public void onResults(final List<PhotonPlace> results) {
                        setSuggestions(results);
                    }

                    @Override
                    public void onError(final String errorMessage) {
                        Log.e(PhotonSuggestionsFragment.this.getClass().getSimpleName(), errorMessage);
                    }
                });
    }
}