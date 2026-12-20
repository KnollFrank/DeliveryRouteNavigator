package de.deliveryroutenavigator.organicmaps.places.search;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.databinding.ItemPlaceBinding;

class PlacesSearchAdapter extends RecyclerView.Adapter<ViewHolder> {

    private final List<SearchResult> searchResults = new ArrayList<>();
    private final Consumer<SearchResult> onSearchResultClickedListener;

    public PlacesSearchAdapter(final Consumer<SearchResult> onSearchResultClickedListener) {
        this.onSearchResultClickedListener = onSearchResultClickedListener;
    }

    public void setSearchResults(final List<SearchResult> searchResults) {
        this.searchResults.clear();
        this.searchResults.addAll(searchResults);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(final @NonNull ViewGroup parent, final int viewType) {
        return new ViewHolder(
                ItemPlaceBinding.inflate(
                        LayoutInflater.from(parent.getContext()),
                        parent,
                        false));
    }

    @Override
    public void onBindViewHolder(final @NonNull ViewHolder holder, final int position) {
        holder.bind(searchResults.get(position), onSearchResultClickedListener);
    }

    @Override
    public int getItemCount() {
        return searchResults.size();
    }
}