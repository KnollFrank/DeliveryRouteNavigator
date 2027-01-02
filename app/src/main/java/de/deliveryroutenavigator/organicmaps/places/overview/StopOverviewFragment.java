package de.deliveryroutenavigator.organicmaps.places.overview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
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

import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.location.LocationPermissionRequester;
import de.deliveryroutenavigator.common.location.LocationProvider;
import de.deliveryroutenavigator.common.ui.BottomSheetHost;
import de.deliveryroutenavigator.common.ui.BottomSheetScrollable;
import de.deliveryroutenavigator.databinding.FragmentStopOverviewBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesResultHelper;
import de.deliveryroutenavigator.organicmaps.routing.MapZoomHost;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteDistanceFormatter;
import de.deliveryroutenavigator.organicmaps.routing.RouteMapDownloadHost;
import de.deliveryroutenavigator.organicmaps.routing.RouteMissingMapsResolver;
import de.deliveryroutenavigator.organicmaps.routing.RouteNameFormatter;
import de.deliveryroutenavigator.organicmaps.routing.RouteOptimizer;
import de.deliveryroutenavigator.organicmaps.routing.RouteSchedule;
import de.deliveryroutenavigator.organicmaps.routing.RouteSortState;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.SingleStopNavigationSession;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.TimeWindowFormatter;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.organicmaps.routing.management.RouteManagementHost;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class StopOverviewFragment extends Fragment implements BottomSheetScrollable {

    private static final String REQUEST_KEY_SEARCH_START = "request_key_search_start";
    private static final String REQUEST_KEY_SEARCH_STOP = "request_key_search_stop";
    private static final String REQUEST_KEY_SEARCH_END = "request_key_search_end";
    private static final String TAG_PICKER_PLANNED_START = "picker_planned_start_time";
    private static final long CURRENT_LOCATION_ANCHOR_TIMEOUT_MS = 2000L;

    private final ExecutorService optimizationExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final RouteOptimizationProgressDialog progressDialog = new RouteOptimizationProgressDialog();

    private FragmentStopOverviewBinding binding;
    private StopsAdapter stopsAdapter;
    private ItemTouchHelper itemTouchHelper;
    private Route route = Route.empty();
    private RouteSortState routeSortState = RouteSortState.UNSORTED;
    @Nullable
    private ColorStateList defaultSortButtonBackgroundTint;
    @Nullable
    private ColorStateList defaultSortButtonTextColors;
    @Nullable
    private ColorStateList defaultSortButtonIconTint;
    @Nullable
    private List<Stop> dragStartDeliveryStops;
    @Nullable
    private SingleStopNavigationSession singleStopNavigationSession;
    private boolean routeBuilding;
    @Nullable
    private Double routeDistanceKm;
    @Nullable
    private RouteSchedule routeSchedule;
    private boolean pendingPostSortMissedWarningCheck;
    private boolean isOptimizing;
    private boolean routeOptimizationPhaseStarted;
    private int optimizationGeneration;
    @Nullable
    private AtomicBoolean activeOptimizationCanceled;
    private int baseScrollPaddingBottom;
    private int bottomSheetBottomInsetPx;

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
        baseScrollPaddingBottom = binding.stopOverviewScrollContent.getPaddingBottom();
        updateScrollBottomPadding();
        final Context context = requireContext();
        stopsAdapter = new StopsAdapter(new StopsAdapter.StopsListener() {

            @Override
            public void onStopClicked(final int routeStopIndex) {
                if (isBusy()) {
                    return;
                }
                final List<Stop> stops = route.stops();
                if (routeStopIndex >= 0 && routeStopIndex < stops.size()) {
                    final Stop stop = stops.get(routeStopIndex);
                    if (requireActivity() instanceof final MapZoomHost host) {
                        host.zoomToStop(stop);
                    } else if (Map.isEngineCreated()) {
                        ZoomHelper.zoomToFitStop(stop);
                    }
                }
                PlacesNavigatorProvider
                        .getPlacesNavigator(StopOverviewFragment.this)
                        .openStopDetail(routeStopIndex);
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
            public void onAddStartClicked() {
                openSearchPlaces(REQUEST_KEY_SEARCH_START, true);
            }

            @Override
            public void onAddStopClicked() {
                openSearchPlaces(REQUEST_KEY_SEARCH_STOP, false);
            }

            @Override
            public void onAddEndClicked() {
                openSearchPlaces(REQUEST_KEY_SEARCH_END, true);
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
        binding.layoutRouteHeader.setOnClickListener(_view -> {
            if (!isBusy() && requireActivity() instanceof final RouteManagementHost host) {
                host.openRouteManagement();
            }
        });
        routingViewModel
                .getActiveRouteMetaLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        activeRouteEntity -> {
                            if (activeRouteEntity != null) {
                                binding.tvActiveRouteName.setText(
                                        RouteNameFormatter.displayName(
                                                activeRouteEntity.name,
                                                activeRouteEntity.createdAt));
                            } else {
                                binding.tvActiveRouteName.setText(R.string.routes_overview_default_title);
                            }
                        });
        routingViewModel
                .getCurrentRouteLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        currentRoute -> {
                            if (currentRoute != null && !isReordering()) {
                                route = currentRoute;
                                stopsAdapter.setRoute(currentRoute);
                                updateNavigationActionsVisibility(currentRoute);
                                updatePlannedStartTimeUi();
                                updateActionButtonsState();
                                updateRouteLength();
                            }
                        });

        binding.btnStartNavigation.setOnClickListener(
                _view -> {
                    final int nextStopIndex = route.findNextNavigableStopIndex();
                    if (nextStopIndex >= 0 && requireActivity() instanceof final NavigationHost host) {
                        host.startNavigationToStop(nextStopIndex);
                    }
                });
        binding.btnStartSimulation.setOnClickListener(
                _view -> {
                    final int nextStopIndex = route.findNextNavigableStopIndex();
                    if (nextStopIndex >= 0 && requireActivity() instanceof final NavigationHost host) {
                        host.startSimulatedNavigationToStop(nextStopIndex);
                    }
                });
        binding.btnSortRoute.setOnClickListener(_view -> sortCurrentRoute());
        binding.btnPlannedStartTime.setOnClickListener(_view -> openPlannedStartTimePicker(routingViewModel));
        binding.btnResetPlannedStartTime.setOnClickListener(_view -> {
            if (!isBusy()) {
                routingViewModel.updatePlannedStartMinuteOfDay(null);
            }
        });
        defaultSortButtonBackgroundTint = binding.btnSortRoute.getBackgroundTintList();
        defaultSortButtonTextColors = binding.btnSortRoute.getTextColors();
        defaultSortButtonIconTint = binding.btnSortRoute.getIconTint();
        routingViewModel
                .getRouteSortStateLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        sortState -> {
                            routeSortState = sortState != null ? sortState : RouteSortState.UNSORTED;
                            updateActionButtonsState();
                        });
        routingViewModel
                .getSingleStopNavigationSessionLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        session -> {
                            singleStopNavigationSession = session;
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
        routingViewModel
                .getRouteSchedule()
                .observe(
                        getViewLifecycleOwner(),
                        schedule -> {
                            routeSchedule = schedule;
                            if (!isReordering() && stopsAdapter != null) {
                                stopsAdapter.setRouteSchedule(schedule);
                            }
                            updateRouteLength();
                            maybeShowPostSortMissedWindowWarning(schedule);
                        });
        setFragmentResultListener(this::onStartLocationSelected, REQUEST_KEY_SEARCH_START);
        setFragmentResultListener(this::onDeliveryStopSelected, REQUEST_KEY_SEARCH_STOP);
        setFragmentResultListener(this::onEndLocationSelected, REQUEST_KEY_SEARCH_END);
    }

    @Override
    public void onResume() {
        super.onResume();
        RoutingStateViewModel.of(requireActivity()).refreshScheduleAndSettingsState();
        updatePlannedStartTimeUi();
        updateActionButtonsState();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelCurrentOptimization(false);
        mainHandler.removeCallbacksAndMessages(null);
        dragStartDeliveryStops = null;
        singleStopNavigationSession = null;
        routeSchedule = null;
        pendingPostSortMissedWarningCheck = false;
        defaultSortButtonBackgroundTint = null;
        defaultSortButtonTextColors = null;
        defaultSortButtonIconTint = null;
        itemTouchHelper = null;
        stopsAdapter = null;
        baseScrollPaddingBottom = 0;
        binding = null;
    }

    @Override
    public void applyBottomSheetBottomInset(final int bottomInsetPx) {
        bottomSheetBottomInsetPx = Math.max(0, bottomInsetPx);
        updateScrollBottomPadding();
    }

    @Override
    public void scrollToTop() {
        if (binding != null) {
            binding.stopOverviewScroll.scrollTo(0, 0);
        }
    }

    private void updateScrollBottomPadding() {
        if (binding == null) {
            return;
        }
        final int desiredPaddingBottom = baseScrollPaddingBottom + bottomSheetBottomInsetPx;
        if (binding.stopOverviewScrollContent.getPaddingBottom() == desiredPaddingBottom) {
            return;
        }
        if (binding.stopOverviewScrollContent.isInLayout()) {
            binding.stopOverviewScrollContent.post(this::updateScrollBottomPadding);
            return;
        }
        binding.stopOverviewScrollContent.setPadding(
                binding.stopOverviewScrollContent.getPaddingLeft(),
                binding.stopOverviewScrollContent.getPaddingTop(),
                binding.stopOverviewScrollContent.getPaddingRight(),
                desiredPaddingBottom);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        optimizationExecutor.shutdownNow();
    }

    private void openSearchPlaces(@NonNull final String requestKey, final boolean allowCurrentLocation) {
        if (isBusy()) {
            return;
        }
        if (requireActivity() instanceof final BottomSheetHost host) {
            host.expandBottomSheet();
        }
        PlacesNavigatorProvider
                .getPlacesNavigator(StopOverviewFragment.this)
                .openSearchPlaces(requestKey, allowCurrentLocation);
    }

    private boolean isReordering() {
        return dragStartDeliveryStops != null;
    }

    private boolean isBusy() {
        return isReordering() || isOptimizing;
    }

    private void updateNavigationActionsVisibility(@NonNull final Route currentRoute) {
        if (binding == null) {
            return;
        }
        binding.layoutNavigationActions.setVisibility(
                currentRoute.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void updateActionButtonsState() {
        if (binding == null) {
            return;
        }
        final boolean hasNextStop = route.findNextNavigableStopIndex() >= 0;
        final boolean externalNavigationSelected =
                SettingsPreferences.of(requireContext()).getSingleStopNavigationApp().isExternal();
        binding.btnStartSimulation.setVisibility(externalNavigationSelected ? View.GONE : View.VISIBLE);
        if (externalNavigationSelected) {
            binding.btnStartNavigation.setEnabled(hasNextStop && !isBusy());
            binding.btnStartNavigation.setText(R.string.start_navigation);
        } else {
            final SingleStopNavigationSession session = singleStopNavigationSession;
            final boolean preparing = session != null && session.isPreparing();
            final boolean navigating = session != null && session.isNavigating();
            final boolean canStart = hasNextStop && !isBusy() && !preparing && !navigating;
            binding.btnStartNavigation.setEnabled(canStart);
            binding.btnStartSimulation.setEnabled(canStart);
            binding.btnStartNavigation.setText(
                    preparing && !session.simulated()
                            ? R.string.stop_detail_navigation_starting
                            : R.string.start_navigation);
            binding.btnStartSimulation.setText(
                    preparing && session.simulated()
                            ? R.string.stop_detail_navigation_starting
                            : R.string.start_simulation);
        }

        final boolean canOptimize = RouteOptimizer.canOptimize(route);
        final boolean needsResort =
                !isOptimizing && canOptimize && routeSortState == RouteSortState.NEEDS_RESORT;
        binding.btnSortRoute.setEnabled(!isBusy() && canOptimize);
        if (isOptimizing) {
            binding.btnSortRoute.setText(R.string.sorting_route);
        } else if (needsResort) {
            binding.btnSortRoute.setText(R.string.resort_route);
        } else {
            binding.btnSortRoute.setText(R.string.sort_route);
        }
        binding.btnPlannedStartTime.setEnabled(!isBusy());
        binding.btnResetPlannedStartTime.setEnabled(!isBusy());
        applySortButtonStyle(needsResort && !isBusy());
    }

    private void updatePlannedStartTimeUi() {
        if (binding == null) {
            return;
        }
        final Integer plannedStartMinute = route.plannedStartMinuteOfDay();
        if (plannedStartMinute != null) {
            final boolean is24Hour = DateFormat.is24HourFormat(requireContext());
            final String formatted = TimeWindowFormatter.formatMinuteOfDay(plannedStartMinute, is24Hour);
            binding.btnPlannedStartTime.setText(getString(R.string.route_start_time_planned, formatted));
            binding.btnResetPlannedStartTime.setVisibility(View.VISIBLE);
        } else {
            binding.btnPlannedStartTime.setText(R.string.route_start_time_now);
            binding.btnResetPlannedStartTime.setVisibility(View.GONE);
        }
    }

    private void openPlannedStartTimePicker(@NonNull final RoutingStateViewModel routingViewModel) {
        if (isBusy()) {
            return;
        }
        final Integer plannedStartMinute = route.plannedStartMinuteOfDay();
        final int initialMinuteOfDay =
                plannedStartMinute != null
                        ? plannedStartMinute
                        : TimeWindowFormatter.currentMinuteOfDay();
        final int timeFormat =
                DateFormat.is24HourFormat(requireContext())
                        ? TimeFormat.CLOCK_24H
                        : TimeFormat.CLOCK_12H;
        final MaterialTimePicker picker =
                new MaterialTimePicker.Builder()
                        .setTimeFormat(timeFormat)
                        .setHour(TimeWindowFormatter.hourOf(initialMinuteOfDay))
                        .setMinute(TimeWindowFormatter.minuteOf(initialMinuteOfDay))
                        .setTitleText(R.string.route_start_time_picker_title)
                        .build();
        picker.addOnPositiveButtonClickListener(_v -> {
            final int pickedMinuteOfDay =
                    TimeWindowFormatter.toMinuteOfDay(picker.getHour(), picker.getMinute());
            routingViewModel.updatePlannedStartMinuteOfDay(pickedMinuteOfDay);
        });
        picker.show(getChildFragmentManager(), TAG_PICKER_PLANNED_START);
    }

    private void applySortButtonStyle(final boolean highlighted) {
        if (binding == null) {
            return;
        }
        if (highlighted) {
            final Context context = requireContext();
            final int backgroundColor =
                    ContextCompat.getColor(context, R.color.sort_route_attention_background);
            final int foregroundColor =
                    ContextCompat.getColor(context, R.color.sort_route_attention_foreground);
            binding.btnSortRoute.setBackgroundTintList(ColorStateList.valueOf(backgroundColor));
            binding.btnSortRoute.setTextColor(foregroundColor);
            binding.btnSortRoute.setIconTint(ColorStateList.valueOf(foregroundColor));
            binding.btnSortRoute.setIconResource(R.drawable.ic_update);
        } else {
            binding.btnSortRoute.setBackgroundTintList(defaultSortButtonBackgroundTint);
            if (defaultSortButtonTextColors != null) {
                binding.btnSortRoute.setTextColor(defaultSortButtonTextColors);
            }
            binding.btnSortRoute.setIconTint(defaultSortButtonIconTint);
            binding.btnSortRoute.setIconResource(R.drawable.ic_sort);
        }
    }

    private void updateRouteLength() {
        if (binding == null) {
            return;
        }
        if (route.size() < 2) {
            binding.tvRouteLength.setVisibility(View.GONE);
            updateMissedTimeWindowsBanner(routeSchedule);
            return;
        }
        if (routeDistanceKm != null) {
            final String kmFormatted =
                    RouteDistanceFormatter.formatKilometers(routeDistanceKm, Locale.getDefault());
            if (routeSchedule != null) {
                final boolean is24Hour = DateFormat.is24HourFormat(requireContext());
                final String totalDuration = TimeWindowFormatter.formatCompactDuration(
                        routeSchedule.totalDurationSeconds(),
                        getString(R.string.time_unit_hour),
                        getString(R.string.time_unit_minute));
                final String endTime = TimeWindowFormatter.formatTimeOfDaySeconds(
                        routeSchedule.endTimeSeconds(), is24Hour);
                binding.tvRouteLength.setText(
                        getString(
                                R.string.route_summary_distance_duration_eta,
                                kmFormatted,
                                totalDuration,
                                endTime));
            } else {
                binding.tvRouteLength.setText(getString(R.string.route_length_km, kmFormatted));
            }
            binding.tvRouteLength.setVisibility(View.VISIBLE);
        } else if (routeBuilding) {
            binding.tvRouteLength.setText(R.string.route_length_calculating);
            binding.tvRouteLength.setVisibility(View.VISIBLE);
        } else {
            binding.tvRouteLength.setVisibility(View.GONE);
        }
        updateMissedTimeWindowsBanner(routeSchedule);
    }

    private void updateMissedTimeWindowsBanner(@Nullable final RouteSchedule schedule) {
        if (binding == null) {
            return;
        }
        final int missedCount = schedule != null ? schedule.missedTimeWindowCount() : 0;
        if (missedCount <= 0) {
            binding.layoutMissedTimeWindowsWarning.setVisibility(View.GONE);
            return;
        }
        binding.tvMissedTimeWindowsWarning.setText(
                missedCount == 1
                        ? getString(R.string.route_summary_missed_time_windows_one)
                        : getString(R.string.route_summary_missed_time_windows_many, missedCount));
        binding.layoutMissedTimeWindowsWarning.setVisibility(View.VISIBLE);
    }

    private void maybeShowPostSortMissedWindowWarning(@Nullable final RouteSchedule schedule) {
        if (!pendingPostSortMissedWarningCheck
                || schedule == null
                || schedule.stopSchedules().size() != route.size()) {
            return;
        }
        pendingPostSortMissedWarningCheck = false;
        final int missedCount = schedule.missedTimeWindowCount();
        if (missedCount > 0 && isAdded()) {
            final String message = missedCount == 1
                    ? getString(R.string.route_sort_missed_time_windows_warning_one)
                    : getString(R.string.route_sort_missed_time_windows_warning_many, missedCount);
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
        }
    }

    private void sortCurrentRoute() {
        if (isBusy() || !RouteOptimizer.canOptimize(route)) {
            return;
        }
        if (!RouteOptimizer.needsRoadDistanceOptimization(route)) {
            applyRoute(RouteOptimizer.reorderWithoutRoadDistance(route), true, true);
            return;
        }
        if (requireActivity() instanceof final RouteMapDownloadHost host
                && host.promptMissingMapsForRouteIfNeeded(route, false)) {
            return;
        }
        final Route routeToOptimize = route;
        final int generation = ++optimizationGeneration;
        final AtomicBoolean canceled = new AtomicBoolean(false);
        activeOptimizationCanceled = canceled;
        isOptimizing = true;
        routeOptimizationPhaseStarted = false;
        updateActionButtonsState();

        final boolean needsCurrentLocation =
                RouteOptimizer.needsCurrentLocationAnchor(routeToOptimize)
                        || RouteOptimizer.shouldRefreshMyPositionStart(routeToOptimize);
        if (!needsCurrentLocation) {
            startRoadDistanceOptimization(generation, routeToOptimize, null, canceled, false);
            return;
        }

        final Context context = requireContext();
        if (!LocationPermissionRequester.hasLocationPermission(context)) {
            startRoadDistanceOptimization(generation, routeToOptimize, null, canceled, false);
            return;
        }

        final Location savedLocation =
                DeliveryRouteNavigatorApplication
                        .getInstance(context)
                        .getOrganicMaps()
                        .getLocationHelper()
                        .getSavedLocation();
        if (LocationProvider.isFresh(savedLocation)) {
            final Stop anchor = createCurrentLocationAnchorIfMapAvailable(context, savedLocation);
            startRoadDistanceOptimization(generation, routeToOptimize, anchor, canceled, false);
            return;
        }

        progressDialog.show(
                context,
                getString(R.string.sorting_route),
                null,
                null,
                () -> cancelCurrentOptimization(true));
        fetchCurrentLocationAnchorAndOptimize(generation, routeToOptimize, canceled);
    }

    @SuppressLint("MissingPermission")
    private void fetchCurrentLocationAnchorAndOptimize(final int generation,
                                                       @NonNull final Route routeToOptimize,
                                                       @NonNull final AtomicBoolean canceled) {
        final AtomicBoolean resolved = new AtomicBoolean(false);
        final Runnable timeoutRunnable = () -> {
            if (!resolved.compareAndSet(false, true)) {
                return;
            }
            if (generation != optimizationGeneration
                    || !isOptimizing
                    || canceled.get()
                    || !isAdded()
                    || binding == null) {
                return;
            }
            startRoadDistanceOptimization(generation, routeToOptimize, null, canceled, true);
        };
        mainHandler.postDelayed(timeoutRunnable, CURRENT_LOCATION_ANCHOR_TIMEOUT_MS);

        LocationProvider
                .of(requireContext().getApplicationContext())
                .fetchCurrentLocation(locationOptional -> {
                    if (!resolved.compareAndSet(false, true)) {
                        return;
                    }
                    mainHandler.removeCallbacks(timeoutRunnable);
                    if (generation != optimizationGeneration
                            || !isOptimizing
                            || canceled.get()
                            || !isAdded()
                            || binding == null) {
                        return;
                    }
                    final Stop anchor = locationOptional
                            .map(location -> createCurrentLocationAnchorIfMapAvailable(requireContext(), location))
                            .orElse(null);
                    startRoadDistanceOptimization(generation, routeToOptimize, anchor, canceled, true);
                });
    }

    @Nullable
    private static Stop createCurrentLocationAnchorIfMapAvailable(@NonNull final Context context,
                                                                  @NonNull final Location location) {
        final MapObject currentLocationObject =
                MapObject.createMapObject(
                        MapObject.MY_POSITION,
                        context.getString(R.string.route_sort_stop_current_location),
                        "",
                        location.getLatitude(),
                        location.getLongitude());
        final String countryId = RouteMissingMapsResolver.findCountryIdForMapObject(currentLocationObject);
        if (countryId != null
                && RouteMissingMapsResolver.getMapAvailability(countryId)
                != RouteMissingMapsResolver.MapAvailability.AVAILABLE) {
            return null;
        }
        return new Stop(currentLocationObject);
    }

    private void startRoadDistanceOptimization(final int generation,
                                               @NonNull final Route routeToOptimize,
                                               @Nullable final Stop currentLocationAnchor,
                                               @NonNull final AtomicBoolean canceled,
                                               final boolean dialogAlreadyShown) {
        final List<RouteOptimizer.DistanceMatrixEntry> requiredEntries =
                RouteOptimizer.requiredMatrixEntries(routeToOptimize, currentLocationAnchor);
        final int totalMatrixEntries = requiredEntries.size();
        final RouteOptimizer.DistanceMatrixEntry initialEntry =
                requiredEntries.isEmpty() ? null : requiredEntries.get(0);
        final RoadLegCacheRepository legCacheRepository =
                DeliveryRouteNavigatorApplication
                        .getInstance(requireContext())
                        .getRoadLegCacheRepository();
        final String initialStatus =
                getString(R.string.route_sort_distance_matrix_progress, 0, totalMatrixEntries);
        final String initialFrom =
                formatStopLabel(routeToOptimize, initialEntry != null ? initialEntry.fromStopIndex() : -1);
        final String initialTo =
                formatStopLabel(routeToOptimize, initialEntry != null ? initialEntry.toStopIndex() : -1);
        if (dialogAlreadyShown) {
            progressDialog.updateProgress(requireContext(), initialStatus, initialFrom, initialTo, 0);
        } else {
            progressDialog.show(
                    requireContext(),
                    initialStatus,
                    initialFrom,
                    initialTo,
                    () -> cancelCurrentOptimization(true));
        }

        final RouteOptimizer.OptimizationProgressListener progressListener =
                new RouteOptimizer.OptimizationProgressListener() {

                    @Override
                    public void onDistanceMatrixProgress(
                            final int completedEntries,
                            final int totalEntries,
                            @Nullable final RouteOptimizer.DistanceMatrixEntry currentEntry) {
                        mainHandler.post(
                                () -> onDistanceMatrixEntryProgress(
                                        generation,
                                        routeToOptimize,
                                        completedEntries,
                                        totalEntries,
                                        currentEntry));
                    }

                    @Override
                    public void onRouteOptimizationProgress(final int progressPercentage) {
                        mainHandler.post(
                                () -> StopOverviewFragment.this.onRouteOptimizationProgress(
                                        generation, progressPercentage));
                    }
                };

        final RouteOptimizer.OptimizationOptions optimizationOptions =
                new RouteOptimizer.OptimizationOptions(
                        SettingsPreferences.of(requireContext()).getDefaultStopServiceDurationSeconds(),
                        TimeWindowFormatter.currentSecondsOfDay());

        optimizationExecutor.execute(() -> {
            final Route optimizedRoute =
                    optimizeRouteSafely(
                            routeToOptimize,
                            currentLocationAnchor,
                            legCacheRepository,
                            optimizationOptions,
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

    private void onDistanceMatrixEntryProgress(
            final int generation,
            @NonNull final Route routeToOptimize,
            final int completedEntries,
            final int totalEntries,
            @Nullable final RouteOptimizer.DistanceMatrixEntry currentEntry) {
        if (generation != optimizationGeneration
                || !isOptimizing
                || routeOptimizationPhaseStarted
                || !isAdded()
                || binding == null) {
            return;
        }
        final int progressPercentage =
                RouteOptimizer.calculateProgressPercentage(completedEntries, totalEntries);
        final String fromStopLabel = currentEntry != null
                ? formatStopLabel(routeToOptimize, currentEntry.fromStopIndex())
                : null;
        final String toStopLabel = currentEntry != null
                ? formatStopLabel(routeToOptimize, currentEntry.toStopIndex())
                : null;
        progressDialog.updateProgress(
                requireContext(),
                getString(R.string.route_sort_distance_matrix_progress, completedEntries, totalEntries),
                fromStopLabel,
                toStopLabel,
                progressPercentage);
    }

    @Nullable
    private String formatStopLabel(@NonNull final Route targetRoute, final int stopIndex) {
        return RouteOptimizationStopLabelFormatter.format(requireContext(), targetRoute, stopIndex);
    }

    private void onRouteOptimizationProgress(final int generation, final int progressPercentage) {
        if (generation != optimizationGeneration || !isOptimizing || !isAdded() || binding == null) {
            return;
        }
        routeOptimizationPhaseStarted = true;
        progressDialog.updateProgress(
                requireContext(),
                getString(R.string.sorting_route),
                null,
                null,
                progressPercentage);
    }

    @Nullable
    private static Route optimizeRouteSafely(@NonNull final Route routeToOptimize,
                                             @Nullable final Stop currentLocationAnchor,
                                             @NonNull final RoadLegCacheRepository legCacheRepository,
                                             @NonNull final RouteOptimizer.OptimizationOptions optimizationOptions,
                                             @NonNull final RouteOptimizer.OptimizationProgressListener progressListener,
                                             @NonNull final BooleanSupplier isCanceled) {
        try {
            return RouteOptimizer
                    .optimizeByRoadDistance(
                            routeToOptimize,
                            currentLocationAnchor,
                            legCacheRepository,
                            optimizationOptions,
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
            pendingPostSortMissedWarningCheck = true;
            applyRoute(optimizedRoute, true, true);
            maybeShowPostSortMissedWindowWarning(
                    RoutingStateViewModel.of(requireActivity()).getCurrentRouteSchedule());
        } else {
            updateActionButtonsState();
            final boolean promptedMissingMaps =
                    requireActivity() instanceof final RouteMapDownloadHost host
                            && host.promptMissingMapsForRouteIfNeeded(originalRoute, true);
            if (!promptedMissingMaps) {
                Toast.makeText(requireContext(), R.string.route_sort_failed, Toast.LENGTH_SHORT).show();
            }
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

    private void onStartLocationSelected(@NonNull final MapObject searchResult) {
        applyRoute(route.withStart(new Stop(searchResult)), true);
        notifyStopAddedForMapDownload(searchResult);
    }

    private void onDeliveryStopSelected(@NonNull final MapObject searchResult) {
        applyRoute(route.withAddedDeliveryStop(new Stop(searchResult)), true);
        notifyStopAddedForMapDownload(searchResult);
    }

    private void onEndLocationSelected(@NonNull final MapObject searchResult) {
        applyRoute(route.withEnd(new Stop(searchResult)), true);
        notifyStopAddedForMapDownload(searchResult);
    }

    private void notifyStopAddedForMapDownload(@NonNull final MapObject addedStop) {
        if (requireActivity() instanceof final RouteMapDownloadHost host) {
            host.onStopAddedToRoute(route, addedStop);
        }
    }

    private void applyRoute(@NonNull final Route updatedRoute, final boolean zoomToFit) {
        applyRoute(updatedRoute, zoomToFit, false);
    }

    private void applyRoute(@NonNull final Route updatedRoute,
                            final boolean zoomToFit,
                            final boolean markAsSorted) {
        route = updatedRoute;
        if (requireActivity() instanceof final NavigationHost host) {
            host.cancelPendingStopNavigation();
        }
        final RoutingStateViewModel routingViewModel = RoutingStateViewModel.of(requireActivity());
        routingViewModel.clearNotifiedStops();
        if (markAsSorted) {
            routingViewModel.setSortedCurrentRoute(route);
        } else {
            routingViewModel.setCurrentRoute(route);
        }
        if (zoomToFit && !route.isEmpty()) {
            if (requireActivity() instanceof final MapZoomHost host) {
                host.zoomToRoute(route);
            } else {
                ZoomHelper.zoomToFitRoute(route);
            }
        }
        if (stopsAdapter != null) {
            stopsAdapter.setRoute(route);
        }
        updateNavigationActionsVisibility(route);
        updateActionButtonsState();
        updateRouteLength();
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
                    || !stopsAdapter.isDraggableDeliveryStop(viewHolder.getBindingAdapterPosition())) {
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
            return stopsAdapter.isDraggableDeliveryStop(target.getBindingAdapterPosition());
        }

        @Override
        public void onSelectedChanged(@Nullable final RecyclerView.ViewHolder viewHolder, final int actionState) {
            if (viewHolder != null
                    && actionState == ItemTouchHelper.ACTION_STATE_DRAG
                    && stopsAdapter != null) {
                ++dragGeneration;
                if (!isReordering()) {
                    dragStartDeliveryStops = stopsAdapter.getDeliveryStops();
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
            final List<Stop> currentDeliveryStops = stopsAdapter.getDeliveryStops();
            final List<Stop> newOrder = !currentDeliveryStops.equals(dragStartDeliveryStops)
                    ? currentDeliveryStops
                    : null;
            final int generation = dragGeneration;
            recyclerView.post(() -> {
                if (generation != dragGeneration || !isReordering()) {
                    return;
                }
                dragStartDeliveryStops = null;
                if (!isAdded() || binding == null || !recyclerView.isAttachedToWindow()) {
                    return;
                }
                if (newOrder != null) {
                    applyRoute(route.withDeliveryStops(newOrder), false);
                } else {
                    if (stopsAdapter != null) {
                        stopsAdapter.setRoute(route);
                    }
                    updateActionButtonsState();
                }
            });
        }
    }
}
