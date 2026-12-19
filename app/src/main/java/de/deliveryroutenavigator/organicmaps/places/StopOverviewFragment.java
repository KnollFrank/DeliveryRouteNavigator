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

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.common.Lists;
import de.deliveryroutenavigator.databinding.FragmentStopOverviewBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorFactory;
import de.deliveryroutenavigator.organicmaps.routing.Routes;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;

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
        binding.btnAddStop.setOnClickListener(
                _view -> PlacesNavigatorFactory.createPlacesNavigator(this).openSearchPlaces());
        SearchResultViewModel
                .of(requireActivity())
                .getSelectedSearchResult()
                .observe(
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
                            Routes.setRouteOnMap(stops);
                            ZoomHelper.zoomToFitAllStops(stops);
                        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private static void zoomToFitLatestStop(final List<MapObject> stops) {
        Lists.getLast(stops).ifPresent(ZoomHelper::zoomToFitStop);
    }
}
