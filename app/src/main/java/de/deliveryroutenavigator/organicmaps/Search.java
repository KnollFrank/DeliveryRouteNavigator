package de.deliveryroutenavigator.organicmaps;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchEngine;
import app.organicmaps.sdk.search.SearchListener;
import app.organicmaps.sdk.search.SearchResult;

public class Search {

    private final Context context;

    public Search(final Context context) {
        this.context = context;
    }

    public void search(final String query, Consumer<List<SearchResult>> doWithSearchResults) {
        final long requestTimestamp = System.nanoTime();
        SearchEngine.INSTANCE.addListener(
                new SearchListener() {

                    private SearchResult[] results;

                    @Override
                    public void onResultsUpdate(@NonNull final SearchResult[] results, final long timestamp) {
                        if (timestamp != requestTimestamp) {
                            return;
                        }
                        this.results = results;
                    }

                    @Override
                    public void onResultsEnd(final long timestamp) {
                        if (timestamp != requestTimestamp) {
                            return;
                        }
                        SearchEngine.INSTANCE.removeListener(this);
                        doWithSearchResults.accept(Arrays.stream(results).toList());
                    }
                });
        SearchEngine.INSTANCE.search(context, query, false, requestTimestamp, false, 0.0, 0.0);
    }
}
