package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class RouteSortFingerprintTest {

    @Test
    public void evaluate_returnsUnsortedWhenSignatureMissingOrRouteEmpty() {
        final Route route = sampleRoute();
        final String signature = RouteSortFingerprint.of(route);

        assertEquals(RouteSortState.UNSORTED, RouteSortFingerprint.evaluate(route, null));
        assertEquals(RouteSortState.UNSORTED, RouteSortFingerprint.evaluate(route, ""));
        assertEquals(RouteSortState.UNSORTED, RouteSortFingerprint.evaluate(Route.empty(), signature));
    }

    @Test
    public void evaluate_staysSortedWhenDeliveryStatusChanges() {
        final Route sorted = sampleRoute();
        final String signature = RouteSortFingerprint.of(sorted);

        final Route afterDeliveries = sorted
                .withStopDeliveryStatus(1, DeliveryStatus.DELIVERED)
                .withStopDeliveryStatus(2, DeliveryStatus.NOT_DELIVERED);

        assertEquals(RouteSortState.SORTED, RouteSortFingerprint.evaluate(sorted, signature));
        assertEquals(RouteSortState.SORTED, RouteSortFingerprint.evaluate(afterDeliveries, signature));
    }

    @Test
    public void evaluate_needsResortWhenStopOrderChanges_andRevertsWhenUndone() {
        final Route sorted = sampleRoute();
        final String signature = RouteSortFingerprint.of(sorted);

        final Route changedOrder = sorted.withStopOrder(1, StopOrder.LAST);
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(changedOrder, signature));

        final Route revertedOrder = changedOrder.withStopOrder(1, StopOrder.FIRST);
        assertEquals(RouteSortState.SORTED, RouteSortFingerprint.evaluate(revertedOrder, signature));
    }

    @Test
    public void evaluate_needsResortWhenStopAddressCoordinatesChange() {
        final Route sorted = sampleRoute();
        final String signature = RouteSortFingerprint.of(sorted);

        final Stop movedStop = sorted.stops().get(2)
                .withMapObject(createPlace("Neue Adresse", 48.550, 9.120));
        final Route editedRoute = sorted.withStop(2, movedStop);

        assertNotEquals(signature, RouteSortFingerprint.of(editedRoute));
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(editedRoute, signature));
    }

    @Test
    public void evaluate_needsResortWhenStopsAddedRemovedOrManuallyReordered() {
        final Route sorted = sampleRoute();
        final String signature = RouteSortFingerprint.of(sorted);

        final Route withExtraStop = sorted.withAddedDeliveryStop(
                new Stop(createPlace("Stop C", 48.540, 9.040)));
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(withExtraStop, signature));

        final Route withRemovedStop = sorted.withoutStop(2);
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(withRemovedStop, signature));

        final List<Stop> swapped = List.of(
                sorted.deliveryStops().get(1),
                sorted.deliveryStops().get(0));
        final Route reordered = sorted.withDeliveryStops(swapped);
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(reordered, signature));
    }

    @Test
    public void evaluate_needsResortWhenStartOrEndChanges() {
        final Route sorted = sampleRoute();
        final String signature = RouteSortFingerprint.of(sorted);

        final Route withoutStart = sorted.withStart(null);
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(withoutStart, signature));

        final Route movedStart = sorted.withStart(new Stop(createPlace("Depot 2", 48.490, 8.990)));
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(movedStart, signature));

        final Route withoutEnd = sorted.withEnd(null);
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(withoutEnd, signature));

        final Route movedEnd = sorted.withEnd(new Stop(createPlace("Ziel 2", 48.600, 9.200)));
        assertEquals(RouteSortState.NEEDS_RESORT, RouteSortFingerprint.evaluate(movedEnd, signature));
    }

    @Test
    public void evaluate_needsResortWhenTimeWindowStartTimeOrServiceDurationChanges_andReverts() {
        final Route sorted = sampleRoute().withPlannedStartMinuteOfDay(8 * 60);
        final int defaultDuration = 120;
        final String signature = RouteSortFingerprint.of(sorted, defaultDuration);

        // Changing planned start time triggers NEEDS_RESORT
        final Route laterStart = sorted.withPlannedStartMinuteOfDay(9 * 60);
        assertEquals(RouteSortState.NEEDS_RESORT,
                RouteSortFingerprint.evaluate(laterStart, signature, defaultDuration));
        assertEquals(RouteSortState.SORTED,
                RouteSortFingerprint.evaluate(laterStart.withPlannedStartMinuteOfDay(8 * 60), signature, defaultDuration));

        // Changing a stop's time window triggers NEEDS_RESORT
        final Route withTw = sorted.withStopTimeWindow(1, 9 * 60, 10 * 60);
        assertEquals(RouteSortState.NEEDS_RESORT,
                RouteSortFingerprint.evaluate(withTw, signature, defaultDuration));
        assertEquals(RouteSortState.SORTED,
                RouteSortFingerprint.evaluate(withTw.withStopTimeWindow(1, null, null), signature, defaultDuration));

        // Changing a stop's individual service duration triggers NEEDS_RESORT
        final Route withCustomDuration = sorted.withStopServiceDurationSeconds(2, 300);
        assertEquals(RouteSortState.NEEDS_RESORT,
                RouteSortFingerprint.evaluate(withCustomDuration, signature, defaultDuration));
        assertEquals(RouteSortState.SORTED,
                RouteSortFingerprint.evaluate(withCustomDuration.withStopServiceDurationSeconds(2, null), signature, defaultDuration));

        // Setting individual duration equal to default duration keeps effective duration identical -> SORTED
        final Route explicitDefaultDuration = sorted.withStopServiceDurationSeconds(2, defaultDuration);
        assertEquals(RouteSortState.SORTED,
                RouteSortFingerprint.evaluate(explicitDefaultDuration, signature, defaultDuration));

        // Changing global default stop duration affects stops without custom override -> NEEDS_RESORT
        assertEquals(RouteSortState.NEEDS_RESORT,
                RouteSortFingerprint.evaluate(sorted, signature, 300));
    }

    private static Route sampleRoute() {
        return new Route(
                new Stop(createPlace("Start", 48.500, 9.000)),
                List.of(
                        new Stop(createPlace("Stop A", 48.510, 9.010), DeliveryStatus.PENDING, StopOrder.FIRST),
                        new Stop(createPlace("Stop B", 48.520, 9.020), DeliveryStatus.PENDING, StopOrder.AUTO)),
                new Stop(createPlace("Ziel", 48.530, 9.030)));
    }

    private static MapObject createPlace(final String title, final double lat, final double lon) {
        return MapObject.createMapObject(MapObject.SEARCH, title, "", lat, lon);
    }
}
