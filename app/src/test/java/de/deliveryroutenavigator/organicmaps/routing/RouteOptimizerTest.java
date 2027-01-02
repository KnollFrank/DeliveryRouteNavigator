package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class RouteOptimizerTest {

    @Test
    public void optimizeStopOrder_anyDestination_findsShortestOpenPath() {
        // Points on a 1D line: 0 -> 0m, 1 -> 300m, 2 -> 100m, 3 -> 200m
        // Optimal open path starting at 0 is 0 -> 2 (100m) -> 3 (200m) -> 1 (300m) = 300m
        final double[] positions = {0.0, 300.0, 100.0, 200.0};
        final double[][] matrix = symmetricLineMatrix(positions);

        final List<Integer> order = RouteOptimizer.optimizeStopOrder(matrix, false);

        assertEquals(List.of(0, 2, 3, 1), order);
    }

    @Test
    public void optimizeStopOrder_fixedDestination_keepsStartAndEndFixed() {
        // 0: 0m, 1: 200m, 2: 100m, 3: 300m (fixed destination)
        // Optimal path 0 -> 2 -> 1 -> 3
        final double[] positions = {0.0, 200.0, 100.0, 300.0};
        final double[][] matrix = symmetricLineMatrix(positions);

        final List<Integer> order = RouteOptimizer.optimizeStopOrder(matrix, true);

        assertEquals(List.of(0, 2, 1, 3), order);
    }

    @Test
    public void optimizeStopOrder_asymmetricRoadMatrix_respectsDirection() {
        // Asymmetric distances:
        // 0 -> 2 -> 1 costs 10 + 10 = 20
        // 0 -> 1 -> 2 costs 100 + 100 = 200
        final double[][] matrix = {
                {0.0, 100.0, 10.0},
                {10.0, 0.0, 100.0},
                {100.0, 10.0, 0.0}
        };

        final List<Integer> order = RouteOptimizer.optimizeStopOrder(matrix, false);

        assertEquals(List.of(0, 2, 1), order);
    }

    @Test
    public void optimizeStopOrder_manyStops_findsOptimalOrder() {
        // 0: 0m, 1: 500m, 2: 200m, 3: 600m, 4: 100m, 5: 400m, 6: 300m
        // Optimal open path: 0 -> 4 -> 2 -> 6 -> 5 -> 1 -> 3
        final double[] positions = {0.0, 500.0, 200.0, 600.0, 100.0, 400.0, 300.0};
        final double[][] matrix = symmetricLineMatrix(positions);

        final List<Integer> order = RouteOptimizer.optimizeStopOrder(matrix, false);

        assertEquals(List.of(0, 4, 2, 6, 5, 1, 3), order);
    }

    @Test
    public void optimizeStopOrder_noFixedStartWithFixedEnd_preservesEndAndMinimizesDistance() {
        // 0: 200m, 1: 100m, 2: 300m (fixed end)
        // Optimal path ending at 2: 1 (100m) -> 0 (200m) -> 2 (300m) = 200m
        // Alternative: 0 (200m) -> 1 (100m) -> 2 (300m) = 300m
        final double[] positions = {200.0, 100.0, 300.0};
        final double[][] matrix = symmetricLineMatrix(positions);

        final List<Integer> order =
                RouteOptimizer.optimizeStopOrder(matrix, false, true, p -> {
                }, () -> false);

        assertEquals(List.of(1, 0, 2), order);
    }

    @Test
    public void optimizeStopOrder_noFixedStartAndOpenEnd_findsShortestOpenPath() {
        // Asymmetric distances where only 2 -> 0 -> 1 costs 20:
        final double[][] matrix = {
                {0.0, 10.0, 100.0},
                {100.0, 0.0, 100.0},
                {10.0, 100.0, 0.0}
        };

        final List<Integer> order =
                RouteOptimizer.optimizeStopOrder(matrix, false, false, p -> {
                }, () -> false);

        assertEquals(List.of(2, 0, 1), order);
    }

    @Test
    public void optimizeRouteWithMatrix_withoutEnd_sortsOpenEndedAndKeepsEndNull() {
        final Stop start = createStop("Start");
        final Stop stopFar = createStop("Far");
        final Stop stopNear = createStop("Near");
        final Stop stopMid = createStop("Mid");
        final Route route = new Route(start, List.of(stopFar, stopNear, stopMid), null);
        final double[][] matrix = symmetricLineMatrix(new double[]{0.0, 300.0, 100.0, 200.0});

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, matrix, p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(start, optimized.start());
        assertNull(optimized.end());
        assertEquals(List.of(stopNear, stopMid, stopFar), optimized.deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_withEnd_preservesStartAndEndWhileSortingStops() {
        final Stop start = createStop("Start");
        final Stop stop2 = createStop("Stop 2");
        final Stop stop1 = createStop("Stop 1");
        final Stop end = createStop("End");
        final Route route = new Route(start, List.of(stop2, stop1), end);
        // start=0m, stop2=200m, stop1=100m, end=300m -> optimal: start -> stop1 -> stop2 -> end
        // Even if end were closer to start than stop2, end MUST stay at the end:
        // start=0m, stop2=300m, stop1=200m, end=50m -> 0->1(200)->2(300)->3(50) = 550m vs 0->2(300)->1(200)->3(50) = 550m
        // Use clear asymmetric-cost case: start=0m, stop2=200m, stop1=100m, end=120m
        // 0 -> stop2(200) -> stop1(100) -> end(120) = 200 + 100 + 20 = 320m
        // 0 -> stop1(100) -> stop2(200) -> end(120) = 100 + 100 + 80 = 280m
        final double[][] matrix = symmetricLineMatrix(new double[]{0.0, 200.0, 100.0, 120.0});

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, matrix, p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(start, optimized.start());
        assertEquals(end, optimized.end());
        assertEquals(List.of(stop1, stop2), optimized.deliveryStops());
    }

    @Test
    public void canOptimize_checksAllStartAndEndCombinations() {
        final Stop s = createStop("Start");
        final Stop a = createStop("A");
        final Stop b = createStop("B");
        final Stop c = createStop("C");
        final Stop e = createStop("End");

        assertFalse(RouteOptimizer.canOptimize(Route.empty()));
        assertFalse(RouteOptimizer.canOptimize(new Route(s, List.of(a), null)));
        assertFalse(RouteOptimizer.canOptimize(new Route(s, List.of(a), e)));
        assertFalse(RouteOptimizer.canOptimize(new Route(s, List.of(), e)));
        assertFalse(RouteOptimizer.canOptimize(new Route(null, List.of(a, b), null)));

        assertTrue(RouteOptimizer.canOptimize(new Route(s, List.of(a, b), null)));
        assertTrue(RouteOptimizer.canOptimize(new Route(s, List.of(a, b), e)));
        assertTrue(RouteOptimizer.canOptimize(new Route(null, List.of(a, b), e)));
        assertTrue(RouteOptimizer.canOptimize(new Route(null, List.of(a, b, c), null)));
    }

    @Test
    public void optimizeStopOrder_reportsStrictlyIncreasingProgressUpTo100() {
        final double[] positions = {0.0, 300.0, 100.0, 200.0};
        final double[][] matrix = symmetricLineMatrix(positions);
        final List<Integer> reportedProgress = new ArrayList<>();

        final List<Integer> order =
                RouteOptimizer.optimizeStopOrder(matrix, false, reportedProgress::add, () -> false);

        assertEquals(List.of(0, 2, 3, 1), order);
        assertFalse(reportedProgress.isEmpty());
        assertEquals(Integer.valueOf(100), reportedProgress.get(reportedProgress.size() - 1));
        for (int i = 1; i < reportedProgress.size(); i++) {
            assertTrue(reportedProgress.get(i) > reportedProgress.get(i - 1));
        }
    }

    @Test
    public void optimizeStopOrder_whenCanceledDuringIterations_returnsEmpty() {
        final double[] positions = {0.0, 500.0, 200.0, 600.0, 100.0, 400.0, 300.0};
        final double[][] matrix = symmetricLineMatrix(positions);
        final AtomicBoolean canceled = new AtomicBoolean(false);

        final List<Integer> order =
                RouteOptimizer.optimizeStopOrder(
                        matrix,
                        false,
                        progress -> {
                            if (progress >= 5) {
                                canceled.set(true);
                            }
                        },
                        canceled::get);

        assertTrue(order.isEmpty());
    }

    @Test
    public void optimizeStopOrder_fewerThanThreeStops_returnsUnchangedOrder() {
        final double[][] twoStops = {
                {0.0, 50.0},
                {50.0, 0.0}
        };

        assertEquals(List.of(0, 1), RouteOptimizer.optimizeStopOrder(twoStops, false));
        assertEquals(List.of(0), RouteOptimizer.optimizeStopOrder(new double[][]{{0.0}}, false));
        assertEquals(List.of(), RouteOptimizer.optimizeStopOrder(new double[0][0], false));
    }

    @Test
    public void calculateProgressPercentage_scalesAndClampsCorrectly() {
        assertEquals(100, RouteOptimizer.calculateProgressPercentage(0, 0));
        assertEquals(0, RouteOptimizer.calculateProgressPercentage(0, 90));
        assertEquals(1, RouteOptimizer.calculateProgressPercentage(1, 90));
        assertEquals(50, RouteOptimizer.calculateProgressPercentage(45, 90));
        assertEquals(100, RouteOptimizer.calculateProgressPercentage(90, 90));
        assertEquals(100, RouteOptimizer.calculateProgressPercentage(120, 90));
        assertEquals(0, RouteOptimizer.calculateProgressPercentage(-5, 90));
    }

    @Test
    public void activeMatrixEntryForCompletedCount_mapsAllOffDiagonalPairsInRowMajorOrder() {
        final List<RouteOptimizer.DistanceMatrixEntry> expected = List.of(
                new RouteOptimizer.DistanceMatrixEntry(0, 1),
                new RouteOptimizer.DistanceMatrixEntry(0, 2),
                new RouteOptimizer.DistanceMatrixEntry(0, 3),
                new RouteOptimizer.DistanceMatrixEntry(1, 0),
                new RouteOptimizer.DistanceMatrixEntry(1, 2),
                new RouteOptimizer.DistanceMatrixEntry(1, 3),
                new RouteOptimizer.DistanceMatrixEntry(2, 0),
                new RouteOptimizer.DistanceMatrixEntry(2, 1),
                new RouteOptimizer.DistanceMatrixEntry(2, 3),
                new RouteOptimizer.DistanceMatrixEntry(3, 0),
                new RouteOptimizer.DistanceMatrixEntry(3, 1),
                new RouteOptimizer.DistanceMatrixEntry(3, 2));

        for (int completed = 0; completed < expected.size(); completed++) {
            assertEquals(
                    expected.get(completed),
                    RouteOptimizer.activeMatrixEntryForCompletedCount(4, completed));
        }
    }

    @Test
    public void activeMatrixEntryForCompletedCount_returnsNullWhenOutOfBoundsOrTooFewStops() {
        assertNull(RouteOptimizer.activeMatrixEntryForCompletedCount(0, 0));
        assertNull(RouteOptimizer.activeMatrixEntryForCompletedCount(1, 0));
        assertNull(RouteOptimizer.activeMatrixEntryForCompletedCount(4, -1));
        assertNull(RouteOptimizer.activeMatrixEntryForCompletedCount(4, 12));
        assertNull(RouteOptimizer.activeMatrixEntryForCompletedCount(4, 99));
    }

    @Test
    public void canOptimize_withCompletedStops_handlesOutOfOrderAndRemainingPendingCounts() {
        final Stop start = createStop("Start");
        final Stop delivered = createStop("Delivered", DeliveryStatus.DELIVERED);
        final Stop notDelivered = createStop("NotDelivered", DeliveryStatus.NOT_DELIVERED);
        final Stop pending1 = createStop("Pending1", DeliveryStatus.PENDING);
        final Stop pending2 = createStop("Pending2", DeliveryStatus.PENDING);
        final Stop end = createStop("End");

        // All completed -> nothing to sort
        final Route allCompleted = new Route(start, List.of(delivered, notDelivered), end);
        assertFalse(RouteOptimizer.canOptimize(allCompleted));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(allCompleted));
        assertFalse(RouteOptimizer.needsCurrentLocationAnchor(allCompleted));

        // Completed already at front with only 1 pending stop -> nothing to sort
        final Route alreadyPartitionedSinglePending = new Route(start, List.of(delivered, notDelivered, pending1), end);
        assertFalse(RouteOptimizer.canOptimize(alreadyPartitionedSinglePending));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(alreadyPartitionedSinglePending));
        assertFalse(RouteOptimizer.needsCurrentLocationAnchor(alreadyPartitionedSinglePending));

        // Single pending stop before completed stop -> can optimize (move completed to front), no road routing needed
        final Route outOfOrderDelivered = new Route(null, List.of(pending1, delivered), null);
        assertTrue(RouteOptimizer.canOptimize(outOfOrderDelivered));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(outOfOrderDelivered));
        assertFalse(RouteOptimizer.needsCurrentLocationAnchor(outOfOrderDelivered));

        final Route outOfOrderNotDelivered = new Route(start, List.of(pending1, notDelivered), end);
        assertTrue(RouteOptimizer.canOptimize(outOfOrderNotDelivered));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(outOfOrderNotDelivered));
        assertFalse(RouteOptimizer.needsCurrentLocationAnchor(outOfOrderNotDelivered));

        // Completed + 2 pending stops (even without start/end) -> can optimize and needs GPS anchor
        final Route completedWithTwoPending = new Route(null, List.of(delivered, pending1, pending2), null);
        assertTrue(RouteOptimizer.canOptimize(completedWithTwoPending));
        assertTrue(RouteOptimizer.needsRoadDistanceOptimization(completedWithTwoPending));
        assertTrue(RouteOptimizer.needsCurrentLocationAnchor(completedWithTwoPending));

        // Fresh route without completed stops -> does not request GPS anchor
        final Route freshRoute = new Route(start, List.of(pending1, pending2), end);
        assertTrue(RouteOptimizer.canOptimize(freshRoute));
        assertTrue(RouteOptimizer.needsRoadDistanceOptimization(freshRoute));
        assertFalse(RouteOptimizer.needsCurrentLocationAnchor(freshRoute));
    }

    @Test
    public void reorderCompletedStopsFirst_movesDeliveredAndNotDeliveredToFrontPreservingOrder() {
        final Stop start = createStop("Start");
        final Stop pending1 = createStop("P1", DeliveryStatus.PENDING);
        final Stop delivered = createStop("D1", DeliveryStatus.DELIVERED);
        final Stop pending2 = createStop("P2", DeliveryStatus.PENDING);
        final Stop notDelivered = createStop("ND1", DeliveryStatus.NOT_DELIVERED);
        final Stop end = createStop("End");

        final Route route = new Route(start, List.of(pending1, delivered, pending2, notDelivered), end);
        final Route reordered = RouteOptimizer.reorderCompletedStopsFirst(route);

        assertEquals(start, reordered.start());
        assertEquals(end, reordered.end());
        assertEquals(List.of(delivered, notDelivered, pending1, pending2), reordered.deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_withCompletedStops_movesThemToFrontAndOptimizesPendingFromLastCompleted() {
        final Stop start = createStop("Start");
        final Stop pFar = createStop("PendingFar", DeliveryStatus.PENDING);
        final Stop delivered = createStop("Delivered", DeliveryStatus.DELIVERED);
        final Stop pNear = createStop("PendingNear", DeliveryStatus.PENDING);
        final Stop notDelivered = createStop("NotDelivered", DeliveryStatus.NOT_DELIVERED);
        final Stop pMid = createStop("PendingMid", DeliveryStatus.PENDING);
        final Stop end = createStop("End");

        // Route indices: 0=Start(0m), 1=pFar(500m), 2=delivered(50m), 3=pNear(220m),
        // 4=notDelivered(200m, last completed anchor), 5=pMid(350m), 6=End(600m)
        // Optimal pending order from notDelivered(200m) to End(600m):
        // pNear(220m) -> pMid(350m) -> pFar(500m) -> End(600m)
        final Route route = new Route(start, List.of(pFar, delivered, pNear, notDelivered, pMid), end);
        final double[][] matrix = symmetricLineMatrix(new double[]{0.0, 500.0, 50.0, 220.0, 200.0, 350.0, 600.0});

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, matrix, p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(start, optimized.start());
        assertEquals(end, optimized.end());
        assertEquals(List.of(delivered, notDelivered, pNear, pMid, pFar), optimized.deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_onlyOutOfOrderCompletedStops_movesCompletedToFront() {
        final Stop start = createStop("Start");
        final Stop pending = createStop("Pending", DeliveryStatus.PENDING);
        final Stop delivered = createStop("Delivered", DeliveryStatus.DELIVERED);
        final Stop notDelivered = createStop("NotDelivered", DeliveryStatus.NOT_DELIVERED);
        final Route route = new Route(start, List.of(pending, delivered, notDelivered), null);

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, new double[0][0], p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(start, optimized.start());
        assertEquals(List.of(delivered, notDelivered, pending), optimized.deliveryStops());
    }

    @Test
    public void shouldRefreshMyPositionStart_onlyWhenFreshRouteHasMyPositionStartAndNeedsOptimization() {
        final Stop myPosStart = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "My position", "", 48.477, 8.934));
        final Stop myPosEnd = new Stop(
                MapObject.createMapObject(MapObject.MY_POSITION, "My position", "", 48.477, 8.934));
        final Stop fixedStart = createStop("Start");
        final Stop pending1 = createStop("Pending1", DeliveryStatus.PENDING);
        final Stop pending2 = createStop("Pending2", DeliveryStatus.PENDING);
        final Stop delivered = createStop("Delivered", DeliveryStatus.DELIVERED);

        // Fresh route with My Position start and >= 2 pending stops -> should refresh
        assertTrue(RouteOptimizer.shouldRefreshMyPositionStart(
                new Route(myPosStart, List.of(pending1, pending2), null)));
        assertTrue(RouteOptimizer.shouldRefreshMyPositionStart(
                new Route(myPosStart, List.of(pending1, pending2), myPosEnd)));

        // Single pending stop -> not optimizable, should not refresh
        assertFalse(RouteOptimizer.shouldRefreshMyPositionStart(
                new Route(myPosStart, List.of(pending1), null)));

        // Non-My-Position start -> should not refresh
        assertFalse(RouteOptimizer.shouldRefreshMyPositionStart(
                new Route(fixedStart, List.of(pending1, pending2), myPosEnd)));

        // No start (even if end is My Position) -> should not refresh
        assertFalse(RouteOptimizer.shouldRefreshMyPositionStart(
                new Route(null, List.of(pending1, pending2), myPosEnd)));

        // Already has completed stops -> uses currentLocationAnchor instead, must not overwrite start
        assertFalse(RouteOptimizer.shouldRefreshMyPositionStart(
                new Route(myPosStart, List.of(delivered, pending1, pending2), null)));
    }

    @Test
    public void optimizeRouteWithMatrix_respectsFirstAutoLastStopOrdersEvenWhenLonger() {
        final Stop start = createStop("Start");
        final Stop stopNearLast = createStop("NearLast", DeliveryStatus.PENDING, StopOrder.LAST);
        final Stop stopMidAuto = createStop("MidAuto", DeliveryStatus.PENDING, StopOrder.AUTO);
        final Stop stopFarFirst = createStop("FarFirst", DeliveryStatus.PENDING, StopOrder.FIRST);
        final Stop end = createStop("End");

        // Unconstrained shortest order would be NearLast (100m) -> MidAuto (200m) -> FarFirst (500m),
        // but StopOrder MUST enforce FarFirst -> MidAuto -> NearLast.
        final Route route = new Route(start, List.of(stopNearLast, stopMidAuto, stopFarFirst), end);
        final double[][] matrix = symmetricLineMatrix(new double[]{0.0, 100.0, 200.0, 500.0, 600.0});

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, matrix, p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(start, optimized.start());
        assertEquals(end, optimized.end());
        assertEquals(List.of(stopFarFirst, stopMidAuto, stopNearLast), optimized.deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_multipleStopsPerOrderTier_optimizesDistanceWithinEachTier() {
        final Stop start = createStop("Start");
        final Stop firstFar = createStop("FirstFar", DeliveryStatus.PENDING, StopOrder.FIRST);
        final Stop firstNear = createStop("FirstNear", DeliveryStatus.PENDING, StopOrder.FIRST);
        final Stop autoFar = createStop("AutoFar", DeliveryStatus.PENDING, StopOrder.AUTO);
        final Stop autoNear = createStop("AutoNear", DeliveryStatus.PENDING, StopOrder.AUTO);
        final Stop lastFar = createStop("LastFar", DeliveryStatus.PENDING, StopOrder.LAST);
        final Stop lastNear = createStop("LastNear", DeliveryStatus.PENDING, StopOrder.LAST);
        final Stop end = createStop("End");

        // Even though lastNear (50m) is right next to start (0m) and firstFar (500m) is far away,
        // FIRST stops must come first, AUTO stops in the middle, LAST stops at the end,
        // with each tier ordered optimally by distance.
        // Positions: Start=0, firstFar=200, firstNear=100, autoFar=400, autoNear=300, lastFar=600, lastNear=500, End=700
        final Route route = new Route(
                start,
                List.of(lastFar, autoFar, firstFar, lastNear, firstNear, autoNear),
                end);
        final double[][] matrix =
                symmetricLineMatrix(new double[]{0.0, 600.0, 400.0, 200.0, 500.0, 100.0, 300.0, 700.0});

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, matrix, p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(
                List.of(firstNear, firstFar, autoNear, autoFar, lastNear, lastFar),
                optimized.deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_completedLastStopStaysAtFrontWhilePendingRespectsStopOrder() {
        final Stop start = createStop("Start");
        final Stop deliveredLast = createStop("DeliveredLast", DeliveryStatus.DELIVERED, StopOrder.LAST);
        final Stop pendingLast = createStop("PendingLast", DeliveryStatus.PENDING, StopOrder.LAST);
        final Stop pendingFirst = createStop("PendingFirst", DeliveryStatus.PENDING, StopOrder.FIRST);
        final Stop pendingAuto = createStop("PendingAuto", DeliveryStatus.PENDING, StopOrder.AUTO);

        final Route route = new Route(
                start,
                List.of(pendingLast, deliveredLast, pendingAuto, pendingFirst),
                null);
        final double[][] matrix = symmetricLineMatrix(new double[]{0.0, 100.0, 50.0, 200.0, 400.0});

        final Optional<Route> optimizedOpt =
                RouteOptimizer.optimizeRouteWithMatrix(route, matrix, p -> {
                }, () -> false);

        assertTrue(optimizedOpt.isPresent());
        assertEquals(
                List.of(deliveredLast, pendingFirst, pendingAuto, pendingLast),
                optimizedOpt.orElseThrow().deliveryStops());
    }

    @Test
    public void canOptimizeAndReorderWithoutRoadDistance_handlesTwoPendingStopsWithStopOrder() {
        final Stop stopAuto = createStop("Auto", DeliveryStatus.PENDING, StopOrder.AUTO);
        final Stop stopFirst = createStop("First", DeliveryStatus.PENDING, StopOrder.FIRST);
        final Stop stopLast = createStop("Last", DeliveryStatus.PENDING, StopOrder.LAST);

        final Route alreadyOrdered = new Route(null, List.of(stopFirst, stopAuto), null);
        assertFalse(RouteOptimizer.canOptimize(alreadyOrdered));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(alreadyOrdered));

        final Route outOfOrderFirst = new Route(null, List.of(stopAuto, stopFirst), null);
        assertTrue(RouteOptimizer.canOptimize(outOfOrderFirst));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(outOfOrderFirst));
        assertEquals(
                List.of(stopFirst, stopAuto),
                RouteOptimizer.reorderWithoutRoadDistance(outOfOrderFirst).deliveryStops());

        final Route outOfOrderLast = new Route(null, List.of(stopLast, stopAuto), null);
        assertTrue(RouteOptimizer.canOptimize(outOfOrderLast));
        assertFalse(RouteOptimizer.needsRoadDistanceOptimization(outOfOrderLast));
        assertEquals(
                List.of(stopAuto, stopLast),
                RouteOptimizer.reorderWithoutRoadDistance(outOfOrderLast).deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_timeWindowsForceFeasibleOrderOverShortestDistance() {
        final Stop start = createStop("Start");
        // Without time windows, Start(0) -> Near(100m, 10min) -> Far(500m, 50min) is shortest.
        // With start at 08:00, Far has deadline 09:00 (must be visited first: arrive 08:50),
        // while Near has window 09:00-11:00 (arrive 08:50 + 2min + 40min = 09:32, on time).
        final Stop near = createStop("Near", DeliveryStatus.PENDING, StopOrder.AUTO, 9 * 60, 11 * 60, 120);
        final Stop far = createStop("Far", DeliveryStatus.PENDING, StopOrder.AUTO, null, 9 * 60, 120);

        final Route route = new Route(start, List.of(near, far), null, 8 * 60);
        // Distances in meters: Start=0, Near=100, Far=500
        // Durations in seconds: 6s per meter => Start->Near=600s (10m), Start->Far=3000s (50m), Far->Near=2400s (40m)
        final double[][] distances = symmetricLineMatrix(new double[]{0.0, 100.0, 500.0});
        final double[][] durations = scaleMatrix(distances, 6.0);

        final Optional<Route> optimizedOpt = RouteOptimizer.optimizeRouteWithMatrix(
                route,
                distances,
                durations,
                new RouteOptimizer.OptimizationOptions(120, 8 * 3600),
                p -> {
                },
                () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        assertEquals(List.of(far, near), optimized.deliveryStops());
        assertEquals(Integer.valueOf(8 * 60), optimized.plannedStartMinuteOfDay());
    }

    @Test
    public void optimizeRouteWithMatrix_twoPendingStopsWithoutStartOrEnd_respectsTimeWindows() {
        // Even with only 2 pending stops and no start/end, time windows require road-duration optimization.
        final Stop lateWindow = createStop("Late", DeliveryStatus.PENDING, StopOrder.AUTO, 10 * 60, 12 * 60, 120);
        final Stop earlyWindow = createStop("Early", DeliveryStatus.PENDING, StopOrder.AUTO, 8 * 60, 9 * 60, 120);
        final Route route = new Route(null, List.of(lateWindow, earlyWindow), null, 8 * 60);

        assertTrue(RouteOptimizer.canOptimize(route));
        assertTrue(RouteOptimizer.needsRoadDistanceOptimization(route));

        final double[][] distances = symmetricLineMatrix(new double[]{0.0, 1000.0});
        final double[][] durations = symmetricLineMatrix(new double[]{0.0, 600.0});

        final Optional<Route> optimizedOpt = RouteOptimizer.optimizeRouteWithMatrix(
                route,
                distances,
                durations,
                new RouteOptimizer.OptimizationOptions(120, 8 * 3600),
                p -> {
                },
                () -> false);

        assertTrue(optimizedOpt.isPresent());
        assertEquals(List.of(earlyWindow, lateWindow), optimizedOpt.orElseThrow().deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_serviceDurationPushesTightDeadlineAndChangesOptimalOrder() {
        final Stop start = createStop("Start");
        // Start at 08:00.
        // Travel Start->Near = 5 min (300 s), Near->Far = 10 min (600 s), Start->Far = 15 min (900 s).
        // Near has a long 30-min service duration (1800 s) and no deadline.
        // Far has a 08:20 deadline (1200 s from 08:00).
        // Visiting Near first: arrive 08:05, service 30 min -> depart 08:35 -> arrive Far 08:45 (MISSED!).
        // Visiting Far first: arrive 08:15 (ON TIME!), service 2 min -> depart 08:17 -> arrive Near 08:27 (ON TIME!).
        final Stop nearLongService = createStop("NearLong", DeliveryStatus.PENDING, StopOrder.AUTO, null, null, 1800);
        final Stop farDeadline = createStop("FarDeadline", DeliveryStatus.PENDING, StopOrder.AUTO, null, 8 * 60 + 20, 120);

        final Route route = new Route(start, List.of(nearLongService, farDeadline), null, 8 * 60);
        final double[][] distances = symmetricLineMatrix(new double[]{0.0, 500.0, 1500.0});
        final double[][] durations = symmetricLineMatrix(new double[]{0.0, 300.0, 900.0});

        final Optional<Route> optimizedOpt = RouteOptimizer.optimizeRouteWithMatrix(
                route,
                distances,
                durations,
                new RouteOptimizer.OptimizationOptions(120, 8 * 3600),
                p -> {
                },
                () -> false);

        assertTrue(optimizedOpt.isPresent());
        assertEquals(List.of(farDeadline, nearLongService), optimizedOpt.orElseThrow().deliveryStops());
    }

    @Test
    public void optimizeRouteWithMatrix_impossibleTimeWindows_neverDropsStopsAndRespectsStopOrderTiers() {
        final Stop start = createStop("Start");
        // Start at 12:00. StopImpossible has deadline 09:00 (already impossible regardless of order).
        // StopFirst has StopOrder.FIRST and impossible deadline 08:00.
        // StopLast has StopOrder.LAST.
        // StopFeasible has feasible window 12:00-13:00.
        final Stop stopImpossible = createStop("Impossible", DeliveryStatus.PENDING, StopOrder.AUTO, null, 9 * 60, 120);
        final Stop stopFeasible = createStop("Feasible", DeliveryStatus.PENDING, StopOrder.AUTO, 12 * 60, 13 * 60, 120);
        final Stop stopFirstImpossible = createStop("FirstImpossible", DeliveryStatus.PENDING, StopOrder.FIRST, null, 8 * 60, 120);
        final Stop stopLast = createStop("Last", DeliveryStatus.PENDING, StopOrder.LAST, null, null, 120);
        final Stop end = createStop("End");

        final Route route = new Route(
                start,
                List.of(stopLast, stopImpossible, stopFeasible, stopFirstImpossible),
                end,
                12 * 60);
        final double[][] distances = symmetricLineMatrix(new double[]{0.0, 100.0, 200.0, 300.0, 400.0, 500.0});
        final double[][] durations = scaleMatrix(distances, 1.0);

        final Optional<Route> optimizedOpt = RouteOptimizer.optimizeRouteWithMatrix(
                route,
                distances,
                durations,
                new RouteOptimizer.OptimizationOptions(120, 12 * 3600),
                p -> {
                },
                () -> false);

        assertTrue(optimizedOpt.isPresent());
        final Route optimized = optimizedOpt.orElseThrow();
        // Zero stops dropped!
        assertEquals(4, optimized.deliveryStops().size());
        assertEquals(start, optimized.start());
        assertEquals(end, optimized.end());
        // StopOrder tiers strictly preserved: FIRST at index 0, LAST at index 3
        assertEquals(stopFirstImpossible, optimized.deliveryStops().get(0));
        assertEquals(stopLast, optimized.deliveryStops().get(3));
        assertTrue(optimized.deliveryStops().contains(stopImpossible));
        assertTrue(optimized.deliveryStops().contains(stopFeasible));
        assertEquals(Integer.valueOf(12 * 60), optimized.plannedStartMinuteOfDay());
    }

    private static Stop createStop(final String title) {
        return createStop(title, DeliveryStatus.PENDING, StopOrder.AUTO);
    }

    private static Stop createStop(final String title, final DeliveryStatus status) {
        return createStop(title, status, StopOrder.AUTO);
    }

    private static Stop createStop(final String title,
                                   final DeliveryStatus status,
                                   final StopOrder stopOrder) {
        return createStop(title, status, stopOrder, null, null, null);
    }

    private static Stop createStop(final String title,
                                   final DeliveryStatus status,
                                   final StopOrder stopOrder,
                                   final Integer earliestMinute,
                                   final Integer latestMinute,
                                   final Integer serviceDurationSeconds) {
        return new Stop(
                MapObject.createMapObject(MapObject.SEARCH, title, "", 48.477, 8.934),
                status,
                stopOrder,
                earliestMinute,
                latestMinute,
                serviceDurationSeconds);
    }

    private static double[][] symmetricLineMatrix(final double[] positions) {
        final int n = positions.length;
        final double[][] matrix = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                matrix[i][j] = Math.abs(positions[i] - positions[j]);
            }
        }
        return matrix;
    }

    private static double[][] scaleMatrix(final double[][] source, final double factor) {
        final int n = source.length;
        final double[][] scaled = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < source[i].length; j++) {
                scaled[i][j] = source[i][j] * factor;
            }
        }
        return scaled;
    }
}
