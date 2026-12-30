package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

import app.organicmaps.sdk.location.LatLon;

public class PolylineBlobCodecTest {

    @Test
    public void nullPolyline_encodesAndDecodesAsNull() {
        assertNull(PolylineBlobCodec.encode(null));
        assertNull(PolylineBlobCodec.decode(null));
    }

    @Test
    public void emptyPolyline_distinctFromNullAndRoundTrips() {
        final byte[] blob = PolylineBlobCodec.encode(List.of());
        assertNotNull(blob);
        final List<LatLon> decoded = PolylineBlobCodec.decode(blob);
        assertNotNull(decoded);
        assertTrue(decoded.isEmpty());
    }

    @Test
    public void multiPointPolyline_roundTripsWithHighPrecision() {
        final List<LatLon> original = List.of(
                new LatLon(48.7758459, 9.1829321),
                new LatLon(48.7761234, 9.1834567),
                new LatLon(48.7740001, 9.1801112),
                new LatLon(-33.8688197, 151.2092955),
                new LatLon(40.7127753, -74.0059728));

        final byte[] blob = PolylineBlobCodec.encode(original);
        assertNotNull(blob);
        final List<LatLon> decoded = PolylineBlobCodec.decode(blob);
        assertNotNull(decoded);
        assertEquals(original.size(), decoded.size());
        for (int i = 0; i < original.size(); i++) {
            assertEquals(original.get(i).lat(), decoded.get(i).lat(), 1e-7);
            assertEquals(original.get(i).lon(), decoded.get(i).lon(), 1e-7);
        }
    }

    @Test
    public void corruptedOrUnsupportedBlob_returnsNull() {
        assertNull(PolylineBlobCodec.decode(new byte[0]));
        assertNull(PolylineBlobCodec.decode(new byte[] {1}));
        assertNull(PolylineBlobCodec.decode(new byte[] {99, 0}));
        // Version 1, count 2, truncated data
        assertNull(PolylineBlobCodec.decode(new byte[] {1, 2, 10}));
    }
}
