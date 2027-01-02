package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.List;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ItemStopBinding;
import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.RouteSchedule;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.TimeWindowFormatter;

class ViewHolder extends RecyclerView.ViewHolder {

    public final ItemStopBinding binding;

    public ViewHolder(@NonNull final ItemStopBinding binding) {
        super(binding.getRoot());
        this.binding = binding;
    }

    public void setIndexLetterForPosition(final int position) {
        binding.tvIndexLetter.setVisibility(View.VISIBLE);
        binding.tvIndexLetter.setText(StopIndexFormatter.getIndexLetter(position));
    }

    public void setDeliveryStatus(@NonNull final DeliveryStatus deliveryStatus) {
        final Context context = itemView.getContext();
        switch (deliveryStatus) {
            case PENDING -> binding.ivDeliveryStatus.setVisibility(View.GONE);
            case DELIVERED -> {
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_overlay_package_delivered);
                ImageViewCompat.setImageTintList(
                        binding.ivDeliveryStatus,
                        ContextCompat.getColorStateList(context, R.color.delivery_status_delivered));
                binding.ivDeliveryStatus.setContentDescription(
                        context.getString(R.string.delivery_status_delivered));
            }
            case NOT_DELIVERED -> {
                binding.ivDeliveryStatus.setVisibility(View.VISIBLE);
                binding.ivDeliveryStatus.setImageResource(R.drawable.ic_overlay_package_failed);
                ImageViewCompat.setImageTintList(
                        binding.ivDeliveryStatus,
                        ContextCompat.getColorStateList(context, R.color.delivery_status_not_delivered));
                binding.ivDeliveryStatus.setContentDescription(
                        context.getString(R.string.delivery_status_not_delivered));
            }
        }
    }

    public void setStopOrder(@NonNull final StopOrder stopOrder) {
        final Context context = itemView.getContext();
        switch (stopOrder) {
            case AUTO -> {
                binding.ivStopOrder.setVisibility(View.GONE);
                binding.ivStopOrder.setContentDescription(null);
            }
            case FIRST -> {
                binding.ivStopOrder.setVisibility(View.VISIBLE);
                binding.ivStopOrder.setImageResource(R.drawable.ic_stop_order_first);
                binding.ivStopOrder.setContentDescription(
                        context.getString(R.string.stop_order_first_content_description));
            }
            case LAST -> {
                binding.ivStopOrder.setVisibility(View.VISIBLE);
                binding.ivStopOrder.setImageResource(R.drawable.ic_stop_order_last);
                binding.ivStopOrder.setContentDescription(
                        context.getString(R.string.stop_order_last_content_description));
            }
        }
    }

    public void setStopScheduleInfo(@NonNull final Stop stop,
                                    @Nullable final RouteSchedule.StopSchedule stopSchedule,
                                    final boolean isStartRow,
                                    final boolean isEndRow) {
        final Context context = itemView.getContext();
        final boolean is24Hour = DateFormat.is24HourFormat(context);
        final String hourUnit = context.getString(R.string.time_unit_hour);
        final String minuteUnit = context.getString(R.string.time_unit_minute);
        final List<String> parts = new ArrayList<>(4);

        final boolean missedWarning =
                !isStartRow && !isEndRow
                        && stopSchedule != null
                        && stopSchedule.hasActiveTimeWindowWarning();
        final boolean waitingHighlight =
                !isStartRow && !isEndRow
                        && !missedWarning
                        && stopSchedule != null
                        && stopSchedule.hasWaitingTime();

        if (stopSchedule != null) {
            if (isStartRow) {
                final String startText =
                        TimeWindowFormatter.formatTimeOfDaySeconds(
                                stopSchedule.departureSeconds(), is24Hour);
                parts.add(context.getString(R.string.stop_eta_start_label, startText));
            } else {
                final String arrivalText =
                        TimeWindowFormatter.formatArrivalSeconds(
                                stopSchedule.arrivalSeconds(),
                                isEndRow ? null : stop.latestArrivalMinuteOfDay(),
                                is24Hour);
                parts.add(context.getString(R.string.stop_eta_label, arrivalText));
            }
        }

        if (!isStartRow && !isEndRow && stop.hasTimeWindow()) {
            final String windowText = TimeWindowFormatter.formatTimeWindow(
                    stop.earliestArrivalMinuteOfDay(),
                    stop.latestArrivalMinuteOfDay(),
                    is24Hour,
                    context.getString(R.string.time_window_from_prefix),
                    context.getString(R.string.time_window_until_prefix));
            if (missedWarning) {
                parts.add(context.getString(R.string.stop_time_window_missed_detail, windowText));
            } else {
                parts.add(windowText);
            }
        }

        if (waitingHighlight) {
            final String waitText = TimeWindowFormatter.formatCompactDuration(
                    stopSchedule.waitingSeconds(), hourUnit, minuteUnit);
            parts.add(context.getString(R.string.stop_waiting_duration, waitText));
        }

        if (stopSchedule != null && stopSchedule.drivingToNextSeconds() != null) {
            final String driveText = TimeWindowFormatter.formatCompactDuration(
                    stopSchedule.drivingToNextSeconds(), hourUnit, minuteUnit);
            parts.add(context.getString(R.string.stop_drive_to_next, driveText));
        }

        if (parts.isEmpty()) {
            binding.tvStopMeta.setVisibility(View.GONE);
            binding.tvStopMeta.setText(null);
            binding.ivTimeWindowWarning.setVisibility(View.GONE);
            return;
        }

        binding.tvStopMeta.setText(String.join(" · ", parts));
        binding.tvStopMeta.setVisibility(View.VISIBLE);
        if (missedWarning) {
            binding.tvStopMeta.setTextColor(
                    ContextCompat.getColor(context, R.color.time_window_missed_text));
            binding.tvStopMeta.setTypeface(Typeface.DEFAULT_BOLD);
            binding.ivTimeWindowWarning.setVisibility(View.VISIBLE);
        } else if (waitingHighlight) {
            binding.tvStopMeta.setTextColor(
                    ContextCompat.getColor(context, R.color.time_window_waiting_text));
            binding.tvStopMeta.setTypeface(Typeface.DEFAULT);
            binding.ivTimeWindowWarning.setVisibility(View.GONE);
        } else {
            binding.tvStopMeta.setTextColor(
                    MaterialColors.getColor(
                            binding.tvStopMeta,
                            android.R.attr.textColorSecondary,
                            ContextCompat.getColor(context, R.color.black)));
            binding.tvStopMeta.setTypeface(Typeface.DEFAULT);
            binding.ivTimeWindowWarning.setVisibility(View.GONE);
        }
    }
}
