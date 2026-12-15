package de.deliveryroutenavigator.organicmaps.places;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import de.deliveryroutenavigator.databinding.FragmentStopOverviewBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorFactory;

public class StopOverviewFragment extends Fragment {

    private FragmentStopOverviewBinding binding;

    @Nullable
    @Override
    public View onCreateView(final @NonNull LayoutInflater inflater,
                             final @Nullable ViewGroup container,
                             final @Nullable Bundle savedInstanceState) {
        binding = FragmentStopOverviewBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(final @NonNull View view, final @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        final SearchResultViewModel searchResultViewModel = SearchResultViewModel.of(requireActivity());
        binding.btnAddStop.setOnClickListener(
                _view -> PlacesNavigatorFactory.createPlacesNavigator(this).openSearchPlaces());
        searchResultViewModel.getSelectedSearchResult().observe(
                getViewLifecycleOwner(),
                searchResult -> {
                    binding.tvSelectedStop.setText(searchResult.getTitle(requireContext()));
                    binding.tvSelectedStop.setVisibility(View.VISIBLE);
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
