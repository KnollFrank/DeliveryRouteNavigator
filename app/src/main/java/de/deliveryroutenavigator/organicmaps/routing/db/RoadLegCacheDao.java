package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Dao
public interface RoadLegCacheDao {

    @Nullable
    @Query("SELECT * FROM road_leg_cache "
            + "WHERE from_lat_e6 = :fromLatE6 AND from_lon_e6 = :fromLonE6 "
            + "AND to_lat_e6 = :toLatE6 AND to_lon_e6 = :toLonE6 "
            + "AND router_type = :routerType LIMIT 1")
    RoadLegCacheEntity findLeg(long fromLatE6,
                               long fromLonE6,
                               long toLatE6,
                               long toLonE6,
                               @NonNull String routerType);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertLegs(@NonNull List<RoadLegCacheEntity> legs);

    @Query("UPDATE road_leg_cache SET last_used_at = :lastUsedAt "
            + "WHERE from_lat_e6 = :fromLatE6 AND from_lon_e6 = :fromLonE6 "
            + "AND to_lat_e6 = :toLatE6 AND to_lon_e6 = :toLonE6 "
            + "AND router_type = :routerType")
    void touchLeg(long fromLatE6,
                  long fromLonE6,
                  long toLatE6,
                  long toLonE6,
                  @NonNull String routerType,
                  long lastUsedAt);

    @Query("SELECT COUNT(*) FROM road_leg_cache")
    int countLegs();

    @Query("DELETE FROM road_leg_cache WHERE rowid IN ("
            + "SELECT rowid FROM road_leg_cache ORDER BY last_used_at ASC LIMIT :deleteCount)")
    void deleteOldestLegs(int deleteCount);

    @Query("DELETE FROM road_leg_cache")
    void clearAllLegs();

    @Nullable
    @Query("SELECT * FROM road_leg_cache_meta WHERE id = " + RoadLegCacheMetaEntity.SINGLETON_ID + " LIMIT 1")
    RoadLegCacheMetaEntity getMeta();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveMeta(@NonNull RoadLegCacheMetaEntity meta);

    @NonNull
    @Transaction
    default Map<RoadLegKey, RoadLegCacheEntity> findLegsAndTouch(
            @NonNull final Collection<RoadLegKey> keys,
            final long nowMillis) {
        final Map<RoadLegKey, RoadLegCacheEntity> found = new HashMap<>(keys.size());
        for (final RoadLegKey key : keys) {
            if (found.containsKey(key)) {
                continue;
            }
            final RoadLegCacheEntity entity = findLeg(
                    key.fromLatE6(),
                    key.fromLonE6(),
                    key.toLatE6(),
                    key.toLonE6(),
                    key.routerType());
            if (entity != null) {
                if (nowMillis > entity.lastUsedAt) {
                    touchLeg(
                            key.fromLatE6(),
                            key.fromLonE6(),
                            key.toLatE6(),
                            key.toLonE6(),
                            key.routerType(),
                            nowMillis);
                    entity.lastUsedAt = nowMillis;
                }
                found.put(key, entity);
            }
        }
        return found;
    }

    @Transaction
    default void upsertPreservingPolylines(@NonNull final List<RoadLegCacheEntity> incoming,
                                           final int maxEntries) {
        if (incoming.isEmpty()) {
            return;
        }
        final List<RoadLegCacheEntity> merged = new ArrayList<>(incoming.size());
        for (final RoadLegCacheEntity entity : incoming) {
            byte[] polylineBlob = entity.polylineBlob;
            if (polylineBlob == null) {
                final RoadLegCacheEntity existing = findLeg(
                        entity.fromLatE6,
                        entity.fromLonE6,
                        entity.toLatE6,
                        entity.toLonE6,
                        entity.routerType);
                if (existing != null && existing.polylineBlob != null) {
                    polylineBlob = existing.polylineBlob;
                }
            }
            merged.add(new RoadLegCacheEntity(
                    entity.fromLatE6,
                    entity.fromLonE6,
                    entity.toLatE6,
                    entity.toLonE6,
                    entity.routerType,
                    entity.distanceMeters,
                    entity.durationSeconds,
                    polylineBlob,
                    entity.lastUsedAt));
        }
        upsertLegs(merged);
        if (maxEntries > 0) {
            final int count = countLegs();
            if (count > maxEntries) {
                deleteOldestLegs(count - maxEntries);
            }
        }
    }

    /**
     * Compares {@code currentFingerprint} against the stored MWM fingerprint.
     * Clears the leg cache whenever the fingerprint changed (or was never recorded while rows exist).
     *
     * @return {@code true} if the cache was invalidated because the MWM state changed.
     */
    @Transaction
    default boolean syncMwmFingerprint(@NonNull final String currentFingerprint,
                                       final long nowMillis) {
        final RoadLegCacheMetaEntity meta = getMeta();
        if (meta == null) {
            final boolean hadEntries = countLegs() > 0;
            if (hadEntries) {
                clearAllLegs();
            }
            saveMeta(new RoadLegCacheMetaEntity(
                    RoadLegCacheMetaEntity.SINGLETON_ID,
                    currentFingerprint,
                    nowMillis));
            return hadEntries;
        }
        if (!currentFingerprint.equals(meta.mwmFingerprint)) {
            clearAllLegs();
            saveMeta(new RoadLegCacheMetaEntity(
                    RoadLegCacheMetaEntity.SINGLETON_ID,
                    currentFingerprint,
                    nowMillis));
            return true;
        }
        return false;
    }

    @Transaction
    default void clearCacheAndResetMeta(@NonNull final String newFingerprint, final long nowMillis) {
        clearAllLegs();
        saveMeta(new RoadLegCacheMetaEntity(
                RoadLegCacheMetaEntity.SINGLETON_ID,
                newFingerprint,
                nowMillis));
    }
}
