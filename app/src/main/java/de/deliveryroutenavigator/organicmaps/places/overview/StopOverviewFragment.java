package de.deliveryroutenavigator.organicmaps.places.overview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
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
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.Lists;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.BottomSheetHost;
import de.deliveryroutenavigator.databinding.FragmentStopOverviewBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesResultHelper;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteDistanceFormatter;
import de.deliveryroutenavigator.organicmaps.routing.RouteOptimizer;
import de.deliveryroutenavigator.organicmaps.routing.Routes;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;

public class StopOverviewFragment extends Fragment {

    private static final String REQUEST_KEY_SEARCH_RESULT = "request_key_search_result";
    private static final OptimizationType OPTIMIZATION_TYPE = OptimizationType.ANY_DESTINATION;

    private final ExecutorService optimizationExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RouteOptimizationProgressDialog progressDialog = new RouteOptimizationProgressDialog();

    private FragmentStopOverviewBinding binding;
    private StopsAdapter stopsAdapter;
    private ItemTouchHelper itemTouchHelper;
    private Route route = new Route(List.of());
    @Nullable
    private List<Stop> dragStartStops;
    private boolean routeReadyForNavigation;
    private boolean routeBuilding;
    @Nullable
    private Double routeDistanceKm;
    private boolean isOptimizing;
    private boolean routeOptimizationPhaseStarted;
    private int optimizationGeneration;
    @Nullable
    private AtomicBoolean activeOptimizationCanceled;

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
                if (isBusy()) {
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
                        || isBusy()
                        || position >= route.stops().size()) {
                    return;
                }
                final Route updatedRoute = route.withoutStop(position);
                applyRoute(updatedRoute, !updatedRoute.stops().isEmpty());
            }

            @Override
            public void onStartDrag(@NonNull final RecyclerView.ViewHolder viewHolder) {
                if (!isBusy()
                        && itemTouchHelper != null
                        && viewHolder.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }

            @Override
            public void onAddStopClicked() {
                if (isBusy()) {
                    return;
                }
                if (requireActivity() instanceof final BottomSheetHost host) {
                    host.expandBottomSheet();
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
                                stopsAdapter.setRoute(currentRoute, OPTIMIZATION_TYPE);
                                updateNavigationActionsVisibility(currentRoute);
                                updateActionButtonsState();
                                updateRouteLength();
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
        binding.btnSortRoute.setOnClickListener(_view -> sortCurrentRoute());
        routingViewModel
                .isRouteReadyForNavigation()
                .observe(
                        getViewLifecycleOwner(),
                        ready -> {
                            routeReadyForNavigation = Boolean.TRUE.equals(ready);
                            updateActionButtonsState();
                        });
        routingViewModel
                .isRouteBuilding()
                .observe(
                        getViewLifecycleOwner(),
                        building -> {
                            routeBuilding = Boolean.TRUE.equals(building);
                            updateRouteLength();
                        });
        routingViewModel
                .getRouteDistanceKm()
                .observe(
                        getViewLifecycleOwner(),
                        distanceKm -> {
                            routeDistanceKm = distanceKm;
                            updateRouteLength();
                        });
        setFragmentResultListener(this::onSearchResultSelected, REQUEST_KEY_SEARCH_RESULT);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelCurrentOptimization(false);
        mainHandler.removeCallbacksAndMessages(null);
        dragStartStops = null;
        itemTouchHelper = null;
        stopsAdapter = null;
        binding = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        optimizationExecutor.shutdownNow();
    }

    private boolean isReordering() {
        return dragStartStops != null;
    }

    private boolean isBusy() {
        return isReordering() || isOptimizing;
    }

    private void updateNavigationActionsVisibility(@NonNull final Route currentRoute) {
        if (binding == null) {
            return;
        }
        binding.layoutNavigationActions.setVisibility(
                currentRoute.stops().isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void updateActionButtonsState() {
        if (binding == null) {
            return;
        }
        final boolean canNavigate = routeReadyForNavigation && !isOptimizing;
        binding.btnStartNavigation.setEnabled(canNavigate);
        binding.btnStartSimulation.setEnabled(canNavigate);

        final int minStopsToSort = OPTIMIZATION_TYPE == OptimizationType.FIXED_DESTINATION ? 4 : 3;
        binding.btnSortRoute.setEnabled(!isBusy() && route.stops().size() >= minStopsToSort);
        binding.btnSortRoute.setText(isOptimizing ? R.string.sorting_route : R.string.sort_route);
    }

    private void updateRouteLength() {
        if (binding == null) {
            return;
        }
        if (route.stops().size() < 2) {
            binding.tvRouteLength.setVisibility(View.GONE);
            return;
        }
        if (routeDistanceKm != null) {
            binding.tvRouteLength.setText(
                    getString(
                            R.string.route_length_km,
                            RouteDistanceFormatter.formatKilometers(routeDistanceKm, Locale.getDefault())));
            binding.tvRouteLength.setVisibility(View.VISIBLE);
        } else if (routeBuilding) {
            binding.tvRouteLength.setText(R.string.route_length_calculating);
            binding.tvRouteLength.setVisibility(View.VISIBLE);
        } else {
            binding.tvRouteLength.setVisibility(View.GONE);
        }
    }

    private void sortCurrentRoute() {
        final int minStopsToSort = OPTIMIZATION_TYPE == OptimizationType.FIXED_DESTINATION ? 4 : 3;
        if (isBusy() || route.stops().size() < minStopsToSort) {
            return;
        }
        final Route routeToOptimize = route;
        final boolean fixDestination = OPTIMIZATION_TYPE == OptimizationType.FIXED_DESTINATION;
        final int generation = ++optimizationGeneration;
        final AtomicBoolean canceled = new AtomicBoolean(false);
        activeOptimizationCanceled = canceled;
        isOptimizing = true;
        routeOptimizationPhaseStarted = false;
        updateActionButtonsState();
        final int stopCount = routeToOptimize.stops().size();
        final int totalMatrixEntries = stopCount * (stopCount - 1);
        progressDialog.show(
                requireContext(),
                getString(R.string.route_sort_distance_matrix_progress, 0, totalMatrixEntries),
                () -> cancelCurrentOptimization(true));

        final RouteOptimizer.OptimizationProgressListener progressListener =
                new RouteOptimizer.OptimizationProgressListener() {

                    @Override
                    public void onDistanceMatrixProgress(final int completedEntries, final int totalEntries) {
                        mainHandler.post(
                                () -> onDistanceMatrixEntryProgress(generation, completedEntries, totalEntries));
                    }

                    @Override
                    public void onRouteOptimizationProgress(final int progressPercentage) {
                        mainHandler.post(
                                () -> StopOverviewFragment.this.onRouteOptimizationProgress(
                                        generation, progressPercentage));
                    }
                };

        optimizationExecutor.execute(() -> {
            final Route optimizedRoute =
                    optimizeRouteSafely(
                            routeToOptimize,
                            fixDestination,
                            progressListener,
                            canceled::get);
            mainHandler.post(
                    () -> onRouteOptimizationFinished(
                            generation,
                            routeToOptimize,
                            optimizedRoute,
                            canceled.get()));
        });
    }

    private void cancelCurrentOptimization(final boolean showFeedback) {
        ++optimizationGeneration;
        if (activeOptimizationCanceled != null) {
            activeOptimizationCanceled.set(true);
            activeOptimizationCanceled = null;
        }
        isOptimizing = false;
        routeOptimizationPhaseStarted = false;
        progressDialog.dismiss();
        updateActionButtonsState();
        if (showFeedback && isAdded()) {
            Toast.makeText(requireContext(), R.string.route_sort_canceled, Toast.LENGTH_SHORT).show();
        }
    }

    private void onDistanceMatrixEntryProgress(final int generation,
                                               final int completedEntries,
                                               final int totalEntries) {
        if (generation != optimizationGeneration
                || !isOptimizing
                || routeOptimizationPhaseStarted
                || !isAdded()
                || binding == null) {
            return;
        }
        final int progressPercentage =
                RouteOptimizer.calculateProgressPercentage(completedEntries, totalEntries);
        progressDialog.updateProgress(
                requireContext(),
                getString(R.string.route_sort_distance_matrix_progress, completedEntries, totalEntries),
                progressPercentage);
    }

    private void onRouteOptimizationProgress(final int generation, final int progressPercentage) {
        if (generation != optimizationGeneration || !isOptimizing || !isAdded() || binding == null) {
            return;
        }
        routeOptimizationPhaseStarted = true;
        progressDialog.updateProgress(
                requireContext(),
                getString(R.string.sorting_route),
                progressPercentage);
    }

    @Nullable
    private static Route optimizeRouteSafely(@NonNull final Route routeToOptimize,
                                             final boolean fixDestination,
                                             @NonNull final RouteOptimizer.OptimizationProgressListener progressListener,
                                             @NonNull final BooleanSupplier isCanceled) {
        try {
            return RouteOptimizer
                    .optimizeByRoadDistance(
                            routeToOptimize,
                            fixDestination,
                            progressListener,
                            isCanceled)
                    .orElse(null);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    private void onRouteOptimizationFinished(final int generation,
                                             @NonNull final Route originalRoute,
                                             @Nullable final Route optimizedRoute,
                                             final boolean wasCanceled) {
        if (generation != optimizationGeneration || !isAdded() || binding == null) {
            return;
        }
        activeOptimizationCanceled = null;
        isOptimizing = false;
        routeOptimizationPhaseStarted = false;
        progressDialog.dismiss();
        if (wasCanceled || !route.equals(originalRoute)) {
            updateActionButtonsState();
            return;
        }
        if (optimizedRoute != null) {
            applyRoute(optimizedRoute, true);
        } else {
            updateActionButtonsState();
            Toast.makeText(requireContext(), R.string.route_sort_failed, Toast.LENGTH_SHORT).show();
        }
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
        routingViewModel.clearSingleStopNavigation();
        Routes.setRouteOnMap(route);
        routingViewModel.setCurrentRoute(route);
        if (zoomToFit && !route.stops().isEmpty()) {
            ZoomHelper.zoomToFitRoute(route);
        }
        if (stopsAdapter != null) {
            stopsAdapter.setRoute(route, OPTIMIZATION_TYPE);
        }
        updateNavigationActionsVisibility(route);
        updateActionButtonsState();
        updateRouteLength();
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
                    || isOptimizing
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
                    updateActionButtonsState();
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
                } else {
                    if (stopsAdapter != null) {
                        stopsAdapter.setRoute(route, OPTIMIZATION_TYPE);
                    }
                    updateActionButtonsState();
                }
            });
        }
    }
}
