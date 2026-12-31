package de.deliveryroutenavigator.organicmaps.places.search;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.databinding.ItemPlaceBinding;
import de.deliveryroutenavigator.databinding.ItemPlaceSuggestBinding;
import de.deliveryroutenavigator.databinding.ItemSearchHistoryBinding;
import de.deliveryroutenavigator.databinding.ItemSearchHistoryHeaderBinding;
import de.deliveryroutenavigator.databinding.ItemSearchHistoryMoreBinding;

class PlacesSearchAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    private static final int VIEW_TYPE_HISTORY_HEADER = 1;
    private static final int VIEW_TYPE_HISTORY_ITEM = 2;
    private static final int VIEW_TYPE_HISTORY_SHOW_MORE = 3;
    private static final int VIEW_TYPE_SUGGEST = 4;
    private static final int VIEW_TYPE_PLACE_RESULT = 5;

    private sealed interface ListItem {
        record HistoryHeader() implements ListItem {
        }

        record HistoryItem(@NonNull AddressHistoryEntry entry, @NonNull String highlightQuery) implements ListItem {
        }

        record HistoryShowMore() implements ListItem {
        }

        record PlaceItem(@NonNull SearchResult searchResult) implements ListItem {
        }
    }

    private final List<ListItem> items = new ArrayList<>();
    private final Consumer<SearchResult> onSearchResultClickedListener;
    private final Consumer<SearchResult> onSuggestionClickedListener;
    private final Consumer<AddressHistoryEntry> onHistoryItemClickedListener;
    private final Consumer<AddressHistoryEntry> onHistoryItemLongClickedListener;
    private final Runnable onShowMoreHistoryClickedListener;

    public PlacesSearchAdapter(
            final @NonNull Consumer<SearchResult> onSearchResultClickedListener,
            final @NonNull Consumer<SearchResult> onSuggestionClickedListener,
            final @NonNull Consumer<AddressHistoryEntry> onHistoryItemClickedListener,
            final @NonNull Consumer<AddressHistoryEntry> onHistoryItemLongClickedListener,
            final @NonNull Runnable onShowMoreHistoryClickedListener) {
        this.onSearchResultClickedListener = onSearchResultClickedListener;
        this.onSuggestionClickedListener = onSuggestionClickedListener;
        this.onHistoryItemClickedListener = onHistoryItemClickedListener;
        this.onHistoryItemLongClickedListener = onHistoryItemLongClickedListener;
        this.onShowMoreHistoryClickedListener = onShowMoreHistoryClickedListener;
    }

    public void showHistory(final @NonNull List<AddressHistoryEntry> historyEntries,
                            final boolean hasMore) {
        items.clear();
        if (!historyEntries.isEmpty()) {
            items.add(new ListItem.HistoryHeader());
            for (final AddressHistoryEntry entry : historyEntries) {
                items.add(new ListItem.HistoryItem(entry, ""));
            }
            if (hasMore) {
                items.add(new ListItem.HistoryShowMore());
            }
        }
        notifyDataSetChanged();
    }

    public void showQueryResults(final @NonNull String query,
                                 final @NonNull List<AddressHistoryEntry> matchingHistory,
                                 final @NonNull List<SearchResult> searchResults) {
        items.clear();
        for (final AddressHistoryEntry entry : matchingHistory) {
            items.add(new ListItem.HistoryItem(entry, query));
        }
        for (final SearchResult result : searchResults) {
            items.add(new ListItem.PlaceItem(result));
        }
        notifyDataSetChanged();
    }

    public boolean shouldDrawDividerAfter(final int position) {
        if (position < 0 || position >= items.size() - 1) {
            return false;
        }
        final ListItem current = items.get(position);
        final ListItem next = items.get(position + 1);
        return !(current instanceof ListItem.HistoryHeader)
                && !(next instanceof ListItem.HistoryShowMore);
    }

    public boolean isHistoryItem(final int position) {
        return position >= 0
                && position < items.size()
                && items.get(position) instanceof ListItem.HistoryItem;
    }

    @Override
    public int getItemViewType(final int position) {
        final ListItem item = items.get(position);
        if (item instanceof ListItem.HistoryHeader) {
            return VIEW_TYPE_HISTORY_HEADER;
        }
        if (item instanceof ListItem.HistoryItem) {
            return VIEW_TYPE_HISTORY_ITEM;
        }
        if (item instanceof ListItem.HistoryShowMore) {
            return VIEW_TYPE_HISTORY_SHOW_MORE;
        }
        final SearchResult result = ((ListItem.PlaceItem) item).searchResult();
        return switch (result.type) {
            case SearchResult.TYPE_SUGGEST, SearchResult.TYPE_PURE_SUGGEST -> VIEW_TYPE_SUGGEST;
            default -> VIEW_TYPE_PLACE_RESULT;
        };
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(final @NonNull ViewGroup parent, final int viewType) {
        final LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        return switch (viewType) {
            case VIEW_TYPE_HISTORY_HEADER ->
                    new HistoryHeaderViewHolder(ItemSearchHistoryHeaderBinding.inflate(inflater, parent, false));
            case VIEW_TYPE_HISTORY_ITEM ->
                    new HistoryItemViewHolder(ItemSearchHistoryBinding.inflate(inflater, parent, false));
            case VIEW_TYPE_HISTORY_SHOW_MORE ->
                    new HistoryShowMoreViewHolder(ItemSearchHistoryMoreBinding.inflate(inflater, parent, false));
            case VIEW_TYPE_SUGGEST ->
                    new SuggestViewHolder(ItemPlaceSuggestBinding.inflate(inflater, parent, false));
            default ->
                    new ViewHolder(ItemPlaceBinding.inflate(inflater, parent, false));
        };
    }

    @Override
    public void onBindViewHolder(final @NonNull RecyclerView.ViewHolder holder, final int position) {
        final ListItem item = items.get(position);
        if (holder instanceof HistoryItemViewHolder historyHolder
                && item instanceof ListItem.HistoryItem historyItem) {
            historyHolder.bind(
                    historyItem.entry(),
                    historyItem.highlightQuery(),
                    onHistoryItemClickedListener,
                    onHistoryItemLongClickedListener);
        } else if (holder instanceof HistoryShowMoreViewHolder moreHolder) {
            moreHolder.bind(onShowMoreHistoryClickedListener);
        } else if (holder instanceof SuggestViewHolder suggestViewHolder
                && item instanceof ListItem.PlaceItem placeItem) {
            suggestViewHolder.bind(placeItem.searchResult(), onSuggestionClickedListener);
        } else if (holder instanceof ViewHolder resultViewHolder
                && item instanceof ListItem.PlaceItem placeItem) {
            resultViewHolder.bind(placeItem.searchResult(), onSearchResultClickedListener);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static class HistoryHeaderViewHolder extends RecyclerView.ViewHolder {

        HistoryHeaderViewHolder(final @NonNull ItemSearchHistoryHeaderBinding binding) {
            super(binding.getRoot());
        }
    }

    private static class HistoryShowMoreViewHolder extends RecyclerView.ViewHolder {

        HistoryShowMoreViewHolder(final @NonNull ItemSearchHistoryMoreBinding binding) {
            super(binding.getRoot());
        }

        void bind(final @NonNull Runnable onClick) {
            itemView.setOnClickListener(view -> onClick.run());
        }
    }

    private static class HistoryItemViewHolder extends RecyclerView.ViewHolder {

        private final ItemSearchHistoryBinding binding;

        HistoryItemViewHolder(final @NonNull ItemSearchHistoryBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(final @NonNull AddressHistoryEntry entry,
                  final @NonNull String highlightQuery,
                  final @NonNull Consumer<AddressHistoryEntry> onClick,
                  final @NonNull Consumer<AddressHistoryEntry> onLongClick) {
            binding.textHistoryTitle.setText(highlightMatches(entry.displayTitle(), highlightQuery));

            final String secondaryText = entry.displaySecondaryText();
            if (TextUtils.isEmpty(secondaryText)) {
                binding.textHistorySubtitle.setVisibility(View.GONE);
            } else {
                binding.textHistorySubtitle.setText(highlightMatches(secondaryText, highlightQuery));
                binding.textHistorySubtitle.setVisibility(View.VISIBLE);
            }

            itemView.setOnClickListener(view -> onClick.accept(entry));
            itemView.setOnLongClickListener(view -> {
                onLongClick.accept(entry);
                return true;
            });
        }

        @NonNull
        private static CharSequence highlightMatches(final @NonNull String text,
                                                     final @NonNull String query) {
            if (TextUtils.isEmpty(text) || TextUtils.isEmpty(query)) {
                return text;
            }
            final List<int[]> ranges = AddressHistoryMatcher.findMatchRanges(text, query);
            if (ranges.isEmpty()) {
                return text;
            }
            final SpannableStringBuilder builder = new SpannableStringBuilder(text);
            for (final int[] range : ranges) {
                builder.setSpan(
                        new StyleSpan(Typeface.BOLD),
                        range[0],
                        range[1],
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return builder;
        }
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
