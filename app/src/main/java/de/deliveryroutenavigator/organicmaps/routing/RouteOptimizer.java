package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

import com.graphhopper.jsprit.core.algorithm.VehicleRoutingAlgorithm;
import com.graphhopper.jsprit.core.algorithm.box.Jsprit;
import com.graphhopper.jsprit.core.algorithm.listener.IterationEndsListener;
import com.graphhopper.jsprit.core.problem.Location;
import com.graphhopper.jsprit.core.problem.VehicleRoutingProblem;
import com.graphhopper.jsprit.core.problem.job.Service;
import com.graphhopper.jsprit.core.problem.solution.VehicleRoutingProblemSolution;
import com.graphhopper.jsprit.core.problem.solution.route.VehicleRoute;
import com.graphhopper.jsprit.core.problem.solution.route.activity.TourActivity;
import com.graphhopper.jsprit.core.problem.vehicle.VehicleImpl;
import com.graphhopper.jsprit.core.problem.vehicle.VehicleType;
import com.graphhopper.jsprit.core.problem.vehicle.VehicleTypeImpl;
import com.graphhopper.jsprit.core.util.FastVehicleRoutingTransportCostsMatrix;
import com.graphhopper.jsprit.core.util.Solutions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.routing.DistanceMatrixResult;

public final class RouteOptimizer {

    private static final String VEHICLE_TYPE_ID = "delivery_vehicle_type";
    private static final String VEHICLE_ID = "delivery_vehicle";

    public interface OptimizationProgressListener {

        void onDistanceMatrixProgress(int completedEntries, int totalEntries);

        void onRouteOptimizationProgress(int progressPercentage);
    }

    private RouteOptimizer() {
    }

