package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.annotation.NonNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.routing.RoadLegsResult;
import app.organicmaps.sdk.routing.RoadPathResult;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheStore;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegKey;

public class RoadPathCalculatorTest {

    private static final LatLon A = new LatLon(48.50, 9.00);
    private static final LatLon B = new LatLon(48.51, 9.01);
    private static final LatLon C = new LatLon(48.52, 9.02);
    private static final LatLon D = new LatLon(48.53, 9.03);

    @Test
    public void cachesLegsAndOnlyRoutesNewLegWhenStopAppended() {
        final InMemoryLegCache cache = new InMemoryLegCache();
        final List<Integer> batchSizes = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = (froms, tos, includePolylines, listener, cancelChecker) -> {
            assertTrue(includePolylines);
            batchSizes.add(froms.length);
            final double[] dists = new double[froms.length];
            final double[] durs = new double[froms.length];
            final List<List<LatLon>> polys = new ArrayList<>(froms.length);
            for (int i = 0; i < froms.length; i++) {
                dists[i] = 1000.0;
                durs[i] = 60.0;
                polys.add(List.of(froms[i], tos[i]));
            }
            return new RoadLegsResult(dists, durs, polys, true);
        };

        // 1) Initial calculation for A -> B -> C: routes 2 legs
        final RoadPathResult first = RoadPathCalculator.calculate(List.of(A, B, C), cache, fakeRouter, () -> false);
        assertNotNull(first);
        assertTrue(first.isComplete);
        assertEquals(2000.0, first.totalDistanceMeters, 1e-6);
        assertEquals(2, first.legPolylines.size());
        assertEquals(List.of(2), batchSizes);

        // 2) Same route again: 0 SDK calls
        final RoadPathResult second = RoadPathCalculator.calculate(List.of(A, B, C), cache, fakeRouter, () -> false);
        assertNotNull(second);
        assertTrue(second.isComplete);
        assertEquals(2000.0, second.totalDistanceMeters, 1e-6);
        assertEquals(List.of(2), batchSizes);

        // 3) Append stop D: only C -> D is routed (1 leg)
        final RoadPathResult extended =
                RoadPathCalculator.calculate(List.of(A, B, C, D), cache, fakeRouter, () -> false);
        assertNotNull(extended);
        assertTrue(extended.isComplete);
        assertEquals(3000.0, extended.totalDistanceMeters, 1e-6);
        assertEquals(3, extended.legPolylines.size());
        assertEquals(List.of(2, 1), batchSizes);
    }

    @Test
    public void upgradesDistanceOnlyCacheEntriesWithPolylines() {
        final InMemoryLegCache cache = new InMemoryLegCache();
        // Pre-seed A -> B without polyline (as written by RouteOptimizer)
        cache.putLegs(
                cache.getCacheEpoch(),
                List.of(new RoadLegCacheRepository.RoadLegWrite(
                        RoadLegKey.of(A, B, RoadLegKey.ROUTER_VEHICLE), 500.0, 30.0, null)));

        final AtomicInteger routerCalls = new AtomicInteger();
        final RoadLegBatchRouter fakeRouter = (froms, tos, includePolylines, listener, cancelChecker) -> {
            routerCalls.incrementAndGet();
            return new RoadLegsResult(
                    new double[] {500.0},
                    new double[] {30.0},
                    List.of(List.of(froms[0], tos[0])),
                    true);
        };

        final RoadPathResult first = RoadPathCalculator.calculate(List.of(A, B), cache, fakeRouter, () -> false);
        assertNotNull(first);
        assertTrue(first.isComplete);
        assertEquals(1, routerCalls.get());
        assertEquals(2, first.legPolylines.get(0).size());

        // Subsequent call hits upgraded polyline cache
        final RoadPathResult second = RoadPathCalculator.calculate(List.of(A, B), cache, fakeRouter, () -> false);
        assertNotNull(second);
        assertTrue(second.isComplete);
        assertEquals(1, routerCalls.get());
    }

    @Test
    public void partialFailure_cachesPrefixAndReturnsPartialPolylinesForMissingMaps() {
        final InMemoryLegCache cache = new InMemoryLegCache();
        final RoadLegBatchRouter failingOnSecondLeg = (froms, tos, includePolylines, listener, cancelChecker) ->
                new RoadLegsResult(
                        new double[] {750.0},
                        new double[] {45.0},
                        List.of(List.of(froms[0], tos[0])),
                        false);

        final RoadPathResult partial =
                RoadPathCalculator.calculate(List.of(A, B, C), cache, failingOnSecondLeg, () -> false);
        assertNotNull(partial);
        assertFalse(partial.isComplete);
        assertEquals(2, partial.legPolylines.size());
        assertEquals(2, partial.legPolylines.get(0).size());
        assertTrue(partial.legPolylines.get(1).isEmpty());

        // First leg A -> B is already cached
        final Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> cached =
                cache.findLegs(List.of(RoadLegKey.of(A, B, RoadLegKey.ROUTER_VEHICLE)));
        assertEquals(1, cached.size());
    }

