package de.deliveryroutenavigator.organicmaps.places;

import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.R;

class ViewHolder extends RecyclerView.ViewHolder {

    private final TextView textName;
    private final TextView textAddress;

    public ViewHolder(final @NonNull View itemView) {
        super(itemView);
        textName = itemView.findViewById(R.id.text_place_name);
        textAddress = itemView.findViewById(R.id.text_place_address);
    }

    public void bind(final SearchResult searchResult, final Consumer<SearchResult> onSearchResultClickedListener) {
        textName.setText(searchResult.getTitle(itemView.getContext()));
        final String address = getFormattedAddress(searchResult).toString();
        if (address.isEmpty()) {
            textAddress.setVisibility(View.GONE);
        } else {
            textAddress.setVisibility(View.VISIBLE);
            textAddress.setText(address);
        }
        itemView.setOnClickListener(view -> onSearchResultClickedListener.accept(searchResult));
    }

    private static Spannable getFormattedAddress(final SearchResult searchResult) {
        final String address = searchResult.description != null ? searchResult.description.region : "?";
        final SpannableStringBuilder builder = new SpannableStringBuilder(address);
        searchResult.formatText(builder, searchResult.descHighlightRanges);
        return builder;
    }
}
