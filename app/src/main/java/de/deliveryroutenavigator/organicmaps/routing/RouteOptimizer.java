package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.bookmarks.data.MapObject;
import app.organicmaps.sdk.location.LatLon;
import app.organicmaps.sdk.routing.RoadLegsResult;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheRepository;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegCacheStore;
import de.deliveryroutenavigator.organicmaps.routing.db.RoadLegKey;

public final class RouteOptimizer {

    private static final String VEHICLE_TYPE_ID = "delivery_vehicle_type";
    private static final String VEHICLE_ID = "delivery_vehicle";

    public record DistanceMatrixEntry(int fromStopIndex, int toStopIndex) {
    }

    public interface OptimizationProgressListener {

        void onDistanceMatrixProgress(
                int completedEntries,
                int totalEntries,
                @Nullable DistanceMatrixEntry currentEntry);

        void onRouteOptimizationProgress(int progressPercentage);
    }

    private RouteOptimizer() {
    }

    /**
     * Returns {@code true} if {@code route} contains enough stops for optimization to reorder
     * delivery stops meaningfully.
     */
    public static boolean canOptimize(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        return route.deliveryStops().size() >= 2 && route.size() >= 3;
    }

    private record UniqueMissingPair(
            @NonNull RoadLegKey key,
            @NonNull LatLon from,
            @NonNull LatLon to,
            @NonNull List<DistanceMatrixEntry> entries) {

        @NonNull
        DistanceMatrixEntry representativeEntry() {
            return entries.get(0);
        }
    }

    /**
     * Returns the ordered list of directed stop pairs actually needed for route optimization.
     * Skips self-pairs as well as edges entering a fixed start ({@code to == 0}) or leaving a
     * fixed destination ({@code from == stopCount - 1}), which can never appear in a valid tour.
     */
    @NonNull
    public static List<DistanceMatrixEntry> requiredMatrixEntries(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        return requiredMatrixEntries(route.size(), route.hasStart(), route.hasEnd());
    }

    @NonNull
    public static List<DistanceMatrixEntry> requiredMatrixEntries(
            final int stopCount,
            final boolean fixStart,
            final boolean fixDestination) {
        if (stopCount < 2) {
            return List.of();
        }
        final List<DistanceMatrixEntry> entries = new ArrayList<>(stopCount * (stopCount - 1));
        for (int from = 0; from < stopCount; from++) {
            if (fixDestination && from == stopCount - 1) {
                continue;
            }
            for (int to = 0; to < stopCount; to++) {
                if (from == to) {
                    continue;
                }
                if (fixStart && to == 0) {
                    continue;
                }
                entries.add(new DistanceMatrixEntry(from, to));
            }
        }
        return List.copyOf(entries);
    }

