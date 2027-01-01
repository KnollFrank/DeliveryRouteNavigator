package de.deliveryroutenavigator.organicmaps.places.detail;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.viewpager2.widget.MarginPageTransformer;
import androidx.viewpager2.widget.ViewPager2;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.routing.RoutingController;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.ui.BottomSheetHost;
import de.deliveryroutenavigator.common.ui.BottomSheetScrollable;
import de.deliveryroutenavigator.databinding.FragmentStopDetailBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.overview.StopIndexFormatter;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesResultHelper;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.MapZoomHost;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteMapDownloadHost;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.SingleStopNavigationSession;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class StopDetailFragment extends Fragment implements BottomSheetScrollable {

    private static final String ARG_STOP_INDEX = "arg_stop_index";
    private static final String REQUEST_KEY_EDIT_STOP_ADDRESS = "request_key_edit_stop_address";
    private static final String STATE_CURRENT_STOP_INDEX = "state_current_stop_index";
    private static final String STATE_PENDING_EDIT_STOP_INDEX = "state_pending_edit_stop_index";
    private static final int PAGE_MARGIN_DP = 12;

    private FragmentStopDetailBinding binding;
    private StopDetailPagerAdapter pagerAdapter;
    @Nullable
    private ViewPager2DynamicHeightController pagerHeightController;
    @Nullable
    private ViewPager2.OnPageChangeCallback pageChangeCallback;
    @Nullable
    private Route currentRoute;
    @Nullable
    private SingleStopNavigationSession singleStopNavigationSession;
    private int currentStopIndex = StopDetailNavigation.NO_STOP_INDEX;
    private int pendingEditStopIndex = StopDetailNavigation.NO_STOP_INDEX;
    private int suppressedSideEffectStopIndex = StopDetailNavigation.NO_STOP_INDEX;
    private boolean initialPageApplied;
    private boolean removingStop;
    private int baseScrollPaddingBottom;
    private int bottomSheetBottomInsetPx;

    public static StopDetailFragment newInstance(final int stopIndex) {
        final Bundle args = new Bundle();
        args.putInt(ARG_STOP_INDEX, stopIndex);

        final StopDetailFragment fragment = new StopDetailFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Override
    public void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            currentStopIndex = savedInstanceState.getInt(STATE_CURRENT_STOP_INDEX, getInitialStopIndex());
            pendingEditStopIndex =
                    savedInstanceState.getInt(
                            STATE_PENDING_EDIT_STOP_INDEX,
                            StopDetailNavigation.NO_STOP_INDEX);
        } else {
            currentStopIndex = getInitialStopIndex();
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull final LayoutInflater inflater,
                             @Nullable final ViewGroup container,
                             @Nullable final Bundle savedInstanceState) {
        binding = FragmentStopDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull final View view, @Nullable final Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        baseScrollPaddingBottom = binding.stopDetailScrollContent.getPaddingBottom();
        updateScrollBottomPadding();
        final RoutingStateViewModel routingViewModel = RoutingStateViewModel.of(requireActivity());

        binding.btnBack.setOnClickListener(_view -> {
            if (requireActivity() instanceof final NavigationHost host) {
                host.cancelPendingStopNavigation();
            }
            PlacesNavigatorProvider.getPlacesNavigator(StopDetailFragment.this).goBack();
        });

        pagerAdapter =
                new StopDetailPagerAdapter(
                        new StopDetailPagerAdapter.StopDetailListener() {

                            @Override
                            public void onChangeAddressClicked(final int stopIndex) {
                                openAddressEditor(stopIndex, routingViewModel);
                            }

                            @Override
                            public void onNavigateClicked(final int stopIndex) {
                                if (requireActivity() instanceof final NavigationHost host) {
                                    host.startNavigationToStop(stopIndex);
                                }
                            }

                            @Override
                            public void onSimulateClicked(final int stopIndex) {
                                if (requireActivity() instanceof final NavigationHost host) {
                                    host.startSimulatedNavigationToStop(stopIndex);
                                }
                            }

                            @Override
                            public void onDeliveryStatusSelected(
                                    final int stopIndex,
                                    @NonNull final DeliveryStatus status) {
                                routingViewModel.updateStopDeliveryStatus(stopIndex, status);
                            }

                            @Override
                            public void onStopOrderSelected(
                                    final int stopIndex,
                                    @NonNull final StopOrder stopOrder) {
                                routingViewModel.updateStopOrder(stopIndex, stopOrder);
                            }

                            @Override
                            public void onRemoveStopClicked(final int stopIndex) {
                                removeStop(stopIndex, routingViewModel);
                            }

                            @Override
                            public void onPageBound(final int stopIndex) {
                                if (pagerHeightController != null
                                        && (stopIndex == currentStopIndex
                                                || (binding != null
                                                        && binding.stopViewPager.getScrollState()
                                                                != ViewPager2.SCROLL_STATE_IDLE))) {
                                    pagerHeightController.scheduleUpdate();
                                }
                            }
                        });

        final int pageMarginPx =
                PixelConverter.of(getResources().getDisplayMetrics()).dpToPx(PAGE_MARGIN_DP);
        binding.stopViewPager.setAdapter(pagerAdapter);
        binding.stopViewPager.setPageTransformer(new MarginPageTransformer(pageMarginPx));
        pagerHeightController = new ViewPager2DynamicHeightController(binding.stopViewPager);
        pagerHeightController.attach();
        pageChangeCallback =
                new ViewPager2.OnPageChangeCallback() {

                    @Override
                    public void onPageSelected(final int position) {
                        handlePageSelected(position);
                    }
                };
        binding.stopViewPager.registerOnPageChangeCallback(pageChangeCallback);

        routingViewModel
                .getCurrentRouteLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        route -> {
                            if (route == null || removingStop) {
                                return;
                            }
                            final int stopCount = route.stops().size();
                            if (stopCount == 0
                                    || (!initialPageApplied
                                            && (currentStopIndex < 0 || currentStopIndex >= stopCount))) {
                                PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
                                return;
                            }
                            currentRoute = route;
                            final int targetIndex =
                                    StopDetailNavigation.clampStopIndex(currentStopIndex, stopCount);
                            final boolean needsPositionSync =
                                    !initialPageApplied
                                            || targetIndex != currentStopIndex
                                            || binding.stopViewPager.getCurrentItem() != targetIndex;
                            currentStopIndex = targetIndex;
                            syncPagerState();
                            if (needsPositionSync) {
                                initialPageApplied = true;
                                setPagerCurrentItemWithoutSideEffects(currentStopIndex, false);
                            }
                            updateHeader();
                            updateFloatingArrows();
                        });

        routingViewModel
                .getSingleStopNavigationSessionLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        session -> {
                            singleStopNavigationSession = session;
                            if (!removingStop) {
                                syncPagerState();
                            }
                        });

        getParentFragmentManager().setFragmentResultListener(
                REQUEST_KEY_EDIT_STOP_ADDRESS,
                getViewLifecycleOwner(),
                (requestKey, bundle) -> {
                    getParentFragmentManager().clearFragmentResult(requestKey);
                    final MapObject selectedPlace = SearchPlacesResultHelper.bundleToMapObject(bundle);
                    if (selectedPlace != null) {
                        applyEditedStopAddress(selectedPlace, routingViewModel);
                    }
                });
    }

    @Override
    public void onSaveInstanceState(@NonNull final Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_CURRENT_STOP_INDEX, currentStopIndex);
        outState.putInt(STATE_PENDING_EDIT_STOP_INDEX, pendingEditStopIndex);
    }

    @Override
    public void onResume() {
        super.onResume();
        syncPagerState();
    }

    @Override
    public void onDestroyView() {
        if (getActivity() instanceof final BottomSheetHost host) {
            host.clearStopNavigationArrows();
        }
        if (pagerHeightController != null) {
            pagerHeightController.detach();
            pagerHeightController = null;
        }
        if (pageChangeCallback != null) {
            binding.stopViewPager.unregisterOnPageChangeCallback(pageChangeCallback);
            pageChangeCallback = null;
        }
        binding.stopViewPager.setAdapter(null);
        pagerAdapter = null;
        binding = null;
        currentRoute = null;
        singleStopNavigationSession = null;
        suppressedSideEffectStopIndex = StopDetailNavigation.NO_STOP_INDEX;
        initialPageApplied = false;
        removingStop = false;
        baseScrollPaddingBottom = 0;
        super.onDestroyView();
    }

    @Override
    public void applyBottomSheetBottomInset(final int bottomInsetPx) {
        bottomSheetBottomInsetPx = Math.max(0, bottomInsetPx);
        updateScrollBottomPadding();
    }

    @Override
    public void scrollToTop() {
        if (binding != null) {
            binding.stopDetailScroll.scrollTo(0, 0);
        }
    }

    private void updateScrollBottomPadding() {
        if (binding == null) {
            return;
        }
        final int desiredPaddingBottom = baseScrollPaddingBottom + bottomSheetBottomInsetPx;
        if (binding.stopDetailScrollContent.getPaddingBottom() == desiredPaddingBottom) {
            return;
        }
        if (binding.stopDetailScrollContent.isInLayout()) {
            binding.stopDetailScrollContent.post(this::updateScrollBottomPadding);
            return;
        }
        binding.stopDetailScrollContent.setPadding(
                binding.stopDetailScrollContent.getPaddingLeft(),
                binding.stopDetailScrollContent.getPaddingTop(),
                binding.stopDetailScrollContent.getPaddingRight(),
                desiredPaddingBottom);
    }

    @Override
    public void onDestroy() {
        if (getActivity() instanceof final NavigationHost host
                && !getActivity().isChangingConfigurations()) {
            host.cancelPendingStopNavigation();
        }
        super.onDestroy();
    }

    public boolean isShowingStop(final int stopIndex) {
        final int activeStopIndex =
                currentStopIndex != StopDetailNavigation.NO_STOP_INDEX
                        ? currentStopIndex
                        : getInitialStopIndex();
        return activeStopIndex == stopIndex;
    }

    public void selectStop(final int stopIndex) {
        if (removingStop) {
            return;
        }
        if (binding == null || currentRoute == null) {
            currentStopIndex = stopIndex;
            final Bundle args = getArguments();
            if (args != null) {
                args.putInt(ARG_STOP_INDEX, stopIndex);
            }
            return;
        }
        final int stopCount = currentRoute.stops().size();
        if (stopIndex < 0 || stopIndex >= stopCount) {
            return;
        }
        if (stopIndex != currentStopIndex && getActivity() instanceof final NavigationHost host) {
            host.cancelPendingStopNavigation();
        }
        setPagerCurrentItemWithoutSideEffects(stopIndex, true);
        updateHeader();
        updateFloatingArrows();
    }

    private int getInitialStopIndex() {
        final Bundle args = getArguments();
        return args != null ? args.getInt(ARG_STOP_INDEX, StopDetailNavigation.NO_STOP_INDEX) : StopDetailNavigation.NO_STOP_INDEX;
    }

    private int currentRouteStopCount() {
        return currentRoute != null ? currentRoute.stops().size() : 0;
    }

    private void syncPagerState() {
        if (binding == null || pagerAdapter == null || currentRoute == null) {
            return;
        }
        final boolean externalNavigationSelected =
                SettingsPreferences.of(requireContext()).getSingleStopNavigationApp().isExternal();
        pagerAdapter.updateState(currentRoute, singleStopNavigationSession, externalNavigationSelected);
    }

    private void navigateToAdjacentStop(final int targetStopIndex) {
        if (binding == null
                || removingStop
                || targetStopIndex == StopDetailNavigation.NO_STOP_INDEX
                || targetStopIndex >= currentRouteStopCount()) {
            return;
        }
        binding.stopViewPager.setCurrentItem(targetStopIndex, true);
    }

    private void setPagerCurrentItemWithoutSideEffects(
            final int targetStopIndex,
            final boolean smoothScroll) {
        currentStopIndex = targetStopIndex;
        if (binding.stopViewPager.getCurrentItem() == targetStopIndex) {
            suppressedSideEffectStopIndex = StopDetailNavigation.NO_STOP_INDEX;
            return;
        }
        suppressedSideEffectStopIndex = targetStopIndex;
        binding.stopViewPager.setCurrentItem(targetStopIndex, smoothScroll);
    }

    private void handlePageSelected(final int position) {
        final boolean suppressSideEffects = position == suppressedSideEffectStopIndex;
        suppressedSideEffectStopIndex = StopDetailNavigation.NO_STOP_INDEX;
        final boolean stopChanged = position != currentStopIndex;
        currentStopIndex = position;
        updateHeader();
        updateFloatingArrows();
        if (suppressSideEffects || !stopChanged || removingStop || !isAdded()) {
            return;
        }
        if (getActivity() instanceof final NavigationHost host) {
            host.cancelPendingStopNavigation();
        }
        if (currentRoute != null && position >= 0 && position < currentRoute.stops().size()) {
            final Stop selectedStop = currentRoute.stops().get(position);
            if (Map.isEngineCreated() && !RoutingController.get().isNavigating()) {
                if (requireActivity() instanceof final MapZoomHost host) {
                    host.zoomToStop(selectedStop);
                } else {
                    ZoomHelper.zoomToFitStop(selectedStop);
                }
            }
        }
    }

    private void updateHeader() {
        if (binding == null || currentRoute == null) {
            return;
        }
        final int stopCount = currentRoute.stops().size();
        if (currentStopIndex < 0 || currentStopIndex >= stopCount) {
            return;
        }
        binding.ivOriginMarker.setVisibility(View.GONE);
        binding.ivDestinationMarker.setVisibility(View.GONE);
        binding.tvIndexLetter.setVisibility(View.GONE);
        if (currentRoute.isStartIndex(currentStopIndex)) {
            binding.ivOriginMarker.setVisibility(View.VISIBLE);
            binding.tvHeaderTitle.setText(R.string.stop_detail_title_start);
            return;
        }
        if (currentRoute.isEndIndex(currentStopIndex)) {
            binding.ivDestinationMarker.setVisibility(View.VISIBLE);
            binding.tvHeaderTitle.setText(R.string.stop_detail_title_end);
            return;
        }
        final int deliveryIndex = currentRoute.deliveryStopIndexForRouteStopIndex(currentStopIndex);
        final String letter = StopIndexFormatter.getIndexLetter(Math.max(0, deliveryIndex));
        binding.tvIndexLetter.setVisibility(View.VISIBLE);
        binding.tvIndexLetter.setText(letter);
        binding.tvHeaderTitle.setText(getString(R.string.stop_detail_title_stop, letter));
    }

    private void updateFloatingArrows() {
        if (binding == null || !(getActivity() instanceof final BottomSheetHost host)) {
            return;
        }
        final int stopCount = currentRouteStopCount();
        final boolean hasPrevious = StopDetailNavigation.hasPreviousStop(currentStopIndex, stopCount);
        final boolean hasNext = StopDetailNavigation.hasNextStop(currentStopIndex, stopCount);

        host.setStopNavigationArrows(
                hasPrevious,
                hasNext,
                () -> navigateToAdjacentStop(
                        StopDetailNavigation.previousStopIndex(currentStopIndex, currentRouteStopCount())),
                () -> navigateToAdjacentStop(
                        StopDetailNavigation.nextStopIndex(currentStopIndex, currentRouteStopCount())));
    }

    private void openAddressEditor(
            final int stopIndex,
            @NonNull final RoutingStateViewModel routingViewModel) {
        if (removingStop) {
            return;
        }
        final Route route = currentRoute != null ? currentRoute : routingViewModel.getCurrentRoute();
        if (route == null || stopIndex < 0 || stopIndex >= route.stops().size()) {
            return;
        }
        if (requireActivity() instanceof final NavigationHost host) {
            host.cancelPendingStopNavigation();
        }
        pendingEditStopIndex = stopIndex;
        currentStopIndex = stopIndex;
        final boolean allowCurrentLocation =
                route.isStartIndex(stopIndex) || route.isEndIndex(stopIndex);
        final MapObject mapObject = route.stops().get(stopIndex).mapObject();
        final String initialQuery =
                StopAddressFormatter.initialEditQuery(
                        mapObject.isMyPosition(),
                        mapObject.getTitle(),
                        mapObject.getAddress());
        if (requireActivity() instanceof final BottomSheetHost host) {
            host.expandBottomSheet();
        }
        PlacesNavigatorProvider
                .getPlacesNavigator(this)
                .openSearchPlaces(REQUEST_KEY_EDIT_STOP_ADDRESS, allowCurrentLocation, initialQuery);
    }

    private void applyEditedStopAddress(
            @NonNull final MapObject selectedPlace,
            @NonNull final RoutingStateViewModel routingViewModel) {
        final int targetStopIndex =
                pendingEditStopIndex != StopDetailNavigation.NO_STOP_INDEX
                        ? pendingEditStopIndex
                        : currentStopIndex;
        pendingEditStopIndex = StopDetailNavigation.NO_STOP_INDEX;
        final Route route = currentRoute != null ? currentRoute : routingViewModel.getCurrentRoute();
        if (route == null || targetStopIndex < 0 || targetStopIndex >= route.stops().size()) {
            return;
        }
        if (requireActivity() instanceof final NavigationHost host) {
            host.cancelPendingStopNavigation();
        }
        final Stop updatedStop = route.stops().get(targetStopIndex).withMapObject(selectedPlace);
        final Route updatedRoute = route.withStop(targetStopIndex, updatedStop);
        currentStopIndex = targetStopIndex;
        routingViewModel.clearNotifiedStops();
        routingViewModel.setCurrentRoute(updatedRoute);
        if (Map.isEngineCreated() && !RoutingController.get().isNavigating()) {
            if (requireActivity() instanceof final MapZoomHost host) {
                host.zoomToStop(updatedStop);
            } else {
                ZoomHelper.zoomToFitStop(updatedStop);
            }
        }
        if (requireActivity() instanceof final RouteMapDownloadHost host) {
            host.onStopAddedToRoute(updatedRoute, selectedPlace);
        }
    }

    private void removeStop(final int stopIndex, @NonNull final RoutingStateViewModel routingViewModel) {
        if (removingStop) {
            return;
        }
        final Route route = currentRoute != null ? currentRoute : routingViewModel.getCurrentRoute();
        if (route == null || stopIndex < 0 || stopIndex >= route.stops().size()) {
            return;
        }
        removingStop = true;
        if (requireActivity() instanceof final NavigationHost host) {
            host.cancelPendingStopNavigation();
        }
        final Route updatedRoute = route.withoutStop(stopIndex);
        routingViewModel.clearNotifiedStops();
        routingViewModel.setCurrentRoute(updatedRoute);
        if (!updatedRoute.stops().isEmpty()) {
            if (requireActivity() instanceof final MapZoomHost host) {
                host.zoomToRoute(updatedRoute);
            } else {
                ZoomHelper.zoomToFitRoute(updatedRoute);
            }
        }
        PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
    }
}
