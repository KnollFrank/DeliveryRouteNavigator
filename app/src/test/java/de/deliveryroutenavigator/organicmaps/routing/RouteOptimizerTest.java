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

    private static Stop createStop(final String title) {
        return new Stop(MapObject.createMapObject(MapObject.SEARCH, title, "", 48.477, 8.934));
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
}
