package de.deliveryroutenavigator.organicmaps.places.detail;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.Locale;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.FragmentStopDetailBinding;
import de.deliveryroutenavigator.organicmaps.places.navigation.PlacesNavigatorProvider;
import de.deliveryroutenavigator.organicmaps.places.overview.StopIndexFormatter;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.NavigationHost;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RoutingStateViewModel;
import de.deliveryroutenavigator.organicmaps.routing.SingleStopNavigationSession;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;
import de.deliveryroutenavigator.settings.SettingsPreferences;

public class StopDetailFragment extends Fragment {

    private static final String ARG_STOP_INDEX = "arg_stop_index";

    private FragmentStopDetailBinding binding;
    @Nullable
    private Route currentRoute;
    @Nullable
    private SingleStopNavigationSession singleStopNavigationSession;
    @Nullable
    private MapObject lastResolvedMapObject;
    @NonNull
    private String cachedResolvedAddress = "";
    private boolean removingStop;

    public static StopDetailFragment newInstance(final int stopIndex) {
        final Bundle args = new Bundle();
        args.putInt(ARG_STOP_INDEX, stopIndex);

        final StopDetailFragment fragment = new StopDetailFragment();
        fragment.setArguments(args);
        return fragment;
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
        final int stopIndex = getStopIndex();
        final RoutingStateViewModel routingViewModel = RoutingStateViewModel.of(requireActivity());

        binding.btnBack.setOnClickListener(_view -> {
            if (requireActivity() instanceof final NavigationHost host) {
                host.cancelPendingStopNavigation();
            }
            PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
        });
        binding.btnNavigateToStop.setOnClickListener(_view -> {
            if (requireActivity() instanceof final NavigationHost host) {
                host.startNavigationToStop(stopIndex);
            }
        });
        binding.btnSimulateToStop.setOnClickListener(_view -> {
            if (requireActivity() instanceof final NavigationHost host) {
                host.startSimulatedNavigationToStop(stopIndex);
            }
        });
        binding.btnDelivered.setOnClickListener(
                _view -> routingViewModel.updateStopDeliveryStatus(stopIndex, DeliveryStatus.DELIVERED));
        binding.btnNotDelivered.setOnClickListener(
                _view -> routingViewModel.updateStopDeliveryStatus(stopIndex, DeliveryStatus.NOT_DELIVERED));
        binding.btnPending.setOnClickListener(
                _view -> routingViewModel.updateStopDeliveryStatus(stopIndex, DeliveryStatus.PENDING));
        binding.btnRemoveStop.setOnClickListener(_view -> removeStop(stopIndex, routingViewModel));

        routingViewModel
                .getCurrentRouteLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        route -> {
                            if (route == null || removingStop) {
                                return;
                            }
                            if (stopIndex < 0 || stopIndex >= route.stops().size()) {
                                PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
                                return;
                            }
                            currentRoute = route;
                            bindStop(route, stopIndex);
                        });

