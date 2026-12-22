package de.deliveryroutenavigator.organicmaps.places.search;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ItemPlaceBinding;

class ViewHolder extends RecyclerView.ViewHolder {

    private final ItemPlaceBinding binding;

    public ViewHolder(final @NonNull ItemPlaceBinding binding) {
        super(binding.getRoot());
        this.binding = binding;
    }

    public void bind(final @NonNull SearchResult searchResult,
                     final @NonNull Consumer<SearchResult> onSearchResultClickedListener) {
        final Context context = itemView.getContext();
        binding.textPlaceName.setText(searchResult.getFormattedTitle(context));

        final SearchResult.Description description = searchResult.description;
        final boolean hasDescription = description != null && setTextAndHideIfEmpty(binding.textPlaceDescription, description.description);
        if (description == null) {
            binding.textPlaceDescription.setVisibility(View.GONE);
        }
        final boolean hasOpeningHours = bindOpeningHours(context, description);
        binding.layoutDescriptionRow.setVisibility(hasDescription || hasOpeningHours ? View.VISIBLE : View.GONE);

        final boolean hasAddress = bindAddress(searchResult);
        final String distanceText = description != null && description.distance != null
                ? description.distance.toString(context)
                : null;
        final boolean hasDistance = setTextAndHideIfEmpty(binding.textPlaceDistance, distanceText);
        binding.layoutRegionRow.setVisibility(hasAddress || hasDistance ? View.VISIBLE : View.GONE);

        itemView.setOnClickListener(view -> onSearchResultClickedListener.accept(searchResult));
    }

    private boolean bindOpeningHours(final @NonNull Context context,
                                     final @Nullable SearchResult.Description description) {
        if (description == null) {
            binding.textPlaceOpen.setVisibility(View.GONE);
            return false;
        }

        switch (description.openNow) {
            case SearchResult.OPEN_NOW_YES -> {
                if (description.minutesUntilClosed >= 0 && description.minutesUntilClosed < 60) {
                    final String time = description.minutesUntilClosed + " " + context.getString(R.string.search_minute);
                    binding.textPlaceOpen.setText(context.getString(R.string.search_closes_in, time));
                    binding.textPlaceOpen.setTextColor(ContextCompat.getColor(context, R.color.search_status_closing_soon));
                } else {
                    binding.textPlaceOpen.setText(R.string.search_open_now);
                    binding.textPlaceOpen.setTextColor(ContextCompat.getColor(context, R.color.search_status_open));
                }
                binding.textPlaceOpen.setVisibility(View.VISIBLE);
                return true;
            }
            case SearchResult.OPEN_NOW_NO -> {
                if (description.minutesUntilOpen >= 0 && description.minutesUntilOpen < 60) {
                    final String time = description.minutesUntilOpen + " " + context.getString(R.string.search_minute);
                    binding.textPlaceOpen.setText(context.getString(R.string.search_opens_in, time));
                } else {
                    binding.textPlaceOpen.setText(R.string.search_closed);
                }
                binding.textPlaceOpen.setTextColor(ContextCompat.getColor(context, R.color.search_status_closed));
                binding.textPlaceOpen.setVisibility(View.VISIBLE);
                return true;
            }
            default -> {
                binding.textPlaceOpen.setVisibility(View.GONE);
                return false;
            }
        }
    }

    private boolean bindAddress(final @NonNull SearchResult searchResult) {
        final String region = searchResult.description != null ? searchResult.description.region : null;
        if (TextUtils.isEmpty(region)) {
            binding.textPlaceAddress.setVisibility(View.GONE);
            return false;
        }

        final SpannableStringBuilder builder = new SpannableStringBuilder(region);
        searchResult.formatText(builder, searchResult.descHighlightRanges);
        binding.textPlaceAddress.setText(builder);
        binding.textPlaceAddress.setVisibility(View.VISIBLE);
        return true;
    }

    private static boolean setTextAndHideIfEmpty(final @NonNull TextView view, final @Nullable CharSequence text) {
        if (TextUtils.isEmpty(text)) {
            view.setVisibility(View.GONE);
            return false;
        }
        view.setText(text);
        view.setVisibility(View.VISIBLE);
        return true;
    }
}
