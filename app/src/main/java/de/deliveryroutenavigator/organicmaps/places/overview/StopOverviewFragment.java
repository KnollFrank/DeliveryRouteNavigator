package de.deliveryroutenavigator.organicmaps.places.overview;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentResultListener;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.common.Lists;
import de.deliveryroutenavigator.databinding.FragmentStopOverviewBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesResultHelper;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Routes;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;

public class StopOverviewFragment extends Fragment {

    private FragmentStopOverviewBinding binding;
    private final List<MapObject> stops = new ArrayList<>();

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
        {
            final String requestKeySearchResult = "request_key_search_result";
            getParentFragmentManager().setFragmentResultListener(
                    requestKeySearchResult,
                    getViewLifecycleOwner(),
                    new FragmentResultListener() {

                        @Override
                        public void onFragmentResult(@NonNull final String requestKey, @NonNull final Bundle bundle) {
                            getParentFragmentManager().clearFragmentResult(requestKey);
                            onSearchResultSelected(SearchPlacesResultHelper.bundleToMapObject(bundle));
                        }
                    });
            binding.btnAddStop.setOnClickListener(
                    _view ->
                            PlacesNavigatorProvider
                                    .getPlacesNavigator(this)
                                    .openSearchPlaces(requestKeySearchResult));
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void onSearchResultSelected(final MapObject searchResult) {
        stops.add(searchResult);
        renderSelectedStop(searchResult);
        renderAllStops(stops);
        RoutePreviewDialog.show(
                new Route(
                        stops
                                .stream()
                                .map(Stop::new)
                                .toList()),
                OptimizationType.ANY_DESTINATION,
                route -> {
                },
                requireContext());
    }

    private void renderSelectedStop(final MapObject stop) {
        binding.tvSelectedStop.setText(stop.getTitle());
        binding.tvSelectedStop.setVisibility(View.VISIBLE);
    }

    private void renderAllStops(final List<MapObject> stops) {
        binding.tvAllStops.setText(toString(stops));
        binding.tvAllStops.setVisibility(View.VISIBLE);
        Routes.setRouteOnMap(stops);
        ZoomHelper.zoomToFitAllStops(stops);
    }

    private static void zoomToFitLatestStop(final List<MapObject> stops) {
        Lists.getLast(stops).ifPresent(ZoomHelper::zoomToFitStop);
    }

    private static String toString(final List<MapObject> stops) {
        return stops
                .stream()
                .map(MapObject::getTitle)
                .collect(Collectors.joining(", "));
    }
}
