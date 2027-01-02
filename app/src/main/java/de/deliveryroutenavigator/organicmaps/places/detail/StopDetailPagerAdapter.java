package de.deliveryroutenavigator.organicmaps.places.detail;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.ItemStopDetailPageBinding;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteSchedule;
import de.deliveryroutenavigator.organicmaps.routing.SingleStopNavigationSession;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopDurationDialogHelper;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.TimeWindowFormatter;
import de.deliveryroutenavigator.settings.SettingsPreferences;

class StopDetailPagerAdapter extends RecyclerView.Adapter<StopDetailPagerAdapter.StopDetailViewHolder> {

    interface StopDetailListener {

        void onChangeAddressClicked(int stopIndex);

        void onNavigateClicked(int stopIndex);

        void onSimulateClicked(int stopIndex);

        void onDeliveryStatusSelected(int stopIndex, @NonNull DeliveryStatus status);

        void onStopOrderSelected(int stopIndex, @NonNull StopOrder stopOrder);

        void onEditEarliestTimeClicked(int stopIndex);

        void onEditLatestTimeClicked(int stopIndex);

        void onClearEarliestTimeClicked(int stopIndex);

        void onClearLatestTimeClicked(int stopIndex);

        void onClearTimeWindowClicked(int stopIndex);

        void onEditServiceDurationClicked(int stopIndex);

        void onRemoveStopClicked(int stopIndex);

        void onPageBound(int stopIndex);
    }

    private static final Object PAYLOAD_STATE_UPDATE = new Object();

    @NonNull
    private final StopDetailListener listener;
    private final java.util.Map<String, String> resolvedAddressCache = new HashMap<>();
    @Nullable
    private Route route;
    @Nullable
    private RouteSchedule routeSchedule;
    @Nullable
    private SingleStopNavigationSession singleStopNavigationSession;
    private boolean externalNavigationSelected;
    private int defaultStopServiceDurationSeconds =
            SettingsPreferences.DEFAULT_STOP_SERVICE_DURATION_SECONDS;

