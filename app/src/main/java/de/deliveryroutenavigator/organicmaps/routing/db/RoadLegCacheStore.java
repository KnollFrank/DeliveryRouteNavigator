package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Synchronous persistence abstraction for directed road legs ({@code from -> to}).
 * All methods are intended to be called from background threads.
 */
public interface RoadLegCacheStore {

    long getCacheEpoch();

    @NonNull
    Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> findLegs(@NonNull Collection<RoadLegKey> keys);

    void putLegs(long expectedEpoch, @NonNull List<RoadLegCacheRepository.RoadLegWrite> writes);
}
