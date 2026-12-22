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
import de.deliveryroutenavigator.databinding.ItemPlaceSuggestBinding;

class PlacesSearchAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private final List<SearchResult> searchResults = new ArrayList<>();
    private final Consumer<SearchResult> onSearchResultClickedListener;
    private final Consumer<SearchResult> onSuggestionClickedListener;

    public PlacesSearchAdapter(final @NonNull Consumer<SearchResult> onSearchResultClickedListener,
                               final @NonNull Consumer<SearchResult> onSuggestionClickedListener) {
        this.onSearchResultClickedListener = onSearchResultClickedListener;
        this.onSuggestionClickedListener = onSuggestionClickedListener;
    }

    public void setSearchResults(final @NonNull List<SearchResult> searchResults) {
        this.searchResults.clear();
        this.searchResults.addAll(searchResults);
        notifyDataSetChanged();
    }

    @Override
    public int getItemViewType(final int position) {
        return searchResults.get(position).type;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(final @NonNull ViewGroup parent, final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        return switch (viewType) {
            case SearchResult.TYPE_SUGGEST, SearchResult.TYPE_PURE_SUGGEST ->
                    new SuggestViewHolder(ItemPlaceSuggestBinding.inflate(inflater, parent, false));
            default ->
                    new ViewHolder(ItemPlaceBinding.inflate(inflater, parent, false));
        };
    }

    @Override
    public void onBindViewHolder(final @NonNull RecyclerView.ViewHolder holder, final int position) {
        final SearchResult result = searchResults.get(position);
        if (holder instanceof SuggestViewHolder suggestViewHolder) {
            suggestViewHolder.bind(result, onSuggestionClickedListener);
        } else if (holder instanceof ViewHolder resultViewHolder) {
            resultViewHolder.bind(result, onSearchResultClickedListener);
        }
    }

    @Override
    public int getItemCount() {
        return searchResults.size();
    }

    private static class SuggestViewHolder extends RecyclerView.ViewHolder {

        private final ItemPlaceSuggestBinding binding;

        SuggestViewHolder(final @NonNull ItemPlaceSuggestBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(final @NonNull SearchResult searchResult,
                  final @NonNull Consumer<SearchResult> onSuggestionClickedListener) {
            binding.textSuggestion.setText(searchResult.getFormattedTitle(itemView.getContext()));
            itemView.setOnClickListener(view -> onSuggestionClickedListener.accept(searchResult));
        }
    }
}
