package de.deliveryroutenavigator.organicmaps.places.search;

import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.databinding.ItemPlaceBinding;

class ViewHolder extends RecyclerView.ViewHolder {

    private final ItemPlaceBinding binding;

    public ViewHolder(final ItemPlaceBinding binding) {
        super(binding.getRoot());
        this.binding = binding;
    }

    public void bind(final SearchResult searchResult, final Consumer<SearchResult> onSearchResultClickedListener) {
        binding.textPlaceName.setText(searchResult.getTitle(itemView.getContext()));
        final String address = getFormattedAddress(searchResult).toString();
        if (address.isEmpty()) {
            binding.textPlaceAddress.setVisibility(View.GONE);
        } else {
            binding.textPlaceAddress.setVisibility(View.VISIBLE);
            binding.textPlaceAddress.setText(address);
        }
        itemView.setOnClickListener(view -> onSearchResultClickedListener.accept(searchResult));
    }

    private static Spannable getFormattedAddress(final SearchResult searchResult) {
        final String address =
                searchResult.description != null ?
                        searchResult.description.region :
                        "?";
        final SpannableStringBuilder builder = new SpannableStringBuilder(address);
        searchResult.formatText(builder, searchResult.descHighlightRanges);
        return builder;
    }
}
