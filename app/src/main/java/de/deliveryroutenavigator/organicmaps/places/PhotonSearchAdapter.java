package de.deliveryroutenavigator.organicmaps.places;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

import de.deliveryroutenavigator.R;

public class PhotonSearchAdapter extends RecyclerView.Adapter<PhotonSearchAdapter.ViewHolder> {

    public interface OnPlaceClickListener {

        void onPlaceClick(PhotonPlace place);
    }

    private final List<PhotonPlace> places = new ArrayList<>();
    private final OnPlaceClickListener listener;

    public PhotonSearchAdapter(final OnPlaceClickListener listener) {
        this.listener = listener;
    }

    public void setPlaces(final List<PhotonPlace> newPlaces) {
        this.places.clear();
        if (newPlaces != null) {
            this.places.addAll(newPlaces);
        }
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(final @NonNull ViewGroup parent, final int viewType) {
        return new ViewHolder(
                LayoutInflater
                        .from(parent.getContext())
                        .inflate(R.layout.item_photon_place, parent, false));
    }

    @Override
    public void onBindViewHolder(final @NonNull ViewHolder holder, final int position) {
        final PhotonPlace place = places.get(position);
        holder.bind(place, listener);
    }

    @Override
    public int getItemCount() {
        return places.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {

        private final TextView textName;
        private final TextView textAddress;

        public ViewHolder(final @NonNull View itemView) {
            super(itemView);
            textName = itemView.findViewById(R.id.text_place_name);
            textAddress = itemView.findViewById(R.id.text_place_address);
        }

        public void bind(final PhotonPlace place, final OnPlaceClickListener listener) {
            textName.setText(place.getDisplayName());
            final String address = place.getFormattedAddress();
            if (address.isEmpty() || address.equals(place.getDisplayName())) {
                textAddress.setVisibility(View.GONE);
            } else {
                textAddress.setVisibility(View.VISIBLE);
                textAddress.setText(address);
            }

            itemView.setOnClickListener(view -> {
                if (listener != null) {
                    listener.onPlaceClick(place);
                }
            });
        }
    }
}