    @Test
    public void skipsStaleWriteWhenMwmEpochChangesDuringCalculation() {
        final InMemoryLegCache cache = new InMemoryLegCache();
        final RoadLegBatchRouter invalidatingRouter = (froms, tos, includePolylines, listener, cancelChecker) -> {
            cache.invalidate();
            return new RoadLegsResult(
                    new double[] {999.0},
                    new double[] {50.0},
                    List.of(List.of(froms[0], tos[0])),
                    true);
        };

        final RoadPathResult result =
                RoadPathCalculator.calculate(List.of(A, B), cache, invalidatingRouter, () -> false);
        assertNotNull(result);
        assertTrue(result.isComplete);
        assertTrue(cache.findLegs(List.of(RoadLegKey.of(A, B, RoadLegKey.ROUTER_VEHICLE))).isEmpty());
    }

    @Test
    public void calculateDetailed_returnsLegDistancesDurationsAndTotalDrivingTimeIncludingSamePointAndCache() {
        final InMemoryLegCache cache = new InMemoryLegCache();
        final RoadLegBatchRouter router = (froms, tos, includePolylines, listener, cancelChecker) -> {
            final double[] dists = new double[froms.length];
            final double[] durs = new double[froms.length];
            final List<List<LatLon>> polys = new ArrayList<>(froms.length);
            for (int i = 0; i < froms.length; i++) {
                dists[i] = 1000.0 * (i + 1);
                durs[i] = 90.0 * (i + 1);
                polys.add(List.of(froms[i], tos[i]));
            }
            return new RoadLegsResult(dists, durs, polys, true);
        };

        // Route A -> A (trivial 0s/0m) -> B (1000m / 90s) -> C (2000m / 180s)
        final RoadPathCalculator.CalculatedRoadPath first =
                RoadPathCalculator.calculateDetailed(List.of(A, A, B, C), cache, router, () -> false);
        assertNotNull(first);
        assertTrue(first.isComplete());
        assertEquals(3000.0, first.totalDistanceMeters(), 1e-6);
        assertEquals(270.0, first.totalDrivingDurationSeconds(), 1e-6);
        assertEquals(List.of(0.0, 1000.0, 2000.0), first.legDistancesMeters());
        assertEquals(List.of(0.0, 90.0, 180.0), first.legDurationsSeconds());

        // Second call served entirely from cache with identical leg durations
        final RoadLegBatchRouter failIfCalled = (froms, tos, includePolylines, listener, cancelChecker) -> {
            throw new AssertionError("Should be served from cache");
        };
        final RoadPathCalculator.CalculatedRoadPath cached =
                RoadPathCalculator.calculateDetailed(List.of(A, A, B, C), cache, failIfCalled, () -> false);
        assertNotNull(cached);
        assertTrue(cached.isComplete());
        assertEquals(270.0, cached.totalDrivingDurationSeconds(), 1e-6);
        assertEquals(List.of(0.0, 90.0, 180.0), cached.legDurationsSeconds());
    }

    static final class InMemoryLegCache implements RoadLegCacheStore {
        private final AtomicLong epoch = new AtomicLong(1L);
        private final Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> map = new HashMap<>();

        void invalidate() {
            epoch.incrementAndGet();
            map.clear();
        }

        @Override
        public long getCacheEpoch() {
            return epoch.get();
        }

        @NonNull
        @Override
        public Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> findLegs(
                @NonNull final Collection<RoadLegKey> keys) {
            final Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> result = new HashMap<>();
            for (final RoadLegKey key : keys) {
                final RoadLegCacheRepository.CachedRoadLeg leg = map.get(key);
                if (leg != null) {
                    result.put(key, leg);
                }
            }
            return result;
        }

        @Override
        public void putLegs(final long expectedEpoch,
                            @NonNull final List<RoadLegCacheRepository.RoadLegWrite> writes) {
            if (epoch.get() != expectedEpoch) {
                return;
            }
            for (final RoadLegCacheRepository.RoadLegWrite write : writes) {
                final RoadLegCacheRepository.CachedRoadLeg existing = map.get(write.key());
                final List<LatLon> polyline = write.polyline() != null
                        ? write.polyline()
                        : (existing != null ? existing.polyline() : null);
                map.put(
                        write.key(),
                        new RoadLegCacheRepository.CachedRoadLeg(
                                write.distanceMeters(), write.durationSeconds(), polyline));
            }
        }
    }
}
