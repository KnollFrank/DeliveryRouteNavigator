package de.deliveryroutenavigator.organicmaps.places.overview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentResultListener;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.Lists;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationProvider;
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

    private static final String REQUEST_KEY_SEARCH_RESULT = "request_key_search_result";

    private FragmentStopOverviewBinding binding;
    private StopsAdapter stopsAdapter;
    private ItemTouchHelper itemTouchHelper;
    private Route route = new Route(List.of());
    @Nullable
    private List<Stop> dragStartStops;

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
        final Context context = requireContext();
        stopsAdapter = new StopsAdapter(new StopsAdapter.StopsListener() {

            @Override
            public void onStopClicked(final int position) {
                if (isReordering()) {
                    return;
                }
                PlacesNavigatorProvider
                        .getPlacesNavigator(StopOverviewFragment.this)
                        .openStopDetail(position);
            }

            @Override
            public void onStopDeleteClicked(@NonNull final RecyclerView.ViewHolder viewHolder) {
                final int position = viewHolder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION
                        || isReordering()
                        || position >= route.stops().size()) {
                    return;
                }
                final Route updatedRoute = route.withoutStop(position);
                applyRoute(updatedRoute, !updatedRoute.stops().isEmpty());
            }

            @Override
            public void onStartDrag(@NonNull final RecyclerView.ViewHolder viewHolder) {
                if (!isReordering()
                        && itemTouchHelper != null
                        && viewHolder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }

            @Override
            public void onAddStopClicked() {
                if (isReordering()) {
                    return;
                }
                PlacesNavigatorProvider
                        .getPlacesNavigator(StopOverviewFragment.this)
                        .openSearchPlaces(REQUEST_KEY_SEARCH_RESULT);
            }
        });

        binding.recyclerViewStops.setLayoutManager(new LinearLayoutManager(context));
        binding.recyclerViewStops.addItemDecoration(new RoundedSectionItemDecoration(context));
        binding.recyclerViewStops.addItemDecoration(new SectionDividerItemDecoration(context));
        binding.recyclerViewStops.setAdapter(stopsAdapter);
        itemTouchHelper = new ItemTouchHelper(new StopItemTouchHelperCallback(context));
        itemTouchHelper.attachToRecyclerView(binding.recyclerViewStops);
        binding.recyclerViewStops.addItemDecoration(new RoutePointsConnectorItemDecoration(context));

        final RoutingStateViewModel routingViewModel = RoutingStateViewModel.of(requireActivity());
        routingViewModel
                .getCurrentRouteLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        currentRoute -> {
                            if (currentRoute != null && !isReordering()) {
                                route = currentRoute;
                                stopsAdapter.setRoute(currentRoute, OptimizationType.ANY_DESTINATION);
                                updateNavigationActionsVisibility(currentRoute);
                            }
                        });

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
        routingViewModel
                .isRouteReadyForNavigation()
                .observe(
                        getViewLifecycleOwner(),
                        ready -> {
                            final boolean isReady = Boolean.TRUE.equals(ready);
                            binding.btnStartNavigation.setEnabled(isReady);
                            binding.btnStartSimulation.setEnabled(isReady);
                        });
        setFragmentResultListener(this::onSearchResultSelected, REQUEST_KEY_SEARCH_RESULT);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        dragStartStops = null;
        itemTouchHelper = null;
        stopsAdapter = null;
        binding = null;
    }

    private boolean isReordering() {
        return dragStartStops != null;
    }

    private void updateNavigationActionsVisibility(@NonNull final Route currentRoute) {
        if (binding == null) {
            return;
        }
        binding.layoutNavigationActions.setVisibility(
                currentRoute.stops().isEmpty() ? View.GONE : View.VISIBLE);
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

    // FK-TODO: refactor, das ist zu chaotisch
    private void onSearchResultSelected(final MapObject searchResult) {
        final Stop newStop = new Stop(searchResult);
        if (!route.stops().isEmpty() || searchResult.isMyPosition()) {
            applyRoute(concat(route, newStop), true);
            return;
        }
        addFirstStopFromCurrentLocation(newStop);
    }

    @SuppressLint("MissingPermission")
    private void addFirstStopFromCurrentLocation(final Stop firstStop) {
        LocationProvider
                .of(requireContext().getApplicationContext())
                .fetchCurrentLocation(
                        locationOptional -> {
                            if (!isAdded()) {
                                return;
                            }
                            if (locationOptional.isEmpty()) {
                                showLocationUnavailable();
                                return;
                            }
                            final Stop startStop = createMyPositionStop(locationOptional.orElseThrow());
                            applyRoute(buildRouteWithStart(startStop, firstStop), true);
                        });
    }

    private Route buildRouteWithStart(final Stop startStop, final Stop newStop) {
        if (!route.stops().isEmpty() && route.stops().get(0).mapObject().isMyPosition()) {
            return concat(route, newStop);
        }
        final List<Stop> stops = new ArrayList<>();
        stops.add(startStop);
        stops.addAll(route.stops());
        stops.add(newStop);
        return new Route(stops);
    }

    private void applyRoute(@NonNull final Route updatedRoute, final boolean zoomToFit) {
        route = updatedRoute;
        final RoutingStateViewModel routingViewModel = RoutingStateViewModel.of(requireActivity());
        routingViewModel.clearNotifiedStops();
        Routes.setRouteOnMap(route);
        routingViewModel.setCurrentRoute(route);
        if (zoomToFit && !route.stops().isEmpty()) {
            ZoomHelper.zoomToFitRoute(route);
        }
        if (stopsAdapter != null) {
            stopsAdapter.setRoute(route, OptimizationType.ANY_DESTINATION);
        }
        updateNavigationActionsVisibility(route);
    }

    private Stop createMyPositionStop(@NonNull final Location location) {
        final MapObject myPosition =
                MapObject.createMapObject(
                        MapObject.MY_POSITION,
                        getString(R.string.my_position),
                        "",
                        location.getLatitude(),
                        location.getLongitude());
        return new Stop(myPosition);
    }

    private void showLocationUnavailable() {
        Toast
                .makeText(requireContext(), R.string.navigation_location_unavailable, Toast.LENGTH_SHORT)
                .show();
    }

    private static Route concat(final Route route, final Stop stop) {
        return new Route(Lists.concat(route.stops(), stop));
    }

    private class StopItemTouchHelperCallback extends ItemTouchHelper.Callback {

        private final int dragBackgroundColor;
        private final int selectableItemBackgroundRes;
        private final float dragElevationPx;
        private final float dragOffsetXPx;
        private int dragGeneration;

        StopItemTouchHelperCallback(@NonNull final Context context) {
            this.dragBackgroundColor = ContextCompat.getColor(context, R.color.manage_route_background);
            final TypedValue outValue = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
            this.selectableItemBackgroundRes = outValue.resourceId;
            final PixelConverter converter = PixelConverter.of(context.getResources().getDisplayMetrics());
            this.dragElevationPx = converter.dpToPx(6);
            this.dragOffsetXPx = converter.dpToPx(4);
        }

        @Override
        public int getMovementFlags(@NonNull final RecyclerView recyclerView,
                                    @NonNull final RecyclerView.ViewHolder viewHolder) {
            if (!(viewHolder instanceof ViewHolder)
                    || stopsAdapter == null
                    || stopsAdapter.getStopCount() < 2) {
                return 0;
            }
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean canDropOver(@NonNull final RecyclerView recyclerView,
                                   @NonNull final RecyclerView.ViewHolder current,
                                   @NonNull final RecyclerView.ViewHolder target) {
            if (!(target instanceof ViewHolder) || stopsAdapter == null) {
                return false;
            }
            final int pos = target.getBindingAdapterPosition();
            return pos >= 0 && pos < stopsAdapter.getStopCount();
        }

        @Override
        public void onSelectedChanged(@Nullable final RecyclerView.ViewHolder viewHolder, final int actionState) {
            if (viewHolder != null
                    && actionState == ItemTouchHelper.ACTION_STATE_DRAG
                    && stopsAdapter != null) {
                ++dragGeneration;
                if (!isReordering()) {
                    dragStartStops = stopsAdapter.getStops();
                }
                viewHolder.itemView.setBackgroundColor(dragBackgroundColor);
                viewHolder.itemView.setTranslationX(-dragOffsetXPx);
                viewHolder.itemView.setTranslationZ(dragElevationPx);
            }
            super.onSelectedChanged(viewHolder, actionState);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }

        @Override
        public boolean isItemViewSwipeEnabled() {
            return false;
        }

        @Override
        public boolean onMove(@NonNull final RecyclerView recyclerView,
                              @NonNull final RecyclerView.ViewHolder viewHolder,
                              @NonNull final RecyclerView.ViewHolder target) {
            if (stopsAdapter == null) {
                return false;
            }
            stopsAdapter.moveStop(viewHolder, target);
            return true;
        }

        @Override
        public void onSwiped(@NonNull final RecyclerView.ViewHolder viewHolder, final int direction) {
        }

        @Override
        public void clearView(@NonNull final RecyclerView recyclerView,
                              @NonNull final RecyclerView.ViewHolder viewHolder) {
            super.clearView(recyclerView, viewHolder);
            viewHolder.itemView.setTranslationX(0f);
            viewHolder.itemView.setTranslationZ(0f);
            viewHolder.itemView.setBackgroundResource(selectableItemBackgroundRes);
            if (!isReordering() || stopsAdapter == null) {
                return;
            }
            final List<Stop> currentStops = stopsAdapter.getStops();
            final List<Stop> newOrder = !currentStops.equals(dragStartStops) ? currentStops : null;
            final int generation = dragGeneration;
            recyclerView.post(() -> {
                if (generation != dragGeneration || !isReordering()) {
                    return;
                }
                dragStartStops = null;
                if (!isAdded() || binding == null || !recyclerView.isAttachedToWindow()) {
                    return;
                }
                if (newOrder != null) {
                    applyRoute(new Route(newOrder), false);
                } else if (stopsAdapter != null) {
                    stopsAdapter.setRoute(route, OptimizationType.ANY_DESTINATION);
                }
            });
        }
    }
}
