package de.deliveryroutenavigator.organicmaps.places.overview;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentResultListener;
import androidx.recyclerview.widget.LinearLayoutManager;

import java.util.List;
import java.util.function.Consumer;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.common.Lists;
import de.deliveryroutenavigator.databinding.FragmentStopOverviewBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesResultHelper;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Routes;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;

public class StopOverviewFragment extends Fragment {

    private FragmentStopOverviewBinding binding;
    private Route route = new Route(List.of());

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
        final StopsAdapter stopsAdapter = new StopsAdapter();
        final String requestKeySearchResult = "request_key_search_result";
        binding.recyclerViewStops.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.recyclerViewStops.setAdapter(stopsAdapter);
        binding.btnAddStop.setOnClickListener(
                _view ->
                        PlacesNavigatorProvider
                                .getPlacesNavigator(this)
                                .openSearchPlaces(requestKeySearchResult));
        binding.btnStartNavigation.setOnClickListener(
                _view -> {
                    if (requireActivity() instanceof final NavigationHost host) {
                        host.startNavigation();
                    }
                });
        binding.btnStartSimulation.setOnClickListener(
                _view -> {
                    if (requireActivity() instanceof final NavigationHost host) {
                        host.startSimulatedNavigation();
                    }
                });
        RoutingStateViewModel
                .of(requireActivity())
                .isRouteReadyForNavigation()
                .observe(
                        getViewLifecycleOwner(),
                        ready -> {
                            final boolean isReady = Boolean.TRUE.equals(ready);
                            binding.btnStartNavigation.setEnabled(isReady);
                            binding.btnStartSimulation.setEnabled(isReady);
                        });
        setFragmentResultListener(
                searchResult -> onSearchResultSelected(searchResult, stopsAdapter),
                requestKeySearchResult);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void setFragmentResultListener(final Consumer<MapObject> onSearchResultSelected,
                                           final String requestKeySearchResult) {
        getParentFragmentManager().setFragmentResultListener(
                requestKeySearchResult,
                getViewLifecycleOwner(),
                new FragmentResultListener() {

                    @Override
                    public void onFragmentResult(@NonNull final String requestKey, @NonNull final Bundle bundle) {
                        getParentFragmentManager().clearFragmentResult(requestKey);
                        onSearchResultSelected.accept(SearchPlacesResultHelper.bundleToMapObject(bundle));
                    }
                });
    }

    private void onSearchResultSelected(final MapObject searchResult, final StopsAdapter stopsAdapter) {
        route = concat(route, new Stop(searchResult));
        Routes.setRouteOnMap(route);
        RoutingStateViewModel.of(requireActivity()).setCurrentRoute(route);
        ZoomHelper.zoomToFitRoute(route);
        stopsAdapter.setRoute(route, OptimizationType.ANY_DESTINATION);
    }

    private static Route concat(final Route route, final Stop stop) {
        return new Route(Lists.concat(route.stops(), stop));
    }

    private static void zoomToFitLatestStop(final List<Stop> stops) {
        Lists.getLast(stops).ifPresent(ZoomHelper::zoomToFitStop);
    }
}