    StopDetailPagerAdapter(@NonNull final StopDetailListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    void updateState(
            @Nullable final Route updatedRoute,
            @Nullable final RouteSchedule updatedSchedule,
            @Nullable final SingleStopNavigationSession updatedSession,
            final boolean updatedExternalNavigationSelected,
            final int updatedDefaultStopServiceDurationSeconds) {
        final int previousCount = getItemCount();
        this.route = updatedRoute;
        this.routeSchedule = updatedSchedule;
        this.singleStopNavigationSession = updatedSession;
        this.externalNavigationSelected = updatedExternalNavigationSelected;
        this.defaultStopServiceDurationSeconds = Math.max(0, updatedDefaultStopServiceDurationSeconds);
        final int newCount = getItemCount();
        if (previousCount == newCount && newCount > 0) {
            notifyItemRangeChanged(0, newCount, PAYLOAD_STATE_UPDATE);
        } else {
            notifyDataSetChanged();
        }
    }

    @NonNull
    @Override
    public StopDetailViewHolder onCreateViewHolder(
            @NonNull final ViewGroup parent,
            final int viewType) {
        final ItemStopDetailPageBinding binding =
                ItemStopDetailPageBinding.inflate(
                        LayoutInflater.from(parent.getContext()),
                        parent,
                        false);
        return new StopDetailViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull final StopDetailViewHolder holder, final int position) {
        if (route == null || position < 0 || position >= route.stops().size()) {
            return;
        }
        holder.bind(route, position);
        listener.onPageBound(position);
    }

    @Override
    public void onBindViewHolder(
            @NonNull final StopDetailViewHolder holder,
            final int position,
            @NonNull final List<Object> payloads) {
        onBindViewHolder(holder, position);
    }

    @Override
    public int getItemCount() {
        return route != null ? route.stops().size() : 0;
    }

    @NonNull
    private String resolveOfflineAddress(@NonNull final MapObject mapObject) {
        final String key = String.format(Locale.US, "%.6f,%.6f", mapObject.getLat(), mapObject.getLon());
        final String cached = resolvedAddressCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (!Map.isEngineCreated()) {
            return "";
        }
        final String address = Framework.nativeGetAddress(mapObject.getLat(), mapObject.getLon());
        final String resolved = Objects.requireNonNullElse(address, "");
        resolvedAddressCache.put(key, resolved);
        return resolved;
    }

    final class StopDetailViewHolder extends RecyclerView.ViewHolder {

        private final ItemStopDetailPageBinding binding;

        StopDetailViewHolder(@NonNull final ItemStopDetailPageBinding binding) {
            super(binding.getRoot());
            this.binding = binding;

            binding.btnChangeAddress.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onChangeAddressClicked(stopIndex);
                }
            });
            binding.btnNavigateToStop.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onNavigateClicked(stopIndex);
                }
            });
            binding.btnSimulateToStop.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onSimulateClicked(stopIndex);
                }
            });
            binding.btnOrderFirst.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onStopOrderSelected(stopIndex, StopOrder.FIRST);
                }
            });
            binding.btnOrderAuto.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onStopOrderSelected(stopIndex, StopOrder.AUTO);
                }
            });
            binding.btnOrderLast.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onStopOrderSelected(stopIndex, StopOrder.LAST);
                }
            });
            binding.btnTimeWindowEarliest.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onEditEarliestTimeClicked(stopIndex);
                }
            });
            binding.btnTimeWindowEarliest.setOnLongClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onClearEarliestTimeClicked(stopIndex);
                    return true;
                }
                return false;
            });
            binding.btnTimeWindowLatest.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onEditLatestTimeClicked(stopIndex);
                }
            });
            binding.btnTimeWindowLatest.setOnLongClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onClearLatestTimeClicked(stopIndex);
                    return true;
                }
                return false;
            });
            binding.btnClearTimeWindow.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onClearTimeWindowClicked(stopIndex);
                }
            });
            binding.layoutServiceDuration.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onEditServiceDurationClicked(stopIndex);
                }
            });
            binding.btnDelivered.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onDeliveryStatusSelected(stopIndex, DeliveryStatus.DELIVERED);
                }
            });
            binding.btnNotDelivered.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onDeliveryStatusSelected(stopIndex, DeliveryStatus.NOT_DELIVERED);
                }
            });
            binding.btnPending.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onDeliveryStatusSelected(stopIndex, DeliveryStatus.PENDING);
                }
            });
            binding.btnRemoveStop.setOnClickListener(_view -> {
                final int stopIndex = getBindingAdapterPosition();
                if (stopIndex != RecyclerView.NO_POSITION) {
                    listener.onRemoveStopClicked(stopIndex);
                }
            });
        }

        void bind(@NonNull final Route currentRoute, final int stopIndex) {
            final Stop stop = currentRoute.stops().get(stopIndex);
            bindAddress(stop.mapObject());
            bindNavigationActions(currentRoute, stop, stopIndex);
            bindStopOrder(currentRoute, stop, stopIndex);
            bindSchedule(currentRoute, stop, stopIndex);
            bindDeliveryStatus(stop.deliveryStatus());
            bindRemoveButton(currentRoute, stopIndex);
        }

        private void bindRemoveButton(@NonNull final Route currentRoute, final int stopIndex) {
            if (currentRoute.isStartIndex(stopIndex)) {
                binding.btnRemoveStop.setText(R.string.stop_detail_remove_start);
                return;
            }
            if (currentRoute.isEndIndex(stopIndex)) {
                binding.btnRemoveStop.setText(R.string.stop_detail_remove_end);
                return;
            }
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

        private void bindNavigationActions(
                @NonNull final Route currentRoute,
                @NonNull final Stop stop,
                final int stopIndex) {
            if (currentRoute.isStartIndex(stopIndex) && stop.mapObject().isMyPosition()) {
                binding.layoutNavigationActions.setVisibility(View.GONE);
                return;
            }
            binding.layoutNavigationActions.setVisibility(View.VISIBLE);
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

        private void bindStopOrder(
                @NonNull final Route currentRoute,
                @NonNull final Stop stop,
                final int stopIndex) {
            if (currentRoute.isStartIndex(stopIndex) || currentRoute.isEndIndex(stopIndex)) {
                binding.cardStopOrder.setVisibility(View.GONE);
                return;
            }
            binding.cardStopOrder.setVisibility(View.VISIBLE);
            final StopOrder stopOrder = stop.stopOrder();
            final int iconRes = switch (stopOrder) {
                case FIRST -> R.drawable.ic_stop_order_first;
                case AUTO -> R.drawable.ic_stop_order_auto;
                case LAST -> R.drawable.ic_stop_order_last;
            };
            binding.ivStopOrderIcon.setImageResource(iconRes);
            styleOrderSegment(binding.btnOrderFirst, stopOrder == StopOrder.FIRST);
            styleOrderSegment(binding.btnOrderAuto, stopOrder == StopOrder.AUTO);
            styleOrderSegment(binding.btnOrderLast, stopOrder == StopOrder.LAST);
        }

        private void bindSchedule(
                @NonNull final Route currentRoute,
                @NonNull final Stop stop,
                final int stopIndex) {
            if (currentRoute.isStartIndex(stopIndex) || currentRoute.isEndIndex(stopIndex)) {
                binding.cardSchedule.setVisibility(View.GONE);
                return;
            }
            binding.cardSchedule.setVisibility(View.VISIBLE);

            final Context context = binding.getRoot().getContext();
            final boolean is24Hour = DateFormat.is24HourFormat(context);

            final String earliestValue =
                    stop.earliestArrivalMinuteOfDay() != null
                            ? TimeWindowFormatter.formatMinuteOfDay(
                                    stop.earliestArrivalMinuteOfDay(), is24Hour)
                            : context.getString(R.string.stop_detail_time_window_not_set);
            final String latestValue =
                    stop.latestArrivalMinuteOfDay() != null
                            ? TimeWindowFormatter.formatMinuteOfDay(
                                    stop.latestArrivalMinuteOfDay(), is24Hour)
                            : context.getString(R.string.stop_detail_time_window_not_set);

            binding.btnTimeWindowEarliest.setText(
                    context.getString(R.string.stop_detail_time_window_earliest) + ": " + earliestValue);
            binding.btnTimeWindowLatest.setText(
                    context.getString(R.string.stop_detail_time_window_latest) + ": " + latestValue);
            binding.btnClearTimeWindow.setVisibility(stop.hasTimeWindow() ? View.VISIBLE : View.GONE);

            final Integer customDuration = stop.serviceDurationSeconds();
            if (customDuration != null) {
                binding.tvServiceDurationValue.setText(
                        StopDurationDialogHelper.formatDuration(context, customDuration));
            } else {
                binding.tvServiceDurationValue.setText(
                        context.getString(
                                R.string.stop_detail_service_duration_default,
                                StopDurationDialogHelper.formatDuration(
                                        context, defaultStopServiceDurationSeconds)));
            }

            final RouteSchedule.StopSchedule stopSchedule =
                    routeSchedule != null ? routeSchedule.stopSchedule(stopIndex) : null;
            if (stopSchedule == null) {
                binding.layoutStopEta.setVisibility(View.GONE);
                return;
            }
            binding.layoutStopEta.setVisibility(View.VISIBLE);
            final String formattedArrival =
                    TimeWindowFormatter.formatArrivalSeconds(
                            stopSchedule.arrivalSeconds(),
                            stop.latestArrivalMinuteOfDay(),
                            is24Hour);
            if (stopSchedule.hasActiveTimeWindowWarning()) {
                final int errorColor =
                        ContextCompat.getColor(context, R.color.time_window_missed_text);
                binding.ivStopEtaIcon.setImageResource(R.drawable.ic_warning);
                ImageViewCompat.setImageTintList(
                        binding.ivStopEtaIcon, ColorStateList.valueOf(errorColor));
                binding.tvStopEta.setText(
                        context.getString(R.string.stop_detail_eta_missed, formattedArrival));
                binding.tvStopEta.setTextColor(errorColor);
                binding.tvStopEta.setTypeface(Typeface.DEFAULT_BOLD);
            } else if (stopSchedule.hasWaitingTime()) {
                final int waitColor =
                        ContextCompat.getColor(context, R.color.time_window_waiting_text);
                final String waitFormatted =
                        TimeWindowFormatter.formatCompactDuration(
                                stopSchedule.waitingSeconds(),
                                context.getString(R.string.time_unit_hour),
                                context.getString(R.string.time_unit_minute));
                binding.ivStopEtaIcon.setImageResource(R.drawable.ic_schedule);
                ImageViewCompat.setImageTintList(
                        binding.ivStopEtaIcon, ColorStateList.valueOf(waitColor));
                binding.tvStopEta.setText(
                        context.getString(
                                R.string.stop_detail_eta_waiting, formattedArrival, waitFormatted));
                binding.tvStopEta.setTextColor(waitColor);
                binding.tvStopEta.setTypeface(Typeface.DEFAULT);
            } else {
                final int normalColor =
                        MaterialColors.getColor(
                                binding.tvStopEta,
                                android.R.attr.textColorPrimary,
                                ContextCompat.getColor(context, R.color.black));
                final int iconColor =
                        stopSchedule.timeWindowStatus() == RouteSchedule.TimeWindowStatus.ON_TIME
                                ? ContextCompat.getColor(context, R.color.time_window_on_time_text)
                                : MaterialColors.getColor(
                                        binding.tvStopEta,
                                        android.R.attr.textColorSecondary,
                                        ContextCompat.getColor(context, R.color.black));
                binding.ivStopEtaIcon.setImageResource(R.drawable.ic_schedule);
                ImageViewCompat.setImageTintList(
                        binding.ivStopEtaIcon, ColorStateList.valueOf(iconColor));
                binding.tvStopEta.setText(
                        context.getString(R.string.stop_detail_eta_arrival, formattedArrival));
                binding.tvStopEta.setTextColor(normalColor);
                binding.tvStopEta.setTypeface(Typeface.DEFAULT);
            }
        }

        private void styleOrderSegment(
                @NonNull final TextView segment,
                final boolean selected) {
            final Context context = binding.getRoot().getContext();
            segment.setSelected(selected);
            if (selected) {
                segment.setBackgroundResource(R.drawable.bg_stop_order_segment_selected);
                segment.setTextColor(
                        ContextCompat.getColor(context, R.color.stop_order_segment_selected_text));
                segment.setTypeface(Typeface.DEFAULT_BOLD);
            } else {
                segment.setBackgroundResource(R.drawable.bg_stop_order_segment_unselected);
                segment.setTextColor(
                        MaterialColors.getColor(
                                segment,
                                android.R.attr.textColorSecondary,
                                ContextCompat.getColor(context, R.color.black)));
                segment.setTypeface(Typeface.DEFAULT);
            }
        }

        private void bindDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
            final Context context = binding.getRoot().getContext();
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
                    binding.ivDeliveryStatus.setImageResource(R.drawable.ic_overlay_package_delivered);
                    ImageViewCompat.setImageTintList(binding.ivDeliveryStatus, color);
                    binding.ivDeliveryStatus.setContentDescription(
                            context.getString(R.string.delivery_status_delivered));
                    binding.tvDeliveryStatus.setText(R.string.delivery_status_delivered);
                    binding.tvDeliveryStatus.setTextColor(
                            ContextCompat.getColor(context, R.color.delivery_status_delivered));
                }
                case NOT_DELIVERED -> {
                    final ColorStateList color =
                            ContextCompat.getColorStateList(context, R.color.delivery_status_not_delivered);
                    binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                    binding.ivDeliveryStatus.setImageResource(R.drawable.ic_overlay_package_failed);
                    ImageViewCompat.setImageTintList(binding.ivDeliveryStatus, color);
                    binding.ivDeliveryStatus.setContentDescription(
                            context.getString(R.string.delivery_status_not_delivered));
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

        private void styleStatusButton(
                @NonNull final MaterialButton button,
                final boolean selected,
                @ColorRes final int filledBackgroundColorRes,
                @ColorRes final int accentColorRes) {
            final Context context = binding.getRoot().getContext();
            final int strokeWidthPx =
                    PixelConverter.of(context.getResources().getDisplayMetrics()).dpToPx(1);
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
}