        routingViewModel
                .getSingleStopNavigationSessionLiveData()
                .observe(
                        getViewLifecycleOwner(),
                        session -> {
                            singleStopNavigationSession = session;
                            if (!removingStop) {
                                updateNavigationActions(stopIndex);
                            }
                        });
    }

    @Override
    public void onResume() {
        super.onResume();
        updateNavigationActions(getStopIndex());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
        currentRoute = null;
        singleStopNavigationSession = null;
        lastResolvedMapObject = null;
        cachedResolvedAddress = "";
        removingStop = false;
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
        final Bundle args = getArguments();
        return args != null && args.getInt(ARG_STOP_INDEX, -1) == stopIndex;
    }

    private int getStopIndex() {
        return requireArguments().getInt(ARG_STOP_INDEX, -1);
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
            ZoomHelper.zoomToFitRoute(updatedRoute);
        }
        PlacesNavigatorProvider.getPlacesNavigator(this).goBack();
    }

    private void bindStop(@NonNull final Route route, final int stopIndex) {
        final Stop stop = route.stops().get(stopIndex);
        bindHeader(route, stopIndex);
        bindAddress(stop.mapObject());
        bindDeliveryStatus(stop.deliveryStatus());
        updateNavigationActions(stopIndex);
    }

    private void updateNavigationActions(final int stopIndex) {
        if (binding == null
                || currentRoute == null
                || stopIndex < 0
                || stopIndex >= currentRoute.stops().size()) {
            return;
        }
        final Stop stop = currentRoute.stops().get(stopIndex);
        if (currentRoute.isStartIndex(stopIndex) && stop.mapObject().isMyPosition()) {
            binding.layoutNavigationActions.setVisibility(View.GONE);
            return;
        }
        binding.layoutNavigationActions.setVisibility(View.VISIBLE);

        final boolean externalNavigationSelected =
                SettingsPreferences.of(requireContext()).getSingleStopNavigationApp().isExternal();
        binding.btnSimulateToStop.setVisibility(externalNavigationSelected ? View.GONE : View.VISIBLE);
        if (externalNavigationSelected) {
            binding.btnNavigateToStop.setEnabled(true);
            binding.btnNavigateToStop.setText(R.string.stop_detail_navigate);
            return;
        }

        final SingleStopNavigationSession session = singleStopNavigationSession;
        final boolean preparing = session != null && session.isPreparing();
        final boolean navigatingThisStop =
                session != null
                        && session.isNavigating()
                        && session.resolveStopIndex(currentRoute) == stopIndex;

        binding.btnNavigateToStop.setEnabled(!preparing && !(navigatingThisStop && !session.simulated()));
        binding.btnSimulateToStop.setEnabled(!preparing && !(navigatingThisStop && session.simulated()));
        binding.btnNavigateToStop.setText(
                preparing && !session.simulated()
                        ? R.string.stop_detail_navigation_starting
                        : R.string.stop_detail_navigate);
        binding.btnSimulateToStop.setText(
                preparing && session.simulated()
                        ? R.string.stop_detail_navigation_starting
                        : R.string.start_simulation);
    }

    private void bindHeader(@NonNull final Route route, final int stopIndex) {
        binding.ivOriginMarker.setVisibility(View.GONE);
        binding.ivDestinationMarker.setVisibility(View.GONE);
        binding.tvIndexLetter.setVisibility(View.GONE);
        if (route.isStartIndex(stopIndex)) {
            binding.ivOriginMarker.setVisibility(View.VISIBLE);
            binding.tvHeaderTitle.setText(R.string.stop_detail_title_start);
            binding.btnRemoveStop.setText(R.string.stop_detail_remove_start);
            return;
        }
        if (route.isEndIndex(stopIndex)) {
            binding.ivDestinationMarker.setVisibility(View.VISIBLE);
            binding.tvHeaderTitle.setText(R.string.stop_detail_title_end);
            binding.btnRemoveStop.setText(R.string.stop_detail_remove_end);
            return;
        }
        final int deliveryIndex = route.deliveryStopIndexForRouteStopIndex(stopIndex);
        final String letter = StopIndexFormatter.getIndexLetter(Math.max(0, deliveryIndex));
        binding.tvIndexLetter.setVisibility(View.VISIBLE);
        binding.tvIndexLetter.setText(letter);
        binding.tvHeaderTitle.setText(getString(R.string.stop_detail_title_stop, letter));
        binding.btnRemoveStop.setText(R.string.stop_detail_remove_stop);
    }

    private void bindAddress(@NonNull final MapObject mapObject) {
        final String resolvedAddress = resolveOfflineAddress(mapObject);
        final StopAddressFormatter.FormattedStopAddress formatted =
                StopAddressFormatter.format(
                        mapObject.getTitle(),
                        mapObject.getSubtitle(),
                        mapObject.getAddress(),
                        resolvedAddress);

        final String primaryTitle = formatted.primaryTitle().isEmpty()
                ? String.format(Locale.US, "%.5f, %.5f", mapObject.getLat(), mapObject.getLon())
                : formatted.primaryTitle();
        binding.tvStopTitle.setText(primaryTitle);

        if (formatted.subtitle().isEmpty()) {
            binding.tvStopSubtitle.setVisibility(View.GONE);
        } else {
            binding.tvStopSubtitle.setText(formatted.subtitle());
            binding.tvStopSubtitle.setVisibility(View.VISIBLE);
        }

        if (formatted.detailedAddress().isEmpty()) {
            binding.tvStopAddress.setVisibility(View.GONE);
        } else {
            binding.tvStopAddress.setText(formatted.detailedAddress());
            binding.tvStopAddress.setVisibility(View.VISIBLE);
        }
    }

    @NonNull
    private String resolveOfflineAddress(@NonNull final MapObject mapObject) {
        if (MapObject.same(lastResolvedMapObject, mapObject)) {
            return cachedResolvedAddress;
        }
        lastResolvedMapObject = mapObject;
        if (!Map.isEngineCreated()) {
            cachedResolvedAddress = "";
            return cachedResolvedAddress;
        }
        final String address = Framework.nativeGetAddress(mapObject.getLat(), mapObject.getLon());
        cachedResolvedAddress = address != null ? address : "";
        return cachedResolvedAddress;
    }

    private void bindDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        final Context context = requireContext();
        switch (deliveryStatus) {
            case PENDING -> {
                binding.ivDeliveryStatus.setVisibility(View.GONE);
                binding.tvDeliveryStatus.setText(R.string.delivery_status_pending);
                binding.tvDeliveryStatus.setTextColor(
                        MaterialColors.getColor(
                                binding.tvDeliveryStatus,
                                android.R.attr.textColorSecondary,
                                ContextCompat.getColor(context, R.color.black)));
            }
            case DELIVERED -> {
                final ColorStateList color =
                        ContextCompat.getColorStateList(context, R.color.delivery_status_delivered);
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_check_circle);
                ImageViewCompat.setImageTintList(binding.ivDeliveryStatus, color);
                binding.ivDeliveryStatus.setContentDescription(
                        getString(R.string.delivery_status_delivered));
                binding.tvDeliveryStatus.setText(R.string.delivery_status_delivered);
                binding.tvDeliveryStatus.setTextColor(
                        ContextCompat.getColor(context, R.color.delivery_status_delivered));
            }
            case NOT_DELIVERED -> {
                final ColorStateList color =
                        ContextCompat.getColorStateList(context, R.color.delivery_status_not_delivered);
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_close_rounded);
                ImageViewCompat.setImageTintList(binding.ivDeliveryStatus, color);
                binding.ivDeliveryStatus.setContentDescription(
                        getString(R.string.delivery_status_not_delivered));
                binding.tvDeliveryStatus.setText(R.string.delivery_status_not_delivered);
                binding.tvDeliveryStatus.setTextColor(
                        ContextCompat.getColor(context, R.color.delivery_status_not_delivered));
            }
        }

        styleStatusButton(
                binding.btnDelivered,
                deliveryStatus == DeliveryStatus.DELIVERED,
                R.color.delivery_button_delivered,
                R.color.delivery_status_delivered);
        styleStatusButton(
                binding.btnNotDelivered,
                deliveryStatus == DeliveryStatus.NOT_DELIVERED,
                R.color.delivery_button_not_delivered,
                R.color.delivery_status_not_delivered);
        binding.btnPending.setEnabled(deliveryStatus != DeliveryStatus.PENDING);
    }

    private void styleStatusButton(@NonNull final MaterialButton button,
                                   final boolean selected,
                                   @ColorRes final int filledBackgroundColorRes,
                                   @ColorRes final int accentColorRes) {
        final Context context = requireContext();
        final int strokeWidthPx = PixelConverter.of(getResources().getDisplayMetrics()).dpToPx(1);
        button.setSelected(selected);
        if (selected) {
            final ColorStateList white = ContextCompat.getColorStateList(context, R.color.white);
            button.setBackgroundTintList(
                    ContextCompat.getColorStateList(context, filledBackgroundColorRes));
            button.setTextColor(white);
            button.setIconTint(white);
            button.setStrokeWidth(0);
        } else {
            final ColorStateList accent = ContextCompat.getColorStateList(context, accentColorRes);
            button.setBackgroundTintList(ColorStateList.valueOf(Color.TRANSPARENT));
            button.setTextColor(accent);
            button.setIconTint(accent);
            button.setStrokeColor(accent);
            button.setStrokeWidth(strokeWidthPx);
        }
    }
}
