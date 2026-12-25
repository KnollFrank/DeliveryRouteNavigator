package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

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