    /**
     * Optimizes the delivery stop order of {@code route} by road distance using jsprit and
     * {@link Framework#calculateRoadLegs}, reporting progress for both the road distance matrix
     * calculation and the subsequent route sorting.
     */
    @NonNull
    public static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        return optimizeByRoadDistance(route, null, progressListener, isCanceled);
    }

    /**
     * Optimizes the delivery stop order of {@code route} by road distance using jsprit,
     * reusing any already cached directed leg distances from {@code cacheStore} and only routing
     * missing required pairs via {@link Framework#calculateRoadLegs}.
     * <p>
     * If {@link Route#hasStart()} is {@code true}, the start location stays fixed at the beginning.
     * If {@link Route#hasEnd()} is {@code true}, the end location stays fixed at the end; otherwise
     * the route is optimized with an open end.
     *
     * @param route            the route to optimize
     * @param cacheStore       optional persistent cache for directed road legs
     * @param progressListener receives distance matrix entry progress and route optimization progress
     * @param isCanceled       checked before and during optimization to abort early
     * @return the optimized {@link Route}, or {@link Optional#empty()} if the road distance matrix
     * could not be calculated completely or optimization was canceled.
     */
    @NonNull
    public static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            @Nullable final RoadLegCacheStore cacheStore,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        return optimizeByRoadDistance(
                route,
                cacheStore,
                Framework::calculateRoadLegs,
                progressListener,
                isCanceled);
    }

    @VisibleForTesting
    @NonNull
    static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            @Nullable final RoadLegCacheStore cacheStore,
            @NonNull final RoadLegBatchRouter batchRouter,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(batchRouter, "batchRouter");
        Objects.requireNonNull(progressListener, "progressListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        if (!canOptimize(route)) {
            progressListener.onRouteOptimizationProgress(100);
            return Optional.of(route);
        }
        if (isCanceled.getAsBoolean()) {
            return Optional.empty();
        }

        final List<Stop> stops = route.stops();
        final int stopCount = stops.size();
        final LatLon[] coordinates = toLatLonArray(stops);
        final List<DistanceMatrixEntry> requiredEntries =
                requiredMatrixEntries(stopCount, route.hasStart(), route.hasEnd());
        final int totalEntries = requiredEntries.size();

        final List<RoadLegKey> requiredKeys = new ArrayList<>(totalEntries);
        final List<RoadLegKey> lookupKeys = new ArrayList<>(totalEntries);
        for (final DistanceMatrixEntry entry : requiredEntries) {
            final RoadLegKey key = RoadLegKey.of(
                    coordinates[entry.fromStopIndex()],
                    coordinates[entry.toStopIndex()],
                    RoadLegKey.ROUTER_VEHICLE);
            requiredKeys.add(key);
            if (!key.isSameQuantizedPoint()) {
                lookupKeys.add(key);
            }
        }

        final long cacheEpoch = cacheStore != null ? cacheStore.getCacheEpoch() : 0L;
        final Map<RoadLegKey, RoadLegCacheRepository.CachedRoadLeg> cachedLegs =
                cacheStore != null ? cacheStore.findLegs(lookupKeys) : Map.of();

        final double[][] distancesMeters = new double[stopCount][stopCount];
        final LinkedHashMap<RoadLegKey, UniqueMissingPair> missingByKey = new LinkedHashMap<>();
        int cachedOrTrivialCount = 0;

        for (int i = 0; i < totalEntries; i++) {
            final DistanceMatrixEntry entry = requiredEntries.get(i);
            final RoadLegKey key = requiredKeys.get(i);
            if (key.isSameQuantizedPoint()) {
                distancesMeters[entry.fromStopIndex()][entry.toStopIndex()] = 0.0;
                cachedOrTrivialCount++;
                continue;
            }
            final RoadLegCacheRepository.CachedRoadLeg cached = cachedLegs.get(key);
            if (cached != null) {
                distancesMeters[entry.fromStopIndex()][entry.toStopIndex()] = cached.distanceMeters();
                cachedOrTrivialCount++;
            } else {
                UniqueMissingPair group = missingByKey.get(key);
                if (group == null) {
                    group = new UniqueMissingPair(
                            key,
                            coordinates[entry.fromStopIndex()],
                            coordinates[entry.toStopIndex()],
                            new ArrayList<>());
                    missingByKey.put(key, group);
                }
                group.entries().add(entry);
            }
        }

        final List<UniqueMissingPair> missingPairs = new ArrayList<>(missingByKey.values());
        final int initialCompleted = cachedOrTrivialCount;
        if (!isCanceled.getAsBoolean()) {
            if (missingPairs.isEmpty()) {
                progressListener.onDistanceMatrixProgress(totalEntries, totalEntries, null);
            } else if (initialCompleted > 0) {
                progressListener.onDistanceMatrixProgress(
                        initialCompleted,
                        totalEntries,
                        missingPairs.get(0).representativeEntry());
            }
        }

        if (!missingPairs.isEmpty()) {
            final int missingCount = missingPairs.size();
            final LatLon[] froms = new LatLon[missingCount];
            final LatLon[] tos = new LatLon[missingCount];
            final int[] cumulativeCoveredEntries = new int[missingCount];
            int covered = 0;
            for (int i = 0; i < missingCount; i++) {
                final UniqueMissingPair pair = missingPairs.get(i);
                froms[i] = pair.from();
                tos[i] = pair.to();
                covered += pair.entries().size();
                cumulativeCoveredEntries[i] = covered;
            }

            final RoadLegsResult batchResult = batchRouter.calculateRoadLegs(
                    froms,
                    tos,
                    false,
                    (completedUnique, totalUnique) -> {
                        if (isCanceled.getAsBoolean() || completedUnique <= 0) {
                            return;
                        }
                        final int clampedIndex = Math.min(completedUnique, missingCount) - 1;
                        final int completedRequired =
                                initialCompleted + cumulativeCoveredEntries[clampedIndex];
                        final DistanceMatrixEntry nextEntry = completedUnique < missingCount
                                ? missingPairs.get(completedUnique).representativeEntry()
                                : null;
                        progressListener.onDistanceMatrixProgress(
                                completedRequired,
                                totalEntries,
                                nextEntry);
                    },
                    isCanceled::getAsBoolean);

            if (batchResult != null && batchResult.size() > 0) {
                final int calculatedCount = Math.min(missingCount, batchResult.size());
                final List<RoadLegCacheRepository.RoadLegWrite> writes = new ArrayList<>(calculatedCount);
                for (int i = 0; i < calculatedCount; i++) {
                    final double dist = batchResult.distancesMeters[i];
                    final double dur =
                            i < batchResult.durationsSeconds.length ? batchResult.durationsSeconds[i] : 0.0;
                    if (!Double.isFinite(dist) || dist < 0.0) {
                        continue;
                    }
                    final UniqueMissingPair pair = missingPairs.get(i);
                    writes.add(new RoadLegCacheRepository.RoadLegWrite(pair.key(), dist, dur, null));
                    for (final DistanceMatrixEntry entry : pair.entries()) {
                        distancesMeters[entry.fromStopIndex()][entry.toStopIndex()] = dist;
                    }
                }
                if (cacheStore != null && !writes.isEmpty()) {
                    cacheStore.putLegs(cacheEpoch, writes);
                }
            }

            if (isCanceled.getAsBoolean()
                    || batchResult == null
                    || !batchResult.isComplete
                    || batchResult.size() < missingCount) {
                return Optional.empty();
            }
        }

        return optimizeRouteWithMatrix(
                route,
                distancesMeters,
                progressListener::onRouteOptimizationProgress,
                isCanceled);
    }

    @NonNull
    static Optional<Route> optimizeRouteWithMatrix(
            @NonNull final Route route,
            @NonNull final double[][] distancesMeters,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(distancesMeters, "distancesMeters");
        Objects.requireNonNull(progressPercentageListener, "progressPercentageListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        if (!canOptimize(route)) {
            progressPercentageListener.accept(100);
            return Optional.of(route);
        }
        final List<Stop> stops = route.stops();
        final List<Integer> optimizedOrder =
                optimizeStopOrder(
                        distancesMeters,
                        route.hasStart(),
                        route.hasEnd(),
                        progressPercentageListener,
                        isCanceled);
        if (isCanceled.getAsBoolean() || optimizedOrder.size() != stops.size()) {
            return Optional.empty();
        }

        final List<Stop> reorderedStops = new ArrayList<>(stops.size());
        for (final int stopIndex : optimizedOrder) {
            reorderedStops.add(stops.get(stopIndex));
        }
        final int deliveryStart = route.hasStart() ? 1 : 0;
        final int deliveryEnd = route.hasEnd() ? reorderedStops.size() - 1 : reorderedStops.size();
        final Stop start = route.hasStart() ? reorderedStops.get(0) : null;
        final Stop end = route.hasEnd() ? reorderedStops.get(reorderedStops.size() - 1) : null;
        final List<Stop> reorderedDeliveryStops = reorderedStops.subList(deliveryStart, deliveryEnd);
        return Optional.of(new Route(start, reorderedDeliveryStops, end));
    }

    public static int calculateProgressPercentage(final int completedEntries, final int totalEntries) {
        if (totalEntries <= 0) {
            return 100;
        }
        return Math.max(0, Math.min(100, (int) (((long) completedEntries * 100L) / totalEntries)));
    }

    /**
     * Maps the number of already completed off-diagonal entries to the next matrix entry currently
     * being calculated by {@link Framework#calculateRoadDistanceMatrix}, which iterates strictly in
     * row-major order over all pairs {@code (from, to)} with {@code from != to}.
     *
     * @return the currently active {@link DistanceMatrixEntry}, or {@code null} if {@code stopCount < 2}
     * or all entries have been completed.
     */
    @Nullable
    public static DistanceMatrixEntry activeMatrixEntryForCompletedCount(
            final int stopCount,
            final int completedEntries) {
        if (stopCount < 2) {
            return null;
        }
        final int rowEntries = stopCount - 1;
        final int totalEntries = stopCount * rowEntries;
        if (completedEntries < 0 || completedEntries >= totalEntries) {
            return null;
        }
        final int fromStopIndex = completedEntries / rowEntries;
        final int rawTo = completedEntries % rowEntries;
        final int toStopIndex = rawTo >= fromStopIndex ? rawTo + 1 : rawTo;
        return new DistanceMatrixEntry(fromStopIndex, toStopIndex);
    }

    @NonNull
    static List<Integer> optimizeStopOrder(@NonNull final double[][] distancesMeters,
                                           final boolean fixDestination) {
        return optimizeStopOrder(distancesMeters, true, fixDestination, progress -> {
        }, () -> false);
    }

    @NonNull
    static List<Integer> optimizeStopOrder(
            @NonNull final double[][] distancesMeters,
            final boolean fixDestination,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        return optimizeStopOrder(
                distancesMeters,
                true,
                fixDestination,
                progressPercentageListener,
                isCanceled);
    }

    @NonNull
    static List<Integer> optimizeStopOrder(
            @NonNull final double[][] distancesMeters,
            final boolean fixStart,
            final boolean fixDestination,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(distancesMeters, "distancesMeters");
        Objects.requireNonNull(progressPercentageListener, "progressPercentageListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        final int stopCount = distancesMeters.length;
        validateSquareMatrix(distancesMeters);

        final int deliveryStopCount = stopCount - (fixStart ? 1 : 0) - (fixDestination ? 1 : 0);
        if (deliveryStopCount < 2 || stopCount < 3) {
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
                buildDistanceCostMatrix(distancesMeters, !fixStart);

        final VehicleType vehicleType =
                VehicleTypeImpl.Builder.newInstance(VEHICLE_TYPE_ID)
                        .setCostPerDistance(1.0)
                        .setCostPerTransportTime(0.0)
                        .setFixedCost(0.0)
                        .build();

        final int startLocationIndex = fixStart ? 0 : stopCount;
        final VehicleImpl.Builder vehicleBuilder =
                VehicleImpl.Builder.newInstance(VEHICLE_ID)
                        .setType(vehicleType)
                        .setStartLocation(locationFor(startLocationIndex));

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

        final int firstJobIndex = fixStart ? 1 : 0;
        final int lastJobIndexExclusive = fixDestination ? stopCount - 1 : stopCount;
        for (int i = firstJobIndex; i < lastJobIndexExclusive; i++) {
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
        if (fixStart) {
            orderedIndices.add(0);
        }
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
            @NonNull final double[][] distancesMeters,
            final boolean includeVirtualStart) {
        final int n = distancesMeters.length;
        final int matrixSize = includeVirtualStart ? n + 1 : n;
        final FastVehicleRoutingTransportCostsMatrix.Builder matrixBuilder =
                FastVehicleRoutingTransportCostsMatrix.Builder.newInstance(matrixSize, false);
        for (int from = 0; from < n; from++) {
            for (int to = 0; to < n; to++) {
                if (from != to) {
                    matrixBuilder.addTransportDistance(from, to, distancesMeters[from][to]);
                }
            }
        }
        if (includeVirtualStart) {
            for (int to = 0; to < n; to++) {
                matrixBuilder.addTransportDistance(n, to, 0.0);
                matrixBuilder.addTransportDistance(to, n, 0.0);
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
