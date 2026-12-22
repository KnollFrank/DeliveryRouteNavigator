package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class RouteDeliveryStatusTest {

    @Test
    public void newStop_defaultsToPending() {
        final Stop stop = new Stop(createTestMapObject("Hauptstraße 1"));

        assertEquals(DeliveryStatus.PENDING, stop.deliveryStatus());
    }

    @Test
    public void stopWithDeliveryStatus_returnsUpdatedCopyWithoutMutatingOriginal() {
        final Stop original = new Stop(createTestMapObject("Hauptstraße 1"));

        final Stop delivered = original.withDeliveryStatus(DeliveryStatus.DELIVERED);
        final Stop notDelivered = delivered.withDeliveryStatus(DeliveryStatus.NOT_DELIVERED);

        assertEquals(DeliveryStatus.PENDING, original.deliveryStatus());
        assertEquals(DeliveryStatus.DELIVERED, delivered.deliveryStatus());
        assertEquals(DeliveryStatus.NOT_DELIVERED, notDelivered.deliveryStatus());
        assertSame(original.mapObject(), delivered.mapObject());
        assertSame(original.mapObject(), notDelivered.mapObject());
    }

    @Test
    public void routeWithStopDeliveryStatus_updatesOnlyTargetStop() {
        final Route route =
                new Route(
                        List.of(
                                new Stop(createTestMapObject("Start")),
                                new Stop(createTestMapObject("Stop A")),
                                new Stop(createTestMapObject("Stop B"))));

        final Route afterFirstDelivery = route.withStopDeliveryStatus(1, DeliveryStatus.DELIVERED);
        final Route afterSecondDelivery = afterFirstDelivery.withStopDeliveryStatus(2, DeliveryStatus.NOT_DELIVERED);

        assertEquals(DeliveryStatus.PENDING, afterSecondDelivery.stops().get(0).deliveryStatus());
        assertEquals(DeliveryStatus.DELIVERED, afterSecondDelivery.stops().get(1).deliveryStatus());
        assertEquals(DeliveryStatus.NOT_DELIVERED, afterSecondDelivery.stops().get(2).deliveryStatus());
        assertEquals(DeliveryStatus.PENDING, route.stops().get(1).deliveryStatus());
    }

    @Test
    public void routeWithStopDeliveryStatus_outOfBoundsIndexReturnsSameRoute() {
        final Route route = new Route(List.of(new Stop(createTestMapObject("Start"))));

        assertSame(route, route.withStopDeliveryStatus(-1, DeliveryStatus.DELIVERED));
        assertSame(route, route.withStopDeliveryStatus(1, DeliveryStatus.DELIVERED));
    }

    private static MapObject createTestMapObject(final String title) {
        return MapObject.createMapObject(MapObject.SEARCH, title, "", 48.477, 8.934);
    }
}