    /**
     * Optimizes the stop order of {@code route} by road distance using jsprit and
     * {@link Framework#calculateRoadDistanceMatrix(LatLon[], app.organicmaps.sdk.routing.DistanceMatrixProgressListener)}.
     * <p>
     * Stop index 0 is kept fixed as the route origin. When {@code fixDestination} is {@code false},
     * all subsequent stops are freely reordered (open route / any destination). When
     * {@code fixDestination} is {@code true}, the last stop is also kept fixed as the destination.
     *
     * @param route                      the route to optimize
     * @param fixDestination             whether the last stop should remain fixed as the destination
     * @param progressPercentageListener receives route optimization progress values from 0 to 100
     * @param isCanceled                 checked before and during optimization to abort early
     * @return the optimized {@link Route}, or {@link Optional#empty()} if the road distance matrix
     * could not be calculated completely or optimization was canceled.
     */
    @NonNull
    public static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            final boolean fixDestination,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(progressPercentageListener, "progressPercentageListener");
        return optimizeByRoadDistance(
                route,
                fixDestination,
                new OptimizationProgressListener() {

                    @Override
                    public void onDistanceMatrixProgress(final int completedEntries, final int totalEntries) {
                    }

                    @Override
                    public void onRouteOptimizationProgress(final int progressPercentage) {
                        progressPercentageListener.accept(progressPercentage);
                    }
                },
                isCanceled);
    }

    /**
     * Optimizes the stop order of {@code route} by road distance using jsprit and
     * {@link Framework#calculateRoadDistanceMatrix(LatLon[], app.organicmaps.sdk.routing.DistanceMatrixProgressListener)},
     * reporting progress for both the road distance matrix calculation and the subsequent route sorting.
     *
     * @param route            the route to optimize
     * @param fixDestination   whether the last stop should remain fixed as the destination
     * @param progressListener receives distance matrix entry progress and route optimization progress
     * @param isCanceled       checked before and during optimization to abort early
     * @return the optimized {@link Route}, or {@link Optional#empty()} if the road distance matrix
     * could not be calculated completely or optimization was canceled.
     */
    @NonNull
    public static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            final boolean fixDestination,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(progressListener, "progressListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        final List<Stop> stops = route.stops();
        final int minOptimizableStops = fixDestination ? 4 : 3;
        if (stops.size() < minOptimizableStops) {
            progressListener.onRouteOptimizationProgress(100);
            return Optional.of(route);
        }
        if (isCanceled.getAsBoolean()) {
            return Optional.empty();
        }

        final LatLon[] coordinates = toLatLonArray(stops);
        final DistanceMatrixResult matrixResult =
                Framework.calculateRoadDistanceMatrix(
                        coordinates,
                        (completedEntries, totalEntries) -> {
                            if (!isCanceled.getAsBoolean()) {
                                progressListener.onDistanceMatrixProgress(completedEntries, totalEntries);
                            }
                        });
        if (isCanceled.getAsBoolean()
                || matrixResult == null
                || !matrixResult.isComplete
                || matrixResult.size() != stops.size()) {
            return Optional.empty();
        }

        final List<Integer> optimizedOrder =
                optimizeStopOrder(
                        matrixResult.distancesMeters,
                        fixDestination,
                        progressListener::onRouteOptimizationProgress,
                        isCanceled);
        if (isCanceled.getAsBoolean() || optimizedOrder.size() != stops.size()) {
            return Optional.empty();
        }

        final List<Stop> reorderedStops = new ArrayList<>(stops.size());
        for (final int stopIndex : optimizedOrder) {
            reorderedStops.add(stops.get(stopIndex));
        }
        return Optional.of(new Route(List.copyOf(reorderedStops)));
    }

    public static int calculateProgressPercentage(final int completedEntries, final int totalEntries) {
        if (totalEntries <= 0) {
            return 100;
        }
        return Math.max(0, Math.min(100, (int) (((long) completedEntries * 100L) / totalEntries)));
    }

    @NonNull
    static List<Integer> optimizeStopOrder(@NonNull final double[][] distancesMeters,
                                           final boolean fixDestination) {
        return optimizeStopOrder(distancesMeters, fixDestination, progress -> {
        }, () -> false);
    }

    @NonNull
    static List<Integer> optimizeStopOrder(
            @NonNull final double[][] distancesMeters,
            final boolean fixDestination,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(distancesMeters, "distancesMeters");
        Objects.requireNonNull(progressPercentageListener, "progressPercentageListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        final int stopCount = distancesMeters.length;
        validateSquareMatrix(distancesMeters);

        final int minOptimizableStops = fixDestination ? 4 : 3;
        if (stopCount < minOptimizableStops) {
            final List<Integer> identity = new ArrayList<>(stopCount);
            for (int i = 0; i < stopCount; i++) {
                identity.add(i);
            }
            progressPercentageListener.accept(100);
            return List.copyOf(identity);
        }
        if (isCanceled.getAsBoolean()) {
            return List.of();
        }

        final FastVehicleRoutingTransportCostsMatrix costMatrix =
                buildDistanceCostMatrix(distancesMeters);

        final VehicleType vehicleType =
                VehicleTypeImpl.Builder.newInstance(VEHICLE_TYPE_ID)
                        .setCostPerDistance(1.0)
                        .setCostPerTransportTime(0.0)
                        .setFixedCost(0.0)
                        .build();

        final VehicleImpl.Builder vehicleBuilder =
                VehicleImpl.Builder.newInstance(VEHICLE_ID)
                        .setType(vehicleType)
                        .setStartLocation(locationFor(0));

        if (fixDestination) {
            vehicleBuilder
                    .setEndLocation(locationFor(stopCount - 1))
                    .setReturnToDepot(true);
        } else {
            vehicleBuilder.setReturnToDepot(false);
        }

        final VehicleRoutingProblem.Builder problemBuilder =
                VehicleRoutingProblem.Builder.newInstance()
                        .setFleetSize(VehicleRoutingProblem.FleetSize.FINITE)
                        .setRoutingCost(costMatrix)
                        .addVehicle(vehicleBuilder.build());

        final int lastJobIndexExclusive = fixDestination ? stopCount - 1 : stopCount;
        for (int i = 1; i < lastJobIndexExclusive; i++) {
            final Service service =
                    Service.Builder.newInstance(String.valueOf(i))
                            .setLocation(locationFor(i))
                            .build();
            problemBuilder.addJob(service);
        }

        final VehicleRoutingProblem problem = problemBuilder.build();
        final VehicleRoutingAlgorithm algorithm =
                Jsprit.Builder.newInstance(problem)
                        .setProperty(Jsprit.Parameter.THREADS, "1")
                        .buildAlgorithm();
        algorithm.addTerminationCriterion(discoveredSolution -> isCanceled.getAsBoolean());
        algorithm.addListener(
                getIterationEndsListener(progressPercentageListener, algorithm.getMaxIterations()));

        final Collection<VehicleRoutingProblemSolution> solutions = algorithm.searchSolutions();
        if (isCanceled.getAsBoolean()) {
            return List.of();
        }

        final VehicleRoutingProblemSolution bestSolution = Solutions.bestOf(solutions);
        if (bestSolution == null
                || !bestSolution.getUnassignedJobs().isEmpty()
                || bestSolution.getRoutes().size() != 1) {
            return List.of();
        }

        final VehicleRoute vehicleRoute = bestSolution.getRoutes().iterator().next();
        final List<Integer> orderedIndices = new ArrayList<>(stopCount);
        orderedIndices.add(0);
        for (final TourActivity activity : vehicleRoute.getActivities()) {
            orderedIndices.add(activity.getLocation().getIndex());
        }
        if (fixDestination) {
            orderedIndices.add(stopCount - 1);
        }
        return List.copyOf(orderedIndices);
    }

    @NonNull
    private static IterationEndsListener getIterationEndsListener(
            @NonNull final Consumer<Integer> progressPercentageListener,
            final int maxIterations) {
        return new IterationEndsListener() {

            private int lastReportedProgressPercentage = -1;

            @Override
            public void informIterationEnds(final int i,
                                            final VehicleRoutingProblem problem,
                                            final Collection<VehicleRoutingProblemSolution> solutions) {
                final int progressPercentage = getProgressPercentage(i);
                if (progressPercentage != lastReportedProgressPercentage) {
                    progressPercentageListener.accept(progressPercentage);
                    lastReportedProgressPercentage = progressPercentage;
                }
            }

            private int getProgressPercentage(final int i) {
                return maxIterations > 0
                        ? Math.min(100, (int) ((i / (float) maxIterations) * 100))
                        : 100;
            }
        };
    }

    @NonNull
    private static FastVehicleRoutingTransportCostsMatrix buildDistanceCostMatrix(
            @NonNull final double[][] distancesMeters) {
        final int n = distancesMeters.length;
        final FastVehicleRoutingTransportCostsMatrix.Builder matrixBuilder =
                FastVehicleRoutingTransportCostsMatrix.Builder.newInstance(n, false);
        for (int from = 0; from < n; from++) {
            for (int to = 0; to < n; to++) {
                if (from != to) {
                    matrixBuilder.addTransportDistance(from, to, distancesMeters[from][to]);
                }
            }
        }
        return matrixBuilder.build();
    }

    @NonNull
    private static Location locationFor(final int index) {
        return Location.Builder.newInstance()
                .setIndex(index)
                .setId(String.valueOf(index))
                .build();
    }

    @NonNull
    private static LatLon[] toLatLonArray(@NonNull final List<Stop> stops) {
        final LatLon[] coordinates = new LatLon[stops.size()];
        for (int i = 0; i < stops.size(); i++) {
            final MapObject mapObject = stops.get(i).mapObject();
            coordinates[i] = new LatLon(mapObject.getLat(), mapObject.getLon());
        }
        return coordinates;
    }

    private static void validateSquareMatrix(@NonNull final double[][] matrix) {
        final int n = matrix.length;
        for (final double[] row : matrix) {
            if (row == null || row.length != n) {
                throw new IllegalArgumentException("Distance matrix must be square (" + n + "x" + n + ")");
            }
        }
    }
}
