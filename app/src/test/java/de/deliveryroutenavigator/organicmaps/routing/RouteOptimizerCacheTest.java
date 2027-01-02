package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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

    @Test
    public void requiredMatrixEntries_withCompletedStops_excludesCompletedAndMapsIndices() {
        final Stop start = stop("Start", 48.00, 9.00);
        final Stop p1 = stop("P1", 48.01, 9.00);
        final Stop delivered = stop("D", 48.02, 9.00, DeliveryStatus.DELIVERED);
        final Stop notDelivered = stop("ND", 48.03, 9.00, DeliveryStatus.NOT_DELIVERED);
        final Stop p2 = stop("P2", 48.04, 9.00);
        final Stop end = stop("End", 48.05, 9.00);
        final Stop gps = stop("GPS", 48.035, 9.00);

        // Indices in route.stops(): 0=Start, 1=P1, 2=D, 3=ND, 4=P2, 5=End
        // Sub-problem has 4 nodes: anchor + P1(1) + P2(4) + End(5), fixed start & end
        // Required entries: (anchor->1), (anchor->4), (anchor->5), (1->4), (1->5), (4->1), (4->5) = 7
        final Route route = new Route(start, List.of(p1, delivered, notDelivered, p2), end);

        final List<RouteOptimizer.DistanceMatrixEntry> withGps =
                RouteOptimizer.requiredMatrixEntries(route, gps);
        assertEquals(7, withGps.size());
        assertEquals(
                new RouteOptimizer.DistanceMatrixEntry(RouteOptimizer.CURRENT_LOCATION_STOP_INDEX, 1),
                withGps.get(0));
        assertTrue(withGps.stream().noneMatch(e -> e.fromStopIndex() == 0 || e.toStopIndex() == 0));
        assertTrue(withGps.stream().noneMatch(e -> e.fromStopIndex() == 2 || e.toStopIndex() == 2));
        assertTrue(withGps.stream().noneMatch(e -> e.fromStopIndex() == 3 || e.toStopIndex() == 3));

        // Without GPS, anchor falls back to last completed stop ND (route index 3)
        final List<RouteOptimizer.DistanceMatrixEntry> withoutGps =
                RouteOptimizer.requiredMatrixEntries(route, null);
        assertEquals(7, withoutGps.size());
        assertEquals(new RouteOptimizer.DistanceMatrixEntry(3, 1), withoutGps.get(0));
        assertTrue(withoutGps.stream().noneMatch(e -> e.fromStopIndex() == 2 || e.toStopIndex() == 2));
    }

    @Test
    public void optimizeByRoadDistance_withCompletedStopsAndGpsAnchor_ordersPendingFromGpsAndMovesCompletedFirst() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        final Stop start = stop("Start", 48.00, 9.00);
        final Stop pSouth = stop("South", 48.01, 9.00);
        final Stop delivered = stop("Delivered", 48.005, 9.00, DeliveryStatus.DELIVERED);
        final Stop pNorth = stop("North", 48.05, 9.00);
        final Stop notDelivered = stop("NotDelivered", 48.008, 9.00, DeliveryStatus.NOT_DELIVERED);
        final Stop pMid = stop("Mid", 48.03, 9.00);
        // GPS is near North (48.052), whereas Start/Delivered/NotDelivered are all near 48.00!
        // From GPS (48.052) with open end: North(48.05) -> Mid(48.03) -> South(48.01)
        // (From NotDelivered (48.008) it would have been South -> Mid -> North!)
        final Stop gpsAnchor = stop("GPS", 48.052, 9.00);

        final Route route = new Route(start, List.of(pSouth, delivered, pNorth, notDelivered, pMid), null);
        final List<RouteOptimizer.DistanceMatrixEntry> observedProgressEntries = new ArrayList<>();
        final RouteOptimizer.OptimizationProgressListener progressSpy =
                new RouteOptimizer.OptimizationProgressListener() {
                    @Override
                    public void onDistanceMatrixProgress(final int completedEntries,
                                                         final int totalEntries,
                                                         final RouteOptimizer.DistanceMatrixEntry currentEntry) {
                        if (currentEntry != null) {
                            observedProgressEntries.add(currentEntry);
                        }
                    }

                    @Override
                    public void onRouteOptimizationProgress(final int progressPercentage) {
                    }
                };

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, gpsAnchor, cache, fakeRouter, progressSpy, () -> false);

        assertTrue(optimizedOpt.isPresent());
        assertEquals(
                List.of("Start", "Delivered", "NotDelivered", "North", "Mid", "South"),
                titlesOf(optimizedOpt.get()));
        // Sub-problem has 4 nodes (GPS + 3 pending) with fixed start & open end -> 4*3 - 3 = 9 legs
        assertEquals(List.of(9), routedPairCounts);
        assertTrue(
                observedProgressEntries.stream()
                        .anyMatch(e -> e.fromStopIndex() == RouteOptimizer.CURRENT_LOCATION_STOP_INDEX));
    }

    @Test
    public void optimizeByRoadDistance_whenGpsAnchorRoutingFails_fallsBackToLastCompletedStop() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final Stop start = stop("Start", 48.00, 9.00);
        final Stop delivered = stop("Delivered", 48.01, 9.00, DeliveryStatus.DELIVERED);
        final Stop notDelivered = stop("NotDelivered", 48.02, 9.00, DeliveryStatus.NOT_DELIVERED);
        final Stop pFar = stop("Far", 48.06, 9.00);
        final Stop pNear = stop("Near", 48.03, 9.00);
        // Unroutable GPS point at lat 52.00
        final Stop badGps = stop("GPS", 52.00, 13.00);

        final Route route = new Route(start, List.of(pFar, delivered, notDelivered, pNear), null);
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter failOnGpsRouter = (froms, tos, includePolylines, listener, cancelChecker) -> {
            routedPairCounts.add(froms.length);
            for (final app.organicmaps.sdk.location.LatLon from : froms) {
                if (Math.abs(from.lat() - 52.00) < 0.001) {
                    return new RoadLegsResult(new double[0], new double[0], List.of(), false);
                }
            }
            final double[] dists = new double[froms.length];
            final double[] durs = new double[froms.length];
            for (int i = 0; i < froms.length; i++) {
                dists[i] = Math.abs(froms[i].lat() - tos[i].lat()) * 100_000.0;
                durs[i] = dists[i] / 10.0;
            }
            return new RoadLegsResult(dists, durs, List.of(), true);
        };

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, badGps, cache, failOnGpsRouter, NO_OP_LISTENER, () -> false);

        assertTrue(optimizedOpt.isPresent());
        // Fell back to NotDelivered (48.02): Near (48.03) -> Far (48.06)
        assertEquals(
                List.of("Start", "Delivered", "NotDelivered", "Near", "Far"),
                titlesOf(optimizedOpt.get()));
        // First call failed on GPS (4 pairs), second call succeeded from NotDelivered (4 pairs)
        assertEquals(List.of(4, 4), routedPairCounts);
    }

    @Test
    public void optimizeByRoadDistance_withCompletedStopsAndSinglePending_skipsRouterAndMovesCompletedFirst() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        final Stop pending = stop("Pending", 48.01, 9.00);
        final Stop delivered = stop("Delivered", 48.02, 9.00, DeliveryStatus.DELIVERED);
        final Stop notDelivered = stop("NotDelivered", 48.03, 9.00, DeliveryStatus.NOT_DELIVERED);
        final Route route = new Route(null, List.of(pending, delivered, notDelivered), null);

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, stop("GPS", 48.05, 9.00), cache, fakeRouter, NO_OP_LISTENER, () -> false);

        assertTrue(optimizedOpt.isPresent());
        assertEquals(List.of("Delivered", "NotDelivered", "Pending"), titlesOf(optimizedOpt.get()));
        assertTrue(routedPairCounts.isEmpty());
    }

    @Test
    public void optimizeByRoadDistance_freshRouteWithMyPositionStart_refreshesStartAndKeepsMyPositionEndUnchanged() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        // Old Start and End both at depot (48.00). Driver moved north to 48.052 before starting.
        // Open-end or round-trip check:
        // From refreshed start (48.052) -> North(48.05) -> Mid(48.03) -> South(48.01) -> End(48.00):
        // 0.002 + 0.02 + 0.02 + 0.01 = 0.052
        // Whereas from old start (48.00) -> South(48.01) -> Mid(48.03) -> North(48.05) -> End(48.00) = 0.10
        final Stop myPosStart = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "My position", "StartSub", 48.00, 9.00));
        final Stop myPosEnd = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "My position", "EndSub", 48.00, 9.00));
        final Stop south = stop("South", 48.01, 9.00);
        final Stop mid = stop("Mid", 48.03, 9.00);
        final Stop north = stop("North", 48.05, 9.00);
        final Stop gpsAnchor = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "Aktueller Standort", "", 48.052, 9.005));

        final Route route = new Route(myPosStart, List.of(south, mid, north), myPosEnd);

        final List<RouteOptimizer.DistanceMatrixEntry> entries =
                RouteOptimizer.requiredMatrixEntries(route, gpsAnchor);
        assertEquals(new RouteOptimizer.DistanceMatrixEntry(0, 1), entries.get(0));
        assertTrue(entries.stream().noneMatch(e -> e.fromStopIndex() == RouteOptimizer.CURRENT_LOCATION_STOP_INDEX));

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, gpsAnchor, cache, fakeRouter, NO_OP_LISTENER, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(List.of("My position", "North", "Mid", "South", "My position"), titlesOf(optimized));

        // Start was updated to new GPS coordinates while keeping MY_POSITION metadata
        assertNotNull(optimized.start());
        assertTrue(optimized.start().mapObject().isMyPosition());
        assertEquals("My position", optimized.start().mapObject().getTitle());
        assertEquals("StartSub", optimized.start().mapObject().getSubtitle());
        assertEquals(48.052, optimized.start().mapObject().getLat(), 1e-6);
        assertEquals(9.005, optimized.start().mapObject().getLon(), 1e-6);

        // End ("My position" depot) was NOT overwritten!
        assertNotNull(optimized.end());
        assertEquals(myPosEnd, optimized.end());
        assertEquals(48.00, optimized.end().mapObject().getLat(), 1e-6);
        assertEquals(9.00, optimized.end().mapObject().getLon(), 1e-6);
    }

    @Test
    public void optimizeByRoadDistance_freshRouteWithMyPositionStart_fallsBackToOriginalStartWhenGpsRoutingFails() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final Stop myPosStart = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "My position", "", 48.00, 9.00));
        final Stop far = stop("Far", 48.05, 9.00);
        final Stop near = stop("Near", 48.01, 9.00);
        final Stop badGps = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "Aktueller Standort", "", 52.00, 13.00));

        final Route route = new Route(myPosStart, List.of(far, near), null);
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter failOnGpsRouter = (froms, tos, includePolylines, listener, cancelChecker) -> {
            routedPairCounts.add(froms.length);
            for (final app.organicmaps.sdk.location.LatLon from : froms) {
                if (Math.abs(from.lat() - 52.00) < 0.001) {
                    return new RoadLegsResult(new double[0], new double[0], List.of(), false);
                }
            }
            final double[] dists = new double[froms.length];
            final double[] durs = new double[froms.length];
            for (int i = 0; i < froms.length; i++) {
                dists[i] = Math.abs(froms[i].lat() - tos[i].lat()) * 100_000.0;
                durs[i] = dists[i] / 10.0;
            }
            return new RoadLegsResult(dists, durs, List.of(), true);
        };

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, badGps, cache, failOnGpsRouter, NO_OP_LISTENER, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(List.of("My position", "Near", "Far"), titlesOf(optimized));
        assertEquals(myPosStart, optimized.start());
        assertEquals(48.00, optimized.start().mapObject().getLat(), 1e-6);
        assertEquals(List.of(4, 4), routedPairCounts);
    }

    @Test
    public void optimizeByRoadDistance_withCompletedStopsAndMyPositionStart_preservesOriginalStartCoordinates() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        final Stop myPosStart = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "My position", "", 48.00, 9.00));
        final Stop delivered = stop("Delivered", 48.01, 9.00, DeliveryStatus.DELIVERED);
        final Stop south = stop("South", 48.02, 9.00);
        final Stop north = stop("North", 48.05, 9.00);
        final Stop gpsAnchor = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "Aktueller Standort", "", 48.052, 9.00));

        final Route route = new Route(myPosStart, List.of(delivered, south, north), null);

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, gpsAnchor, cache, fakeRouter, NO_OP_LISTENER, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        // Remaining stops ordered from GPS (48.052): North -> South
        assertEquals(List.of("My position", "Delivered", "North", "South"), titlesOf(optimized));
        // Historical start coordinates MUST remain unchanged!
        assertEquals(myPosStart, optimized.start());
        assertEquals(48.00, optimized.start().mapObject().getLat(), 1e-6);
    }

    @Test
    public void optimizeByRoadDistance_freshRouteWithFixedAddressStart_ignoresGpsAnchor() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        final Stop fixedStart = stop("Depot", 48.00, 9.00);
        final Stop south = stop("South", 48.01, 9.00);
        final Stop north = stop("North", 48.05, 9.00);
        final Stop gpsAnchor = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "Aktueller Standort", "", 48.052, 9.00));

        final Route route = new Route(fixedStart, List.of(north, south), null);

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeByRoadDistance(
                        route, gpsAnchor, cache, fakeRouter, NO_OP_LISTENER, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        // Sorted from Depot (48.00), NOT from GPS (48.052)
        assertEquals(List.of("Depot", "South", "North"), titlesOf(optimized));
        assertEquals(fixedStart, optimized.start());
    }

    @Test
    public void optimizeByRoadDistance_usesCachedDurationsForTimeWindowOptimization() {
        final RoadPathCalculatorTest.InMemoryLegCache cache = new RoadPathCalculatorTest.InMemoryLegCache();
        final List<Integer> routedPairCounts = new ArrayList<>();
        // 1dLineRouter: distance = deltaLat * 100_000 m, duration = dist / 10 s (10 m/s):
        // Depot(48.00) -> Near(48.05): 5000m, 500s (~8.3 min)
        // Depot(48.00) -> Far(48.20): 20000m, 2000s (~33.3 min)
        // Near(48.05) -> Far(48.20): 15000m, 1500s (25 min)
        final RoadLegBatchRouter fakeRouter = create1dLineRouter(routedPairCounts);

        final Stop depot = stop("Depot", 48.00, 9.00);
        final Stop near = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Near", "", 48.05, 9.00),
                DeliveryStatus.PENDING,
                StopOrder.AUTO,
                8 * 60 + 40,
                10 * 60,
                120);
        final Stop far = new Stop(
                MapObject.createMapObject(MapObject.SEARCH, "Far", "", 48.20, 9.00),
                DeliveryStatus.PENDING,
                StopOrder.AUTO,
                null,
                8 * 60 + 40,
                120);

        final Route route = new Route(depot, List.of(near, far), null, 8 * 60);
        final RouteOptimizer.OptimizationOptions options =
                new RouteOptimizer.OptimizationOptions(120, 8 * 3600);

        // First call populates cache and orders Far (deadline 08:40) before Near (window 08:40-10:00)
        final Optional<Route> first = RouteOptimizer.optimizeByRoadDistance(
                route, null, cache, fakeRouter, options, NO_OP_LISTENER, () -> false);
        assertTrue(first.isPresent());
        assertEquals(List.of("Depot", "Far", "Near"), titlesOf(first.orElseThrow()));
        assertEquals(List.of(4), routedPairCounts);

        // Second call hits cache (0 router calls) and still respects cached durations & time windows!
        final Optional<Route> second = RouteOptimizer.optimizeByRoadDistance(
                route, null, cache, fakeRouter, options, NO_OP_LISTENER, () -> false);
        assertTrue(second.isPresent());
        assertEquals(List.of("Depot", "Far", "Near"), titlesOf(second.orElseThrow()));
        assertEquals(List.of(4), routedPairCounts);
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
        return stop(title, lat, lon, DeliveryStatus.PENDING);
    }

    private static Stop stop(final String title,
                             final double lat,
                             final double lon,
                             final DeliveryStatus status) {
        return new Stop(MapObject.createMapObject(MapObject.SEARCH, title, "", lat, lon), status);
    }

    private static List<String> titlesOf(final Route route) {
        final List<String> titles = new ArrayList<>(route.size());
        for (final Stop stop : route.stops()) {
            titles.add(stop.mapObject().getTitle());
        }
        return titles;
    }
}
