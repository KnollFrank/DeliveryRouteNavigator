package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.graphhopper.jsprit.core.algorithm.VehicleRoutingAlgorithm;
import com.graphhopper.jsprit.core.algorithm.box.Jsprit;
import com.graphhopper.jsprit.core.algorithm.listener.IterationEndsListener;
import com.graphhopper.jsprit.core.algorithm.state.StateManager;
import com.graphhopper.jsprit.core.problem.Location;
import com.graphhopper.jsprit.core.problem.VehicleRoutingProblem;
import com.graphhopper.jsprit.core.problem.constraint.ConstraintManager;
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
import java.util.Comparator;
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

    /**
     * Sentinel stop index used in {@link DistanceMatrixEntry#fromStopIndex()} when remaining open
     * stops are optimized starting from the user's current GPS position rather than an existing
     * stop in the route.
     */
    public static final int CURRENT_LOCATION_STOP_INDEX = -2;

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

    private static boolean isCompletedDeliveryStop(@NonNull final Stop stop) {
        return stop.deliveryStatus() != DeliveryStatus.PENDING;
    }

    private static boolean isMyPositionStart(@NonNull final Route route) {
        return route.start() != null && route.start().mapObject().isMyPosition();
    }

    private static boolean hasSameCoordinates(@NonNull final MapObject first,
                                              @NonNull final MapObject second) {
        return Double.compare(first.getLat(), second.getLat()) == 0
                && Double.compare(first.getLon(), second.getLon()) == 0;
    }

    @NonNull
    private static Stop withRefreshedCoordinates(@NonNull final Stop originalStop,
                                                 @NonNull final Stop currentLocationAnchor) {
        final MapObject original = originalStop.mapObject();
        final MapObject anchor = currentLocationAnchor.mapObject();
        final MapObject refreshedMapObject =
                MapObject.createMapObject(
                        MapObject.MY_POSITION,
                        original.getTitle(),
                        original.getSubtitle(),
                        anchor.getLat(),
                        anchor.getLon());
        return originalStop.withMapObject(refreshedMapObject);
    }

    private record OptimizationPlan(
            @NonNull Route originalRoute,
            @Nullable Stop resolvedStart,
            @NonNull List<Stop> completedStops,
            @NonNull List<Stop> pendingStops,
            boolean hasOutOfOrderCompletedStops,
            boolean hasOutOfOrderPendingStopOrders,
            boolean needsPendingOptimization,
            @NonNull List<Stop> subRouteStops,
            int[] subRouteOriginalIndices,
            boolean fixSubRouteStart,
            boolean fixSubRouteEnd,
            boolean usesCurrentLocationAnchor) {

        @NonNull
        static OptimizationPlan create(@NonNull final Route route,
                                       @Nullable final Stop currentLocationAnchor) {
            final List<Stop> deliveryStops = route.deliveryStops();
            final int deliveryOffset = route.hasStart() ? 1 : 0;
            final List<Stop> completedStops = new ArrayList<>();
            final List<Integer> completedRouteIndices = new ArrayList<>();
            final List<Stop> pendingStops = new ArrayList<>();
            final List<Integer> pendingRouteIndices = new ArrayList<>();
            boolean seenPending = false;
            boolean hasOutOfOrderCompletedStops = false;
            int maxPendingSequenceOrder = Integer.MIN_VALUE;
            boolean hasOutOfOrderPendingStopOrders = false;

            for (int i = 0; i < deliveryStops.size(); i++) {
                final Stop stop = deliveryStops.get(i);
                final int routeStopIndex = deliveryOffset + i;
                if (isCompletedDeliveryStop(stop)) {
                    completedStops.add(stop);
                    completedRouteIndices.add(routeStopIndex);
                    if (seenPending) {
                        hasOutOfOrderCompletedStops = true;
                    }
                } else {
                    pendingStops.add(stop);
                    pendingRouteIndices.add(routeStopIndex);
                    seenPending = true;
                    final int sequenceOrder = stop.stopOrder().sequenceOrder();
                    if (sequenceOrder < maxPendingSequenceOrder) {
                        hasOutOfOrderPendingStopOrders = true;
                    } else {
                        maxPendingSequenceOrder = sequenceOrder;
                    }
                }
            }

            final boolean hasCompletedStops = !completedStops.isEmpty();
            final boolean fixSubRouteStart = hasCompletedStops || route.hasStart();
            final boolean fixSubRouteEnd = route.hasEnd();
            final int subRouteNodeCount =
                    (fixSubRouteStart ? 1 : 0) + pendingStops.size() + (fixSubRouteEnd ? 1 : 0);
            final boolean needsPendingOptimization =
                    pendingStops.size() >= 2 && subRouteNodeCount >= 3;

            if (!needsPendingOptimization) {
                return new OptimizationPlan(
                        route,
                        route.start(),
                        List.copyOf(completedStops),
                        List.copyOf(pendingStops),
                        hasOutOfOrderCompletedStops,
                        hasOutOfOrderPendingStopOrders,
                        false,
                        List.of(),
                        new int[0],
                        false,
                        false,
                        false);
            }

            final List<Stop> subRouteStops = new ArrayList<>(subRouteNodeCount);
            final int[] subRouteOriginalIndices = new int[subRouteNodeCount];
            int cursor = 0;
            boolean usesCurrentLocationAnchor = false;
            Stop resolvedStart = route.start();
            if (hasCompletedStops) {
                if (currentLocationAnchor != null) {
                    subRouteStops.add(currentLocationAnchor);
                    subRouteOriginalIndices[cursor++] = CURRENT_LOCATION_STOP_INDEX;
                    usesCurrentLocationAnchor = true;
                } else {
                    final int lastCompletedPos = completedStops.size() - 1;
                    subRouteStops.add(completedStops.get(lastCompletedPos));
                    subRouteOriginalIndices[cursor++] = completedRouteIndices.get(lastCompletedPos);
                }
            } else if (route.start() != null) {
                if (isMyPositionStart(route)
                        && currentLocationAnchor != null
                        && !hasSameCoordinates(route.start().mapObject(), currentLocationAnchor.mapObject())) {
                    resolvedStart = withRefreshedCoordinates(route.start(), currentLocationAnchor);
                    subRouteStops.add(resolvedStart);
                    subRouteOriginalIndices[cursor++] = 0;
                    usesCurrentLocationAnchor = true;
                } else {
                    subRouteStops.add(route.start());
                    subRouteOriginalIndices[cursor++] = 0;
                }
            }

            for (int i = 0; i < pendingStops.size(); i++) {
                subRouteStops.add(pendingStops.get(i));
                subRouteOriginalIndices[cursor++] = pendingRouteIndices.get(i);
            }

            if (route.end() != null) {
                subRouteStops.add(route.end());
                subRouteOriginalIndices[cursor] = route.size() - 1;
            }

            return new OptimizationPlan(
                    route,
                    resolvedStart,
                    List.copyOf(completedStops),
                    List.copyOf(pendingStops),
                    hasOutOfOrderCompletedStops,
                    hasOutOfOrderPendingStopOrders,
                    true,
                    List.copyOf(subRouteStops),
                    subRouteOriginalIndices,
                    fixSubRouteStart,
                    fixSubRouteEnd,
                    usesCurrentLocationAnchor);
        }

        boolean canOptimize() {
            return hasOutOfOrderCompletedStops || hasOutOfOrderPendingStopOrders || needsPendingOptimization;
        }

        @NonNull
        List<Stop> pendingStopsSortedByOrder() {
            if (!hasOutOfOrderPendingStopOrders) {
                return pendingStops;
            }
            final List<Stop> sorted = new ArrayList<>(pendingStops);
            sorted.sort(Comparator.comparingInt(stop -> stop.stopOrder().sequenceOrder()));
            return List.copyOf(sorted);
        }

        @NonNull
        Route buildRouteWithPendingStops(@NonNull final List<Stop> orderedPendingStops) {
            final List<Stop> combinedDeliveryStops =
                    new ArrayList<>(completedStops.size() + orderedPendingStops.size());
            combinedDeliveryStops.addAll(completedStops);
            combinedDeliveryStops.addAll(orderedPendingStops);
            return new Route(resolvedStart, combinedDeliveryStops, originalRoute.end());
        }

        @NonNull
        DistanceMatrixEntry toDisplayEntry(@NonNull final DistanceMatrixEntry localEntry) {
            return new DistanceMatrixEntry(
                    subRouteOriginalIndices[localEntry.fromStopIndex()],
                    subRouteOriginalIndices[localEntry.toStopIndex()]);
        }
    }

    /**
     * Returns {@code true} if optimizing {@code route} can either move completed
     * ({@link DeliveryStatus#DELIVERED} / {@link DeliveryStatus#NOT_DELIVERED}) stops ahead of
     * remaining open ({@link DeliveryStatus#PENDING}) stops, or meaningfully reorder remaining
     * open delivery stops.
     */
    public static boolean canOptimize(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        return OptimizationPlan.create(route, null).canOptimize();
    }

    /**
     * Returns {@code true} if optimizing {@code route} requires road distance matrix calculation
     * and solver reordering for remaining open ({@link DeliveryStatus#PENDING}) stops.
     * When {@code false} and {@link #canOptimize(Route)} is {@code true}, optimization only moves
     * completed stops to the front synchronously without routing.
     */
    public static boolean needsRoadDistanceOptimization(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        return OptimizationPlan.create(route, null).needsPendingOptimization;
    }

    /**
     * Returns {@code true} if {@code route} already contains completed delivery stops and still
     * requires optimizing remaining open stops, meaning the user's current GPS position should be
     * preferred as the start anchor when available.
     */
    public static boolean needsCurrentLocationAnchor(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        final OptimizationPlan plan = OptimizationPlan.create(route, null);
        return !plan.completedStops.isEmpty() && plan.needsPendingOptimization;
    }

    /**
     * Returns {@code true} if {@code route} has no completed delivery stops yet, uses
     * {@link MapObject#MY_POSITION} as its start stop, and requires road distance optimization,
     * meaning the start stop's coordinates should be refreshed to the user's current GPS position
     * before optimizing.
     */
    public static boolean shouldRefreshMyPositionStart(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        final OptimizationPlan plan = OptimizationPlan.create(route, null);
        return plan.completedStops.isEmpty()
                && plan.needsPendingOptimization
                && isMyPositionStart(route);
    }

    /**
     * Stably partitions {@code route}'s delivery stops so all completed stops
     * ({@link DeliveryStatus#DELIVERED} and {@link DeliveryStatus#NOT_DELIVERED}) come first in
     * their existing relative order, followed by open ({@link DeliveryStatus#PENDING}) stops.
     */
    @NonNull
    public static Route reorderCompletedStopsFirst(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        final OptimizationPlan plan = OptimizationPlan.create(route, null);
        if (!plan.hasOutOfOrderCompletedStops) {
            return route;
        }
        return plan.buildRouteWithPendingStops(plan.pendingStops);
    }

    /**
     * Reorders {@code route}'s delivery stops without road distance routing by placing completed
     * stops first and stably ordering open ({@link DeliveryStatus#PENDING}) stops by their
     * configured {@link StopOrder} ({@link StopOrder#FIRST}, {@link StopOrder#AUTO},
     * {@link StopOrder#LAST}).
     */
    @NonNull
    public static Route reorderWithoutRoadDistance(@NonNull final Route route) {
        Objects.requireNonNull(route, "route");
        final OptimizationPlan plan = OptimizationPlan.create(route, null);
        if (!plan.hasOutOfOrderCompletedStops && !plan.hasOutOfOrderPendingStopOrders) {
            return route;
        }
        return plan.buildRouteWithPendingStops(plan.pendingStopsSortedByOrder());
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
     * Returns the ordered list of directed stop pairs actually needed for route optimization,
     * mapped to stop indices in {@code route.stops()} (or {@link #CURRENT_LOCATION_STOP_INDEX}
     * when {@code currentLocationAnchor} is used).
     * Completed delivery stops are placed at the front and excluded from the optimization matrix
     * (except the last completed stop when used as fallback anchor).
     */
    @NonNull
    public static List<DistanceMatrixEntry> requiredMatrixEntries(@NonNull final Route route) {
        return requiredMatrixEntries(route, null);
    }

    @NonNull
    public static List<DistanceMatrixEntry> requiredMatrixEntries(
            @NonNull final Route route,
            @Nullable final Stop currentLocationAnchor) {
        Objects.requireNonNull(route, "route");
        final OptimizationPlan plan = OptimizationPlan.create(route, currentLocationAnchor);
        if (!plan.needsPendingOptimization) {
            return List.of();
        }
        final List<DistanceMatrixEntry> localEntries =
                requiredMatrixEntries(
                        plan.subRouteStops.size(),
                        plan.fixSubRouteStart,
                        plan.fixSubRouteEnd);
        final List<DistanceMatrixEntry> displayEntries = new ArrayList<>(localEntries.size());
        for (final DistanceMatrixEntry localEntry : localEntries) {
            displayEntries.add(plan.toDisplayEntry(localEntry));
        }
        return List.copyOf(displayEntries);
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
     */
    @NonNull
    public static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            @Nullable final RoadLegCacheStore cacheStore,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        return optimizeByRoadDistance(route, null, cacheStore, progressListener, isCanceled);
    }

    /**
     * Optimizes {@code route} by placing all completed delivery stops
     * ({@link DeliveryStatus#DELIVERED} and {@link DeliveryStatus#NOT_DELIVERED}) at the beginning
     * of the delivery stop list in their existing relative order, and optimizing only the remaining
     * open ({@link DeliveryStatus#PENDING}) stops by road distance using jsprit.
     * <p>
     * When completed stops are present and {@code currentLocationAnchor} is provided, the remaining
     * open stops are optimized starting from {@code currentLocationAnchor} while preserving the
     * original start stop. When no completed stops exist and the start stop is
     * {@link MapObject#MY_POSITION}, providing {@code currentLocationAnchor} refreshes the start
     * stop's coordinates to {@code currentLocationAnchor} for optimization and in the returned
     * route. If routing from {@code currentLocationAnchor} fails (and optimization was not
     * canceled), it automatically falls back to anchoring at the last completed stop or original
     * start stop.
     * <p>
     * If no completed stops exist, {@link Route#hasStart()} keeps the start fixed at the beginning.
     * If {@link Route#hasEnd()} is {@code true}, the end location always stays fixed at the end.
     *
     * @param route                 the route to optimize
     * @param currentLocationAnchor optional current GPS location used as start anchor when
     *                              re-optimizing a route that already has completed stops, or to
     *                              refresh a {@link MapObject#MY_POSITION} start stop when no
     *                              stops are completed yet
     * @param cacheStore            optional persistent cache for directed road legs
     * @param progressListener      receives distance matrix entry progress and route optimization progress
     * @param isCanceled            checked before and during optimization to abort early
     * @return the optimized {@link Route}, or {@link Optional#empty()} if the road distance matrix
     * could not be calculated completely or optimization was canceled.
     */
    @NonNull
    public static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            @Nullable final Stop currentLocationAnchor,
            @Nullable final RoadLegCacheStore cacheStore,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        return optimizeByRoadDistance(
                route,
                currentLocationAnchor,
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
        return optimizeByRoadDistance(
                route,
                null,
                cacheStore,
                batchRouter,
                progressListener,
                isCanceled);
    }

    @VisibleForTesting
    @NonNull
    static Optional<Route> optimizeByRoadDistance(
            @NonNull final Route route,
            @Nullable final Stop currentLocationAnchor,
            @Nullable final RoadLegCacheStore cacheStore,
            @NonNull final RoadLegBatchRouter batchRouter,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(batchRouter, "batchRouter");
        Objects.requireNonNull(progressListener, "progressListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        final OptimizationPlan plan = OptimizationPlan.create(route, currentLocationAnchor);
        if (!plan.canOptimize()) {
            progressListener.onRouteOptimizationProgress(100);
            return Optional.of(route);
        }
        if (isCanceled.getAsBoolean()) {
            return Optional.empty();
        }
        if (!plan.needsPendingOptimization) {
            progressListener.onRouteOptimizationProgress(100);
            return Optional.of(plan.buildRouteWithPendingStops(plan.pendingStopsSortedByOrder()));
        }

        final Optional<Route> primaryResult =
                optimizePlanByRoadDistance(plan, cacheStore, batchRouter, progressListener, isCanceled);
        if (primaryResult.isPresent() || isCanceled.getAsBoolean() || !plan.usesCurrentLocationAnchor) {
            return primaryResult;
        }

        final OptimizationPlan fallbackPlan = OptimizationPlan.create(route, null);
        return optimizePlanByRoadDistance(
                fallbackPlan,
                cacheStore,
                batchRouter,
                progressListener,
                isCanceled);
    }

    @NonNull
    private static Optional<Route> optimizePlanByRoadDistance(
            @NonNull final OptimizationPlan plan,
            @Nullable final RoadLegCacheStore cacheStore,
            @NonNull final RoadLegBatchRouter batchRouter,
            @NonNull final OptimizationProgressListener progressListener,
            @NonNull final BooleanSupplier isCanceled) {
        final List<Stop> stops = plan.subRouteStops;
        final int stopCount = stops.size();
        final LatLon[] coordinates = toLatLonArray(stops);
        final List<DistanceMatrixEntry> requiredEntries =
                requiredMatrixEntries(stopCount, plan.fixSubRouteStart, plan.fixSubRouteEnd);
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
                        plan.toDisplayEntry(missingPairs.get(0).representativeEntry()));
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
                                ? plan.toDisplayEntry(missingPairs.get(completedUnique).representativeEntry())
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

        return optimizePlanWithSubMatrix(
                plan,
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

        final OptimizationPlan plan = OptimizationPlan.create(route, null);
        if (!plan.canOptimize()) {
            progressPercentageListener.accept(100);
            return Optional.of(route);
        }
        if (isCanceled.getAsBoolean()) {
            return Optional.empty();
        }
        if (!plan.needsPendingOptimization) {
            progressPercentageListener.accept(100);
            return Optional.of(plan.buildRouteWithPendingStops(plan.pendingStopsSortedByOrder()));
        }

        validateSquareMatrix(distancesMeters);
        final int subCount = plan.subRouteStops.size();
        final double[][] subMatrix;
        if (distancesMeters.length == route.size()) {
            subMatrix = new double[subCount][subCount];
            for (int i = 0; i < subCount; i++) {
                final int origFrom = plan.subRouteOriginalIndices[i];
                for (int j = 0; j < subCount; j++) {
                    final int origTo = plan.subRouteOriginalIndices[j];
                    subMatrix[i][j] = distancesMeters[origFrom][origTo];
                }
            }
        } else {
            subMatrix = distancesMeters;
        }

        return optimizePlanWithSubMatrix(plan, subMatrix, progressPercentageListener, isCanceled);
    }

    @NonNull
    private static Optional<Route> optimizePlanWithSubMatrix(
            @NonNull final OptimizationPlan plan,
            @NonNull final double[][] subDistancesMeters,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        final StopOrder[] subStopOrders = new StopOrder[plan.subRouteStops.size()];
        for (int i = 0; i < plan.subRouteStops.size(); i++) {
            subStopOrders[i] = plan.subRouteStops.get(i).stopOrder();
        }
        final List<Integer> optimizedOrder =
                optimizeStopOrder(
                        subDistancesMeters,
                        plan.fixSubRouteStart,
                        plan.fixSubRouteEnd,
                        subStopOrders,
                        progressPercentageListener,
                        isCanceled);
        if (isCanceled.getAsBoolean() || optimizedOrder.size() != plan.subRouteStops.size()) {
            return Optional.empty();
        }

        final int pendingStart = plan.fixSubRouteStart ? 1 : 0;
        final int pendingEnd = plan.fixSubRouteEnd ? optimizedOrder.size() - 1 : optimizedOrder.size();
        final List<Stop> reorderedPendingStops = new ArrayList<>(pendingEnd - pendingStart);
        for (int i = pendingStart; i < pendingEnd; i++) {
            reorderedPendingStops.add(plan.subRouteStops.get(optimizedOrder.get(i)));
        }
        return Optional.of(plan.buildRouteWithPendingStops(reorderedPendingStops));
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
        return optimizeStopOrder(
                distancesMeters,
                fixStart,
                fixDestination,
                null,
                progressPercentageListener,
                isCanceled);
    }

    @NonNull
    static List<Integer> optimizeStopOrder(
            @NonNull final double[][] distancesMeters,
            final boolean fixStart,
            final boolean fixDestination,
            @Nullable final StopOrder[] stopOrders,
            @NonNull final Consumer<Integer> progressPercentageListener,
            @NonNull final BooleanSupplier isCanceled) {
        Objects.requireNonNull(distancesMeters, "distancesMeters");
        Objects.requireNonNull(progressPercentageListener, "progressPercentageListener");
        Objects.requireNonNull(isCanceled, "isCanceled");

        final int stopCount = distancesMeters.length;
        validateSquareMatrix(distancesMeters);
        if (stopOrders != null && stopOrders.length != stopCount) {
            throw new IllegalArgumentException(
                    "stopOrders length (" + stopOrders.length + ") must match stopCount (" + stopCount + ")");
        }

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
        boolean hasCustomStopOrders = false;
        for (int i = firstJobIndex; i < lastJobIndexExclusive; i++) {
            final StopOrder stopOrder =
                    stopOrders != null && stopOrders[i] != null ? stopOrders[i] : StopOrder.AUTO;
            if (stopOrder != StopOrder.AUTO) {
                hasCustomStopOrders = true;
            }
            final Service service =
                    Service.Builder.newInstance(String.valueOf(i))
                            .setLocation(locationFor(i))
                            .setUserData(stopOrder)
                            .build();
            problemBuilder.addJob(service);
        }

        final VehicleRoutingProblem problem = problemBuilder.build();
        final Jsprit.Builder algorithmBuilder =
                Jsprit.Builder.newInstance(problem)
                        .setProperty(Jsprit.Parameter.THREADS, "1");
        if (hasCustomStopOrders) {
            final StateManager stateManager = new StateManager(problem);
            final ConstraintManager constraintManager = new ConstraintManager(problem, stateManager);
            constraintManager.addConstraint(
                    new StopOrderConstraint(),
                    ConstraintManager.Priority.CRITICAL);
            algorithmBuilder.setStateAndConstraintManager(stateManager, constraintManager);
        }
        final VehicleRoutingAlgorithm algorithm = algorithmBuilder.buildAlgorithm();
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
