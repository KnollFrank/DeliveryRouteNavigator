package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

public class RouteConvertersTest {

    @Test
    public void deliveryStatus_roundTripsAllValues() {
        for (final DeliveryStatus status : DeliveryStatus.values()) {
            assertEquals(status, RouteConverters.toDeliveryStatus(RouteConverters.fromDeliveryStatus(status)));
        }
    }

    @Test
    public void fromDeliveryStatus_nullDefaultsToPending() {
        assertEquals("PENDING", RouteConverters.fromDeliveryStatus(null));
    }

    @Test
    public void toDeliveryStatus_nullEmptyOrUnknownFallsBackToPending() {
        assertEquals(DeliveryStatus.PENDING, RouteConverters.toDeliveryStatus(null));
        assertEquals(DeliveryStatus.PENDING, RouteConverters.toDeliveryStatus(""));
        assertEquals(DeliveryStatus.PENDING, RouteConverters.toDeliveryStatus("UNKNOWN_STATUS"));
    }

    @Test
    public void stopRole_roundTripsAllValues() {
        for (final StopRole role : StopRole.values()) {
            assertEquals(role, RouteConverters.toStopRole(RouteConverters.fromStopRole(role)));
        }
    }

    @Test
    public void fromStopRole_nullDefaultsToStop() {
        assertEquals("STOP", RouteConverters.fromStopRole(null));
    }

    @Test
    public void toStopRole_nullEmptyOrUnknownFallsBackToStop() {
        assertEquals(StopRole.STOP, RouteConverters.toStopRole(null));
        assertEquals(StopRole.STOP, RouteConverters.toStopRole(""));
        assertEquals(StopRole.STOP, RouteConverters.toStopRole("UNKNOWN_ROLE"));
    }

    @Test
    public void stopOrder_roundTripsAllValues() {
        for (final StopOrder order : StopOrder.values()) {
            assertEquals(order, RouteConverters.toStopOrder(RouteConverters.fromStopOrder(order)));
        }
    }

    @Test
    public void fromStopOrder_nullDefaultsToAuto() {
        assertEquals("AUTO", RouteConverters.fromStopOrder(null));
    }

    @Test
    public void toStopOrder_nullEmptyOrUnknownFallsBackToAuto() {
        assertEquals(StopOrder.AUTO, RouteConverters.toStopOrder(null));
        assertEquals(StopOrder.AUTO, RouteConverters.toStopOrder(""));
        assertEquals(StopOrder.AUTO, RouteConverters.toStopOrder("UNKNOWN_ORDER"));
    }
}
