package de.deliveryroutenavigator.organicmaps.routing.db;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import app.organicmaps.sdk.downloader.CountryItem;
import app.organicmaps.sdk.downloader.MapManager;
import app.organicmaps.sdk.location.LatLon;

/**
 * Persistent Room-backed cache for directed road legs ({@code from -> to}) shared between
 * route distance/polyline rendering and distance matrix route optimization.
 * <p>
 * Automatically invalidates all cached legs whenever local {@code .mwm} map files change.
 */
public class RoadLegCacheRepository implements RoadLegCacheStore {

    public static final int MAX_CACHE_ENTRIES = 25_000;

    private static final String TAG = RoadLegCacheRepository.class.getSimpleName();

    public record CachedRoadLeg(
            double distanceMeters,
            double durationSeconds,
            @Nullable List<LatLon> polyline) {

        public boolean hasPolyline() {
            return polyline != null;
        }
    }

    public record RoadLegWrite(
            @NonNull RoadLegKey key,
            double distanceMeters,
            double durationSeconds,
            @Nullable List<LatLon> polyline) {
    }

    private final RoadLegCacheDao dao;
    private final int maxEntries;
    private final Object cacheLock = new Object();
    private final AtomicLong cacheEpoch = new AtomicLong(0L);
    private final AtomicBoolean observerInstalled = new AtomicBoolean(false);
    private final ExecutorService syncExecutor = Executors.newSingleThreadExecutor();
    private final Set<Runnable> invalidationListeners = new CopyOnWriteArraySet<>();

    public RoadLegCacheRepository(@NonNull final RouteDatabase database) {
        this(Objects.requireNonNull(database, "database").roadLegCacheDao(), MAX_CACHE_ENTRIES);
    }

    @VisibleForTesting
    public RoadLegCacheRepository(@NonNull final RoadLegCacheDao dao, final int maxEntries) {
        this.dao = Objects.requireNonNull(dao, "dao");
        this.maxEntries = maxEntries;
    }

    public long getCacheEpoch() {
        return cacheEpoch.get();
    }

    public void addInvalidationListener(@NonNull final Runnable listener) {
        invalidationListeners.add(Objects.requireNonNull(listener, "listener"));
    }

    public void removeInvalidationListener(@NonNull final Runnable listener) {
        invalidationListeners.remove(Objects.requireNonNull(listener, "listener"));
    }

    /**
     * Installs a process-wide {@link MapManager.StorageCallback} once OrganicMaps is initialized so
     * that map downloads, updates, and deletions immediately trigger a fingerprint check and cache
     * invalidation.
     */
    public void installLiveMapChangeObserver() {
        if (!observerInstalled.compareAndSet(false, true)) {
            return;
        }
        MapManager.nativeSubscribe(new MapManager.StorageCallback() {
            @Override
            public void onStatusChanged(final List<MapManager.StorageCallbackData> data) {
                if (data == null) {
                    return;
                }
                for (final MapManager.StorageCallbackData item : data) {
                    if (item != null
                            && item.isLeafNode
                            && (item.newStatus == CountryItem.STATUS_DONE
                                    || item.newStatus == CountryItem.STATUS_DOWNLOADABLE)) {
                        syncWithActiveSdkAsync();
                        return;
                    }
                }
            }

            @Override
            public void onProgress(final String countryId, final MapManager.Progress progress) {
                // No-op; invalidate only once a map change completes.
            }
        });
    }

    public void syncWithActiveSdkAsync() {
        final File writableDir = MwmFingerprintCalculator.resolveActiveWritableDir();
        syncExecutor.execute(() -> syncWithMwmFiles(writableDir));
    }

    /**
     * Synchronizes the cache against the current {@code .mwm} files in {@code writableDir}.
     * Must be called off the main thread.
     *
     * @return {@code true} if the cache was invalidated due to changed {@code .mwm} files.
     */
    public boolean syncWithMwmFiles(@Nullable final File writableDir) {
        final String fingerprint = MwmFingerprintCalculator.compute(writableDir);
        final boolean invalidated;
        synchronized (cacheLock) {
            invalidated = dao.syncMwmFingerprint(fingerprint, System.currentTimeMillis());
            if (invalidated) {
                cacheEpoch.incrementAndGet();
            }
        }
        if (invalidated) {
            Log.i(TAG, "Cleared road leg cache after .mwm map files changed (fingerprint=" + fingerprint + ")");
            notifyInvalidated();
        }
        return invalidated;
    }

    /**
     * Looks up cached directed legs synchronously and updates their LRU timestamps.
     * Must be called off the main thread.
     */
    @NonNull
    public Map<RoadLegKey, CachedRoadLeg> findLegs(@NonNull final Collection<RoadLegKey> keys) {
        Objects.requireNonNull(keys, "keys");
        if (keys.isEmpty()) {
            return Map.of();
        }
        final Map<RoadLegKey, RoadLegCacheEntity> entities;
        synchronized (cacheLock) {
            entities = dao.findLegsAndTouch(keys, System.currentTimeMillis());
        }
        final Map<RoadLegKey, CachedRoadLeg> result = new HashMap<>(entities.size());
        for (final Map.Entry<RoadLegKey, RoadLegCacheEntity> entry : entities.entrySet()) {
            final RoadLegCacheEntity entity = entry.getValue();
            if (!Double.isFinite(entity.distanceMeters) || entity.distanceMeters < 0.0) {
                continue;
            }
            final double durationSeconds =
                    Double.isFinite(entity.durationSeconds) && entity.durationSeconds >= 0.0
                            ? entity.durationSeconds
                            : 0.0;
            final List<LatLon> polyline = PolylineBlobCodec.decode(entity.polylineBlob);
            result.put(
                    entry.getKey(),
                    new CachedRoadLeg(entity.distanceMeters, durationSeconds, polyline));
        }
        return result;
    }

    /**
     * Stores newly calculated directed legs if no MWM invalidation occurred since {@code expectedEpoch}.
     * Existing cached polylines are preserved if a write omits the polyline ({@code polyline == null}).
     * Must be called off the main thread.
     */
    public void putLegs(final long expectedEpoch, @NonNull final List<RoadLegWrite> writes) {
        Objects.requireNonNull(writes, "writes");
        if (writes.isEmpty()) {
            return;
        }
        final long nowMillis = System.currentTimeMillis();
        final List<RoadLegCacheEntity> entities = new ArrayList<>(writes.size());
        for (final RoadLegWrite write : writes) {
            if (!Double.isFinite(write.distanceMeters()) || write.distanceMeters() < 0.0) {
                continue;
            }
            final double durationSeconds =
                    Double.isFinite(write.durationSeconds()) && write.durationSeconds() >= 0.0
                            ? write.durationSeconds()
                            : 0.0;
            final byte[] polylineBlob = PolylineBlobCodec.encode(write.polyline());
            entities.add(new RoadLegCacheEntity(
                    write.key(),
                    write.distanceMeters(),
                    durationSeconds,
                    polylineBlob,
                    nowMillis));
        }
        if (entities.isEmpty()) {
            return;
        }
        synchronized (cacheLock) {
            if (cacheEpoch.get() != expectedEpoch) {
                Log.d(TAG, "Skipping stale road leg cache write because MWM epoch changed");
                return;
            }
            dao.upsertPreservingPolylines(entities, maxEntries);
        }
    }

    private void notifyInvalidated() {
        for (final Runnable listener : invalidationListeners) {
            listener.run();
        }
    }
}
