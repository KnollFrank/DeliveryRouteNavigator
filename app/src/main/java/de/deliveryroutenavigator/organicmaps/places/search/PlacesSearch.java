package de.deliveryroutenavigator.organicmaps.places.search;

import android.Manifest;
import android.content.Context;
import android.location.Location;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresPermission;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

import app.organicmaps.sdk.search.SearchEngine;
import app.organicmaps.sdk.search.SearchListener;
import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.common.location.LocationProvider;

public class PlacesSearch {

    private final Context context;
    private static final AtomicLong requestIdGenerator = new AtomicLong();

    private record SearchParams(boolean hasLocation, double lat, double lon) {
    }

    public PlacesSearch(final Context context) {
        this.context = context;
    }

    @RequiresPermission(allOf = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION})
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
        LocationProvider
                .of(context)
                .fetchCurrentLocation(
                        location -> {
                            final SearchParams searchParams = getSearchParams(location);
                            SearchEngine.INSTANCE.search(
                                    context,
                                    query,
                                    false,
                                    requestId,
                                    searchParams.hasLocation(),
                                    searchParams.lat(),
                                    searchParams.lon());
                        });
    }

    private static SearchParams getSearchParams(final Optional<Location> location) {
        return location
                .map(_location -> new SearchParams(true, _location.getLatitude(), _location.getLongitude()))
                .orElseGet(() -> new SearchParams(false, 0, 0));
    }
}
