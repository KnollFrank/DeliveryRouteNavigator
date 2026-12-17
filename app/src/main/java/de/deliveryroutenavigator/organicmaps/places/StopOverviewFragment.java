package de.deliveryroutenavigator.organicmaps.places;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.routing.RouteMarkType;
import app.organicmaps.sdk.routing.RoutingController;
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

    private final List<MapObject> stops = new ArrayList<>();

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
                    stops.add(
                            MapObject.createMapObject(
                                    MapObject.SEARCH,
                                    searchResult.name,
                                    searchResult.description != null ? searchResult.description.localizedFeatureType : "",
                                    searchResult.lat,
                                    searchResult.lon));
                    updateRouteOnMap(stops);
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private static void updateRouteOnMap(final List<MapObject> stops) {
        Framework.nativeRemoveRoutePoints();
        for (int i = 0; i < stops.size(); i++) {
            final MapObject stop = stops.get(i);
            Framework.nativeAddRoutePoint(
                    stop.getTitle(),
                    stop.getSubtitle(),
                    getType(i, stops.size()),
                    stop.isMyPosition(),
                    stop.getLat(),
                    stop.getLon(),
                    true);
        }
        if (stops.size() >= 2) {
            RoutingController.get().launchPlanning();
            RoutingController.get().checkAndBuildRoute();
        }
    }

    private static RouteMarkType getType(final int index, final int size) {
        if (index == 0) {
            return RouteMarkType.Start;
        } else if (index == size - 1) {
            return RouteMarkType.Finish;
        } else {
            return RouteMarkType.Intermediate;
        }
    }
}
