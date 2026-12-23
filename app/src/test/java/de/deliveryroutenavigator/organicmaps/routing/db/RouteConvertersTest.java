package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;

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
}
