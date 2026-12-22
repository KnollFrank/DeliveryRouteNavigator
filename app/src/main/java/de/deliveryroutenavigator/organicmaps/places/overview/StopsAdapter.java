package de.deliveryroutenavigator.organicmaps.places.overview;

import android.annotation.SuppressLint;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.deliveryroutenavigator.databinding.ItemAddStopBinding;
import de.deliveryroutenavigator.databinding.ItemStopBinding;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Stop;

public class StopsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    static final int TYPE_STOP = 0;
    static final int TYPE_ADD_STOP = 1;

    public interface StopsListener {
        void onStopClicked(int position);

        void onStopDeleteClicked(@NonNull RecyclerView.ViewHolder viewHolder);

        void onStartDrag(@NonNull RecyclerView.ViewHolder viewHolder);

        void onAddStopClicked();
    }

    private final StopsListener listener;
    private final List<Stop> stops = new ArrayList<>();
    private OptimizationType optimizationType = OptimizationType.ANY_DESTINATION;

    public StopsAdapter(@NonNull final StopsListener listener) {
        this.listener = Objects.requireNonNull(listener, "listener");
    }

    public void setRoute(@NonNull final Route route, @NonNull final OptimizationType optimizationType) {
        this.stops.clear();
        this.stops.addAll(route.stops());
        this.optimizationType = Objects.requireNonNull(optimizationType, "optimizationType");
        notifyDataSetChanged();
    }

    @NonNull
    public List<Stop> getStops() {
        return List.copyOf(stops);
    }

    public int getStopCount() {
        return stops.size();
    }

    public void moveStop(@NonNull final RecyclerView.ViewHolder draggedItem,
                         @NonNull final RecyclerView.ViewHolder targetItem) {
        final int fromPosition = draggedItem.getBindingAdapterPosition();
        final int toPosition = targetItem.getBindingAdapterPosition();
        if (fromPosition == RecyclerView.NO_POSITION
                || toPosition == RecyclerView.NO_POSITION
                || fromPosition == toPosition
                || fromPosition >= stops.size()
                || toPosition >= stops.size()) {
            return;
        }
        stops.add(toPosition, stops.remove(fromPosition));
        notifyItemMoved(fromPosition, toPosition);
    }

    @Override
    public int getItemViewType(final int position) {
        return position == stops.size() ? TYPE_ADD_STOP : TYPE_STOP;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_ADD_STOP) {
            return new AddStopViewHolder(ItemAddStopBinding.inflate(inflater, parent, false));
        }
        return new ViewHolder(ItemStopBinding.inflate(inflater, parent, false));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public void onBindViewHolder(@NonNull final RecyclerView.ViewHolder holder, final int position) {
        if (holder instanceof AddStopViewHolder) {
            holder.itemView.setOnClickListener(_view -> listener.onAddStopClicked());
            return;
        }
        if (!(holder instanceof final ViewHolder stopHolder)) {
            return;
        }
        final Stop stop = stops.get(position);
        stopHolder.binding.tvAddress.setText(stop.mapObject().getTitle());
        stopHolder.setDeliveryStatus(stop.deliveryStatus());
        bindMarker(stopHolder, position);

        stopHolder.binding.ivDelete.setOnClickListener(_view -> listener.onStopDeleteClicked(stopHolder));

        final boolean canReorder = stops.size() >= 2;
        stopHolder.binding.ivDrag.setVisibility(canReorder ? View.VISIBLE : View.GONE);
        if (canReorder) {
            stopHolder.binding.ivDrag.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    final ViewParent parent = view.getParent();
                    if (parent != null) {
                        parent.requestDisallowInterceptTouchEvent(true);
                    }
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
            if (adapterPosition != RecyclerView.NO_POSITION && adapterPosition < stops.size()) {
                listener.onStopClicked(adapterPosition);
            }
        });
    }

    private void bindMarker(@NonNull final ViewHolder holder, final int position) {
        holder.binding.tvIndexLetter.setVisibility(View.GONE);
        holder.binding.viewOriginMarker.setVisibility(View.GONE);
        holder.binding.ivDestinationMarker.setVisibility(View.GONE);
        if (isOriginOfRoute(position)) {
            holder.binding.viewOriginMarker.setVisibility(View.VISIBLE);
        } else if (isDestinationOfRoute(position) && optimizationType == OptimizationType.FIXED_DESTINATION) {
            holder.binding.ivDestinationMarker.setVisibility(View.VISIBLE);
        } else {
            holder.setIndexLetterForPosition(position - 1);
        }
    }

    @Override
    public int getItemCount() {
        return stops.size() + 1;
    }

    private static boolean isOriginOfRoute(final int position) {
        return position == 0;
    }

    private boolean isDestinationOfRoute(final int position) {
        return position == stops.size() - 1;
    }

    static class AddStopViewHolder extends RecyclerView.ViewHolder {

        AddStopViewHolder(@NonNull final ItemAddStopBinding binding) {
            super(binding.getRoot());
        }
    }
}
