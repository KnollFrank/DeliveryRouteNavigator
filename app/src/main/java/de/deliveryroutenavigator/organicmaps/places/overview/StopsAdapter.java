package de.deliveryroutenavigator.organicmaps.places.overview;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.IntConsumer;

import de.deliveryroutenavigator.databinding.ItemStopBinding;
import de.deliveryroutenavigator.organicmaps.routing.Route;
import de.deliveryroutenavigator.organicmaps.routing.Stop;

public class StopsAdapter extends RecyclerView.Adapter<ViewHolder> {

    private final IntConsumer onStopClickListener;
    private Optional<Route> route = Optional.empty();
    private Optional<OptimizationType> optimizationType = Optional.empty();

    public StopsAdapter(@NonNull final IntConsumer onStopClickListener) {
        this.onStopClickListener = Objects.requireNonNull(onStopClickListener, "onStopClickListener");
    }

    public void setRoute(final Route route, final OptimizationType optimizationType) {
        this.route = Optional.of(route);
        this.optimizationType = Optional.of(optimizationType);
        notifyDataSetChanged();
    }

    public Optional<Route> getRoute() {
        return route;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        return new ViewHolder(
                ItemStopBinding
                        .inflate(
                                LayoutInflater.from(parent.getContext()),
                                parent,
                                false));
    }

    @Override
    public void onBindViewHolder(@NonNull final ViewHolder holder, final int position) {
        final Stop stop = route.orElseThrow().stops().get(position);
        holder.binding.tvAddress.setText(stop.mapObject().getTitle());
        holder.setDeliveryStatus(stop.deliveryStatus());
        holder.setDots(position, getItemCount());
        // Marker logic
        holder.binding.tvIndexLetter.setVisibility(View.GONE);
        holder.binding.viewOriginMarker.setVisibility(View.GONE);
        holder.binding.ivDestinationMarker.setVisibility(View.GONE);
        if (isOriginOfRoute(position)) {
            holder.binding.viewOriginMarker.setVisibility(View.VISIBLE);
        } else if (isDestinationOfRoute(position) && optimizationType.orElseThrow() == OptimizationType.FIXED_DESTINATION) {
            holder.binding.ivDestinationMarker.setVisibility(View.VISIBLE);
        } else {
            holder.binding.tvIndexLetter.setVisibility(View.VISIBLE);
            if (isDestinationOfRoute(position)) {
                holder.binding.ivDestinationMarker.setVisibility(View.VISIBLE);
            }
            holder.setIndexLetterForPosition(position - 1);
        }
        final View.OnClickListener clickListener = _view -> {
            final int adapterPosition = holder.getBindingAdapterPosition();
            if (adapterPosition != RecyclerView.NO_POSITION) {
                onStopClickListener.accept(adapterPosition);
            }
        };
        holder.binding.cardDetails.setOnClickListener(clickListener);
        holder.itemView.setOnClickListener(clickListener);
    }

    @Override
    public int getItemCount() {
        return route
                .map(Route::stops)
                .map(List::size)
                .orElse(0);
    }

    private static boolean isOriginOfRoute(final int position) {
        return position == 0;
    }

    private boolean isDestinationOfRoute(final int position) {
        return position == getItemCount() - 1;
    }
}
