package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.routing.RoadLegsResult;
import app.organicmaps.sdk.routing.RoadPathResult;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheStore;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegKey;

/**
 * Computes the total road distance and per-leg polylines along an ordered stop sequence while
 * reusing and populating the persistent Room {@link RoadLegCacheStore}.
 * Only legs missing from the cache (or lacking a cached polyline) are routed via the SDK.
 */
public final class RoadPathCalculator {

    private record MissingLegSpec(@NonNull RoadLegKey key, @NonNull LatLon from, @NonNull LatLon to) {
    }

    private RoadPathCalculator() {
    }

    @Nullable
    public static RoadPathResult calculate(@NonNull final List<LatLon> coordinates,
                                           @Nullable final RoadLegCacheStore cacheStore,
                                           @NonNull final BooleanSupplier isCanceled) {
        return calculate(
                coordinates,
                cacheStore,
                Framework::calculateRoadLegs,
                isCanceled);
    }

    @VisibleForTesting
    @Nullable
    static RoadPathResult calculate(@NonNull final List<LatLon> coordinates,
                                    @Nullable final RoadLegCacheStore cacheStore,
                                    @NonNull final RoadLegBatchRouter batchRouter,
                                    @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(coordinates, "coordinates");
        Objects.requireNonNull(batchRouter, "batchRouter");
        Objects.requireNonNull(isCanceled, "isCanceled");

        final int stopCount = coordinates.size();
        if (stopCount < 2) {
            return new RoadPathResult(0.0, List.of(), true);
        }
        if (isCanceled.getAsBoolean()) {
            return null;
        }

        final int legCount = stopCount - 1;
        final List<RoadLegKey> legKeys = new ArrayList<>(legCount);
        final List<RoadLegKey> lookupKeys = new ArrayList<>(legCount);
        for (int i = 0; i < legCount; i++) {
            final RoadLegKey key =
                    RoadLegKey.of(coordinates.get(i), coordinates.get(i + 1), RoadLegKey.ROUTER_VEHICLE);
            legKeys.add(key);
            if (!key.isSameQuantizedPoint()) {
                lookupKeys.add(key);
            }
        }

        final long cacheEpoch = cacheStore != null ? cacheStore.getCacheEpoch() : 0L;
        final Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> resolvedLegs =
                cacheStore != null
                        ? new HashMap<>(cacheStore.findLegs(lookupKeys))
                        : new HashMap<>();

        final LinkedHashMap<RoadLegKey, MissingLegSpec> missingUnique = new LinkedHashMap<>();
        for (int i = 0; i < legCount; i++) {
            final RoadLegKey key = legKeys.get(i);
            if (key.isSameQuantizedPoint()) {
                continue;
            }
            final RoadLegCacheRepository.CachedRoadLeg cached = resolvedLegs.get(key);
            if (cached == null || !cached.hasPolyline()) {
                missingUnique.putIfAbsent(
                        key,
                        new MissingLegSpec(key, coordinates.get(i), coordinates.get(i + 1)));
            }
        }

        boolean allLegsComplete = true;
        if (!missingUnique.isEmpty()) {
            final List<MissingLegSpec> missingList = new ArrayList<>(missingUnique.values());
            final int missingCount = missingList.size();
            final LatLon[] froms = new LatLon[missingCount];
            final LatLon[] tos = new LatLon[missingCount];
            for (int i = 0; i < missingCount; i++) {
                final MissingLegSpec spec = missingList.get(i);
                froms[i] = spec.from();
                tos[i] = spec.to();
            }

            final RoadLegsResult batchResult =
                    batchRouter.calculateRoadLegs(froms, tos, true, null, isCanceled::getAsBoolean);
            if (batchResult == null) {
                return null;
            }

            final int calculatedCount = Math.min(missingCount, batchResult.size());
            final List<RoadLegCacheRepository.RoadLegWrite> writes = new ArrayList<>(calculatedCount);
            for (int i = 0; i < calculatedCount; i++) {
                final double distanceMeters = batchResult.distancesMeters[i];
                final double durationSeconds =
                        i < batchResult.durationsSeconds.length ? batchResult.durationsSeconds[i] : 0.0;
                final List<LatLon> polyline =
                        i < batchResult.legPolylines.size() ? batchResult.legPolylines.get(i) : List.of();
                if (!Double.isFinite(distanceMeters) || distanceMeters < 0.0) {
                    allLegsComplete = false;
                    continue;
                }
                final RoadLegKey key = missingList.get(i).key();
                resolvedLegs.put(
                        key,
                        new RoadLegCacheRepository.CachedRoadLeg(distanceMeters, durationSeconds, polyline));
                writes.add(
                        new RoadLegCacheRepository.RoadLegWrite(
                                key, distanceMeters, durationSeconds, polyline));
            }
            if (cacheStore != null && !writes.isEmpty()) {
                cacheStore.putLegs(cacheEpoch, writes);
            }
            if (!batchResult.isComplete || calculatedCount < missingCount) {
                allLegsComplete = false;
            }
        }

        double totalDistanceMeters = 0.0;
        final List<List<LatLon>> legPolylines = new ArrayList<>(legCount);
        for (int i = 0; i < legCount; i++) {
            final RoadLegKey key = legKeys.get(i);
            if (key.isSameQuantizedPoint()) {
                legPolylines.add(List.of());
                continue;
            }
            final RoadLegCacheRepository.CachedRoadLeg leg = resolvedLegs.get(key);
            if (leg != null && leg.hasPolyline()) {
                totalDistanceMeters += leg.distanceMeters();
                legPolylines.add(leg.polyline());
            } else {
                allLegsComplete = false;
                legPolylines.add(List.of());
            }
        }

        return new RoadPathResult(allLegsComplete ? totalDistanceMeters : 0.0, legPolylines, allLegsComplete);
    }
}
