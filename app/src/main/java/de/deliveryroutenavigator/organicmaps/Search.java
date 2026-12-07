package de.deliveryroutenavigator.organicmaps;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchEngine;
import app.organicmaps.sdk.search.SearchListener;
import app.organicmaps.sdk.search.SearchResult;

public class Search {

    private final Context context;
    private static final AtomicLong requestIdGenerator = new AtomicLong();

    public Search(final Context context) {
        this.context = context;
    }

    public void search(final String query, Consumer<List<SearchResult>> doWithSearchResults) {
        final long requestId = requestIdGenerator.incrementAndGet();
        SearchEngine.INSTANCE.addListener(
                new SearchListener() {

                    private List<SearchResult> results = List.of();

                    @Override
                    public void onResultsUpdate(@NonNull final SearchResult[] results, final long timestamp) {
                        if (timestamp != requestId) {
                            return;
                        }
                        this.results = Arrays.stream(results).toList();
                    }

                    @Override
                    public void onResultsEnd(final long timestamp) {
                        if (timestamp != requestId) {
                            return;
                        }
                        SearchEngine.INSTANCE.removeListener(this);
                        doWithSearchResults.accept(results);
                    }
                });
        SearchEngine.INSTANCE.search(context, query, false, requestId, false, 0.0, 0.0);
    }
}
