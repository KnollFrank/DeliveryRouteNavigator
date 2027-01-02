package de.deliveryroutenavigator.organicmaps.places.overview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ItemAddEndBinding;
import de.deliveryroutenavigator.databinding.ItemAddStartBinding;
import de.deliveryroutenavigator.databinding.ItemAddStopBinding;
import de.deliveryroutenavigator.databinding.ItemStopBinding;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.RouteSchedule;
import de.deliveryroutenavigator.organicmaps.routing.Stop;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;

public class StopsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    static final int TYPE_STOP = 0;
    static final int TYPE_ADD_START = 1;
    static final int TYPE_ADD_STOP = 2;
    static final int TYPE_ADD_END = 3;

    public interface StopsListener {

        void onStopClicked(int routeStopIndex);

        void onStartDrag(@NonNull RecyclerView.ViewHolder viewHolder);

        void onAddStartClicked();

        void onAddStopClicked();

        void onAddEndClicked();
    }

    private final StopsListener listener;
    @Nullable
    private Stop startStop;
    private final List<Stop> deliveryStops = new ArrayList<>();
    @Nullable
    private Stop endStop;
    @Nullable
    private RouteSchedule routeSchedule;
    private int selectableItemBackgroundRes;

    public StopsAdapter(@NonNull final StopsListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void setRoute(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        this.startStop = route.start();
        this.deliveryStops.clear();
        this.deliveryStops.addAll(route.deliveryStops());
        this.endStop = route.end();
        notifyDataSetChanged();
    }

    public void setRouteSchedule(@Nullable final RouteSchedule schedule) {
        if (Objects.equals(this.routeSchedule, schedule)) {
            return;
        }
        this.routeSchedule = schedule;
        notifyDataSetChanged();
    }

    @NonNull
    public List<Stop> getDeliveryStops() {
        return List.copyOf(deliveryStops);
    }

    public boolean isDraggableDeliveryStop(final int adapterPosition) {
        return deliveryStops.size() >= 2
                && adapterPosition >= 1
                && adapterPosition <= deliveryStops.size();
    }

    public void moveStop(@NonNull final RecyclerView.ViewHolder draggedItem,
                         @NonNull final RecyclerView.ViewHolder targetItem) {
        final int fromPosition = draggedItem.getBindingAdapterPosition();
        final int toPosition = targetItem.getBindingAdapterPosition();
        if (fromPosition == RecyclerView.NO_POSITION
                || toPosition == RecyclerView.NO_POSITION
                || fromPosition == toPosition
                || !isDraggableDeliveryStop(fromPosition)
                || !isDraggableDeliveryStop(toPosition)) {
            return;
        }
        deliveryStops.add(toPosition - 1, deliveryStops.remove(fromPosition - 1));
        notifyItemMoved(fromPosition, toPosition);
    }

    @Override
    public int getItemViewType(final int position) {
        if (position == 0) {
            return startStop != null ? TYPE_STOP : TYPE_ADD_START;
        }
        if (position == deliveryStops.size() + 1) {
            return TYPE_ADD_STOP;
        }
        if (position == deliveryStops.size() + 2) {
            return endStop != null ? TYPE_STOP : TYPE_ADD_END;
        }
        return TYPE_STOP;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_ADD_START) {
            return new ActionRowViewHolder(ItemAddStartBinding.inflate(inflater, parent, false).getRoot());
        }
        if (viewType == TYPE_ADD_STOP) {
            return new ActionRowViewHolder(ItemAddStopBinding.inflate(inflater, parent, false).getRoot());
        }
        if (viewType == TYPE_ADD_END) {
            return new ActionRowViewHolder(ItemAddEndBinding.inflate(inflater, parent, false).getRoot());
        }
        return new ViewHolder(ItemStopBinding.inflate(inflater, parent, false));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, final int position) {
        final int viewType = getItemViewType(position);
        if (viewType == TYPE_ADD_START) {
            holder.itemView.setOnClickListener(_view -> listener.onAddStartClicked());
            return;
        }
        if (viewType == TYPE_ADD_STOP) {
            holder.itemView.setOnClickListener(_view -> listener.onAddStopClicked());
            return;
        }
        if (viewType == TYPE_ADD_END) {
            holder.itemView.setOnClickListener(_view -> listener.onAddEndClicked());
            return;
        }
        if (!(holder instanceof final ViewHolder stopHolder)) {
            return;
        }
        final boolean isStartRow = position == 0;
        final boolean isEndRow = position == deliveryStops.size() + 2;
        final Stop stop = isStartRow
                ? startStop
                : (isEndRow ? endStop : deliveryStops.get(position - 1));
        if (stop == null) {
            return;
        }

        final int routeStopIndex = toRouteStopIndex(position);
        final RouteSchedule.StopSchedule stopSchedule =
                routeSchedule != null && routeStopIndex >= 0
                        ? routeSchedule.stopSchedule(routeStopIndex)
                        : null;

        stopHolder.itemView.setBackgroundResource(
                resolveStopBackground(stopHolder.itemView.getContext(), isStartRow, isEndRow));
        stopHolder.binding.tvAddress.setText(stop.mapObject().getTitle());
        stopHolder.setStopScheduleInfo(stop, stopSchedule, isStartRow, isEndRow);
        stopHolder.setStopOrder(isStartRow || isEndRow ? StopOrder.AUTO : stop.stopOrder());
        stopHolder.setDeliveryStatus(stop.deliveryStatus());
        bindMarker(stopHolder, position, isStartRow, isEndRow);

        final boolean canReorder = !isStartRow && !isEndRow && deliveryStops.size() >= 2;
        stopHolder.binding.ivDrag.setVisibility(canReorder ? View.VISIBLE : View.GONE);
        if (canReorder) {
            stopHolder.binding.ivDrag.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    listener.onStartDrag(stopHolder);
                    return true;
                }
                return false;
            });
        } else {
            stopHolder.binding.ivDrag.setOnTouchListener(null);
        }

        stopHolder.itemView.setOnClickListener(_view -> {
            final int adapterPosition = stopHolder.getBindingAdapterPosition();
            final int clickedRouteStopIndex = toRouteStopIndex(adapterPosition);
            if (clickedRouteStopIndex >= 0) {
                listener.onStopClicked(clickedRouteStopIndex);
            }
        });
    }

    private void bindMarker(@NonNull final ViewHolder holder,
                            final int adapterPosition,
                            final boolean isStartRow,
                            final boolean isEndRow) {
        holder.binding.tvIndexLetter.setVisibility(View.GONE);
        holder.binding.ivOriginMarker.setVisibility(View.GONE);
        holder.binding.ivDestinationMarker.setVisibility(View.GONE);
        if (isStartRow) {
            holder.binding.ivOriginMarker.setVisibility(View.VISIBLE);
        } else if (isEndRow) {
            holder.binding.ivDestinationMarker.setVisibility(View.VISIBLE);
        } else {
            holder.setIndexLetterForPosition(adapterPosition - 1);
        }
    }

    private int resolveStopBackground(@NonNull final Context context,
                                      final boolean isStartRow,
                                      final boolean isEndRow) {
        if (isStartRow) {
            return R.drawable.add_start_item_ripple;
        }
        if (isEndRow) {
            return R.drawable.add_stop_item_ripple;
        }
        if (selectableItemBackgroundRes == 0) {
            final TypedValue outValue = new TypedValue();
            context.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
            selectableItemBackgroundRes = outValue.resourceId;
        }
        return selectableItemBackgroundRes;
    }

    private int toRouteStopIndex(final int adapterPosition) {
        if (adapterPosition == RecyclerView.NO_POSITION) {
            return -1;
        }
        if (adapterPosition == 0) {
            return startStop != null ? 0 : -1;
        }
        if (adapterPosition >= 1 && adapterPosition <= deliveryStops.size()) {
            final int offset = startStop != null ? 1 : 0;
            return offset + (adapterPosition - 1);
        }
        if (adapterPosition == deliveryStops.size() + 2) {
            if (endStop == null) {
                return -1;
            }
            return (startStop != null ? 1 : 0) + deliveryStops.size();
        }
        return -1;
    }

    @Override
    public int getItemCount() {
        return deliveryStops.size() + 3;
    }

    static class ActionRowViewHolder extends RecyclerView.ViewHolder {

        ActionRowViewHolder(@NonNull final View itemView) {
            super(itemView);
        }
    }
}
