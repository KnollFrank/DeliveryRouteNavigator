package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LatLon;

public final class RouteMissingMapsResolver {

    private static final double EARTH_RADIUS_KM = 6371.0088;
    private static final double MIN_CORRIDOR_LEG_DISTANCE_KM = 0.1;
    private static final double CORRIDOR_SAMPLE_STEP_KM = 5.0;
    private static final int MAX_SAMPLES_PER_LEG = 64;
    private static final int MAX_ALL_PAIRS_STOP_COUNT = 12;

    public enum MapAvailability {
        AVAILABLE,
        DOWNLOADING,
        MISSING
    }

    @FunctionalInterface
    public interface CountryFinder {
        @Nullable
        String findCountry(double lat, double lon);
    }

    @FunctionalInterface
    public interface MapAvailabilityProvider {
        @NonNull
        MapAvailability getAvailability(@NonNull String countryId);
    }

    public record MissingMapsResult(
            @NonNull List<String> downloadableCountryIds,
            @NonNull List<String> downloadingCountryIds) {

        public MissingMapsResult {
            downloadableCountryIds = List.copyOf(Objects.requireNonNull(downloadableCountryIds, "downloadableCountryIds"));
            downloadingCountryIds = List.copyOf(Objects.requireNonNull(downloadingCountryIds, "downloadingCountryIds"));
        }

        @NonNull
        public static MissingMapsResult empty() {
            return new MissingMapsResult(List.of(), List.of());
        }

        public boolean isEmpty() {
            return downloadableCountryIds.isEmpty() && downloadingCountryIds.isEmpty();
        }

        public boolean hasDownloadableMaps() {
            return !downloadableCountryIds.isEmpty();
        }

        public boolean hasDownloadingMaps() {
            return !downloadingCountryIds.isEmpty();
        }

        @NonNull
        public List<String> allMissingCountryIds() {
            if (downloadingCountryIds.isEmpty()) {
                return downloadableCountryIds;
            }
            if (downloadableCountryIds.isEmpty()) {
                return downloadingCountryIds;
            }
            final List<String> all = new ArrayList<>(downloadableCountryIds.size() + downloadingCountryIds.size());
            all.addAll(downloadableCountryIds);
            all.addAll(downloadingCountryIds);
            return List.copyOf(all);
        }
    }

    private RouteMissingMapsResolver() {
    }

    @Nullable
    public static String findCountryIdForMapObject(@NonNull final MapObject mapObject) {
        Objects.requireNonNull(mapObject, "mapObject");
        if (!Map.isEngineCreated()) {
            return null;
        }
        return normalizeCountryId(MapManager.nativeFindCountry(mapObject.getLat(), mapObject.getLon()));
    }

    @NonNull
    public static MapAvailability getMapAvailability(@NonNull final String countryId) {
        Objects.requireNonNull(countryId, "countryId");
        if (!Map.isEngineCreated() || countryId.isEmpty()) {
            return MapAvailability.AVAILABLE;
        }
        return queryNativeAvailability(countryId);
    }

    @NonNull
    public static MissingMapsResult findMissingMaps(@Nullable final Route route,
                                                    @Nullable final List<List<LatLon>> legPolylines,
                                                    final boolean includeCorridor) {
        if (route == null || route.isEmpty() || !Map.isEngineCreated()) {
            return MissingMapsResult.empty();
        }
        return findMissingMaps(
                route,
                legPolylines != null ? legPolylines : List.of(),
                includeCorridor,
                MapManager::nativeFindCountry,
                RouteMissingMapsResolver::queryNativeAvailability);
    }

    @VisibleForTesting
    @NonNull
    static MissingMapsResult findMissingMaps(@NonNull final Route route,
                                             @NonNull final List<List<LatLon>> legPolylines,
                                             final boolean includeCorridor,
                                             @NonNull final CountryFinder countryFinder,
                                             @NonNull final MapAvailabilityProvider availabilityProvider) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(legPolylines, "legPolylines");
        Objects.requireNonNull(countryFinder, "countryFinder");
        Objects.requireNonNull(availabilityProvider, "availabilityProvider");

        final List<Stop> stops = route.stops();
        if (stops.isEmpty()) {
            return MissingMapsResult.empty();
        }

        final Set<String> stopCountryIds = new LinkedHashSet<>();
        for (final Stop stop : stops) {
            final MapObject mapObject = stop.mapObject();
            addNormalizedCountry(stopCountryIds, countryFinder.findCountry(mapObject.getLat(), mapObject.getLon()));
        }

        final MissingMapsResult stopResult = classifyCountryIds(stopCountryIds, availabilityProvider);
        if (!stopResult.isEmpty() || !includeCorridor || stops.size() < 2) {
            return stopResult;
        }

