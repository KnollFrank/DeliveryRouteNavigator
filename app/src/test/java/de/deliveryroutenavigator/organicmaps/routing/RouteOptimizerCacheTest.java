package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.routing.RoadLegsResult;

public class RouteOptimizerCacheTest {

    private static final RouteOptimizer.OptimizationProgressListener NO_OP_LISTENER =
            new RouteOptimizer.OptimizationProgressListener() {
                @Override
                public void onDistanceMatrixProgress(final int completedEntries,
                                                     final int totalEntries,
                                                     final RouteOptimizer.DistanceMatrixEntry currentEntry) {
                }

                @Override
                public void onRouteOptimizationProgress(final int progressPercentage) {
                }
            };

    @Test
    public void requiredMatrixEntries_prunesUnreachableStartAndEndEdges() {
        // 5 stops, no fixed start/end: 5 * 4 = 20
        assertEquals(20, RouteOptimizer.requiredMatrixEntries(5, false, false).size());

        // Fixed start only: skips (x -> 0) -> 20 - 4 = 16
        final List<RouteOptimizer.DistanceMatrixEntry> fixedStart =
                RouteOptimizer.requiredMatrixEntries(5, true, false);
        assertEquals(16, fixedStart.size());
        assertTrue(fixedStart.stream().noneMatch(e -> e.toStopIndex() == 0));

        // Fixed start and end: skips (x -> 0) and (4 -> x) -> 20 - 4 - 4 + 1 (overlap 4->0) = 13
        final List<RouteOptimizer.DistanceMatrixEntry> fixedBoth =
                RouteOptimizer.requiredMatrixEntries(5, true, true);
        assertEquals(13, fixedBoth.size());
        assertTrue(fixedBoth.stream().noneMatch(e -> e.toStopIndex() == 0));
        assertTrue(fixedBoth.stream().noneMatch(e -> e.fromStopIndex() == 4));
    }

    @Test
    public void addingNewStop_reusesCachedMatrixAndOnlyCalculatesNewEntries() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        final Stop start = stop("Start", 48.00, 9.00);
        final Stop stopA = stop("A", 48.03, 9.00);
        final Stop stopB = stop("B", 48.01, 9.00);
        final Stop stopC = stop("C", 48.02, 9.00);

        // Route 1: Start + A + B (3 stops, fixed start, open end) -> required pairs:
        // (0->1), (0->2), (1->2), (2->1) = 4 pairs
        final Route route1 = new Route(start, List.of(stopA, stopB), null);
        final Optional<Route> opt1 =
                RouteOptimizer.optimizeByRoadDistance(route1, cache, fakeRouter, NO_OP_LISTENER, () -> false);
        assertTrue(opt1.isPresent());
        assertEquals(List.of("Start", "B", "A"), titlesOf(opt1.get()));
        assertEquals(List.of(4), routedPairCounts);

        // Re-optimizing same route: 0 pairs routed!
        final Optional<Route> opt1Repeat =
                RouteOptimizer.optimizeByRoadDistance(route1, cache, fakeRouter, NO_OP_LISTENER, () -> false);
        assertTrue(opt1Repeat.isPresent());
        assertEquals(List.of(4), routedPairCounts);

        // Add stop C -> 4 stops, fixed start, open end:
        // Total required = 4*3 - 3 = 9 pairs. 4 are already cached, so ONLY 5 new pairs are routed:
        // (0->C), (A->C), (B->C), (C->A), (C->B)
        final Route route2 = new Route(start, List.of(stopA, stopB, stopC), null);
        final Optional<Route> opt2 =
                RouteOptimizer.optimizeByRoadDistance(route2, cache, fakeRouter, NO_OP_LISTENER, () -> false);
        assertTrue(opt2.isPresent());
        assertEquals(List.of("Start", "B", "C", "A"), titlesOf(opt2.get()));
        assertEquals(List.of(4, 5), routedPairCounts);

        // After MWM invalidation, all 9 required pairs are recalculated
        cache.invalidate();
        final Optional<Route> opt3 =
                RouteOptimizer.optimizeByRoadDistance(route2, cache, fakeRouter, NO_OP_LISTENER, () -> false);
        assertTrue(opt3.isPresent());
        assertEquals(List.of(4, 5, 9), routedPairCounts);
    }

    @Test
    public void canceledMidMatrix_persistsCompletedPrefixForNextAttempt() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final Stop start = stop("Start", 48.00, 9.00);
        final Stop stopA = stop("A", 48.03, 9.00);
        final Stop stopB = stop("B", 48.01, 9.00);
        final Route route = new Route(start, List.of(stopA, stopB), null); // 4 required pairs

        final AtomicBoolean canceled = new AtomicBoolean(false);
        final RoadLegBatchRouter cancelAfterTwo = (froms, tos, includePolylines, listener, cancelChecker) -> {
            assertFalse(includePolylines);
            final double[] dists = new double[] {
                    Math.abs(froms[0].lat() - tos[0].lat()) * 100_000.0,
                    Math.abs(froms[1].lat() - tos[1].lat()) * 100_000.0
            };
            final double[] durs = new double[] {10.0, 10.0};
            canceled.set(true);
            return new RoadLegsResult(dists, durs, List.of(), false);
        };

        final Optional<Route> aborted =
                RouteOptimizer.optimizeByRoadDistance(route, cache, cancelAfterTwo, NO_OP_LISTENER, canceled::get);
        assertFalse(aborted.isPresent());

        // Retry with normal router: only the remaining 2 pairs are routed!
        final AtomicInteger secondCallPairCount = new AtomicInteger();
        final List<Integer> counts = new ArrayList<>();
        final RoadLegBatchRouter normalRouter = create1dLineRouter(counts);
        final Optional<Route> completed =
                RouteOptimizer.optimizeByRoadDistance(route, cache, normalRouter, NO_OP_LISTENER, () -> false);
        assertTrue(completed.isPresent());
        assertEquals(List.of(2), counts);
        secondCallPairCount.set(counts.get(0));
        assertEquals(2, secondCallPairCount.get());
    }

    private static RoadLegBatchRouter create1dLineRouter(final List<Integer> routedPairCounts) {
        return (froms, tos, includePolylines, listener, cancelChecker) -> {
            assertFalse(includePolylines);
            routedPairCounts.add(froms.length);
            final double[] dists = new double[froms.length];
            final double[] durs = new double[froms.length];
            for (int i = 0; i < froms.length; i++) {
                if (cancelChecker != null && cancelChecker.isCanceled()) {
                    return new RoadLegsResult(
                            java.util.Arrays.copyOf(dists, i),
                            java.util.Arrays.copyOf(durs, i),
                            List.of(),
                            false);
                }
                dists[i] = Math.abs(froms[i].lat() - tos[i].lat()) * 100_000.0;
                durs[i] = dists[i] / 10.0;
                if (listener != null) {
                    listener.onProgress(i + 1, froms.length);
                }
            }
            return new RoadLegsResult(dists, durs, List.of(), true);
        };
    }

    private static Stop stop(final String title, final double lat, final double lon) {
        return new Stop(MapObject.createMapObject(MapObject.SEARCH, title, "", lat, lon));
    }

    private static List<String> titlesOf(final Route route) {
        final List<String> titles = new ArrayList<>(route.size());
        for (final Stop stop : route.stops()) {
            titles.add(stop.mapObject().getTitle());
        }
        return titles;
    }
}