        final Set<String> corridorCountryIds = new LinkedHashSet<>();
        final boolean hasPerLegResults = legPolylines.size() >= stops.size() - 1;
        for (int i = 0; i < stops.size() - 1; i++) {
            if (hasPerLegResults) {
                final List<LatLon> leg = legPolylines.get(i);
                if (leg != null && leg.size() >= 2) {
                    continue;
                }
            }
            sampleSegmentCountries(
                    stops.get(i).mapObject(),
                    stops.get(i + 1).mapObject(),
                    countryFinder,
                    corridorCountryIds);
        }

        final MissingMapsResult consecutiveCorridorResult =
                classifyCountryIds(corridorCountryIds, availabilityProvider);
        if (!consecutiveCorridorResult.isEmpty() || hasPerLegResults || stops.size() > MAX_ALL_PAIRS_STOP_COUNT) {
            return consecutiveCorridorResult;
        }

        for (int i = 0; i < stops.size(); i++) {
            for (int j = i + 2; j < stops.size(); j++) {
                sampleSegmentCountries(
                        stops.get(i).mapObject(),
                        stops.get(j).mapObject(),
                        countryFinder,
                        corridorCountryIds);
            }
        }
        return classifyCountryIds(corridorCountryIds, availabilityProvider);
    }

    private static void sampleSegmentCountries(@NonNull final MapObject from,
                                               @NonNull final MapObject to,
                                               @NonNull final CountryFinder countryFinder,
                                               @NonNull final Set<String> outCountryIds) {
        final double lat1 = from.getLat();
        final double lon1 = from.getLon();
        final double lat2 = to.getLat();
        final double lon2 = to.getLon();
        final double distanceKm = haversineDistanceKm(lat1, lon1, lat2, lon2);
        if (distanceKm < MIN_CORRIDOR_LEG_DISTANCE_KM) {
            return;
        }
        final int segments = Math.min(
                MAX_SAMPLES_PER_LEG + 1,
                Math.max(2, (int) Math.ceil(distanceKm / CORRIDOR_SAMPLE_STEP_KM)));
        for (int k = 1; k < segments; k++) {
            final double fraction = (double) k / segments;
            final double sampleLat = lat1 + fraction * (lat2 - lat1);
            final double sampleLon = lon1 + fraction * (lon2 - lon1);
            addNormalizedCountry(outCountryIds, countryFinder.findCountry(sampleLat, sampleLon));
        }
    }

    @NonNull
    private static MissingMapsResult classifyCountryIds(@NonNull final Set<String> countryIds,
                                                        @NonNull final MapAvailabilityProvider availabilityProvider) {
        if (countryIds.isEmpty()) {
            return MissingMapsResult.empty();
        }
        final List<String> downloadable = new ArrayList<>();
        final List<String> downloading = new ArrayList<>();
        for (final String countryId : countryIds) {
            final MapAvailability availability = availabilityProvider.getAvailability(countryId);
            switch (availability) {
                case MISSING -> downloadable.add(countryId);
                case DOWNLOADING -> downloading.add(countryId);
                case AVAILABLE -> {
                    // Already present on device.
                }
            }
        }
        return new MissingMapsResult(downloadable, downloading);
    }

    @NonNull
    private static MapAvailability queryNativeAvailability(@NonNull final String countryId) {
        if (MapManager.nativeHasLatestVersion(countryId)) {
            return MapAvailability.AVAILABLE;
        }
        final CountryItem countryItem = CountryItem.fill(countryId);
        if (countryItem.present) {
            return MapAvailability.AVAILABLE;
        }
        final boolean alreadyDownloading = countryItem.status == CountryItem.STATUS_ENQUEUED
                || countryItem.status == CountryItem.STATUS_PROGRESS
                || countryItem.status == CountryItem.STATUS_APPLYING;
        return alreadyDownloading ? MapAvailability.DOWNLOADING : MapAvailability.MISSING;
    }

    private static void addNormalizedCountry(@NonNull final Set<String> target,
                                             @Nullable final String countryId) {
        final String normalized = normalizeCountryId(countryId);
        if (normalized != null) {
            target.add(normalized);
        }
    }

    @Nullable
    private static String normalizeCountryId(@Nullable final String countryId) {
        if (countryId == null) {
            return null;
        }
        final String trimmed = countryId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @VisibleForTesting
    static double haversineDistanceKm(final double lat1, final double lon1,
                                      final double lat2, final double lon2) {
        final double dLat = Math.toRadians(lat2 - lat1);
        final double dLon = Math.toRadians(lon2 - lon1);
        final double rLat1 = Math.toRadians(lat1);
        final double rLat2 = Math.toRadians(lat2);
        final double sinHalfLat = Math.sin(dLat / 2.0);
        final double sinHalfLon = Math.sin(dLon / 2.0);
        final double a = sinHalfLat * sinHalfLat
                + Math.cos(rLat1) * Math.cos(rLat2) * sinHalfLon * sinHalfLon;
        final double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        return EARTH_RADIUS_KM * c;
    }
}
