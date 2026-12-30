package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.Map;

import app.organicmaps.sdk.location.LatLon;

@RunWith(AndroidJUnit4.class)
public class RoadLegCacheDaoTest {

    private RouteDatabase database;
    private RoadLegCacheDao dao;

    @Before
    public void setUp() {
        final Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, RouteDatabase.class).build();
        dao = database.roadLegCacheDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void upsertPreservingPolylines_keepsExistingPolylineWhenDistanceOnlyWriteArrives() {
        final RoadLegKey key = RoadLegKey.of(new LatLon(48.50, 9.00), new LatLon(48.51, 9.01), RoadLegKey.ROUTER_VEHICLE);
        final byte[] polyBlob = PolylineBlobCodec.encode(List.of(new LatLon(48.50, 9.00), new LatLon(48.51, 9.01)));
        assertNotNull(polyBlob);

        dao.upsertPreservingPolylines(
                List.of(new RoadLegCacheEntity(key, 1234.5, 90.0, polyBlob, 1_000L)),
                100);

        // Distance-only write (null polyline) must NOT wipe the stored polyline
        dao.upsertPreservingPolylines(
                List.of(new RoadLegCacheEntity(key, 1234.5, 90.0, null, 2_000L)),
                100);

        final Map<RoadLegKey, RoadLegCacheEntity> found = dao.findLegsAndTouch(List.of(key), 3_000L);
        assertEquals(1, found.size());
        final RoadLegCacheEntity entity = found.get(key);
        assertNotNull(entity);
        assertEquals(1234.5, entity.distanceMeters, 1e-6);
        assertNotNull(entity.polylineBlob);
        assertEquals(2, PolylineBlobCodec.decode(entity.polylineBlob).size());
        assertEquals(3_000L, entity.lastUsedAt);
    }

    @Test
    public void syncMwmFingerprint_clearsLegsOnlyWhenFingerprintChanges() {
        final RoadLegKey key = RoadLegKey.of(new LatLon(48.50, 9.00), new LatLon(48.52, 9.02), RoadLegKey.ROUTER_VEHICLE);
        assertFalse(dao.syncMwmFingerprint("fp-v1", 1_000L));

        dao.upsertPreservingPolylines(
                List.of(new RoadLegCacheEntity(key, 2000.0, 120.0, null, 1_500L)),
                100);
        assertEquals(1, dao.countLegs());

        // Same fingerprint -> keeps cache
        assertFalse(dao.syncMwmFingerprint("fp-v1", 2_000L));
        assertEquals(1, dao.countLegs());

        // Changed fingerprint -> clears cache
        assertTrue(dao.syncMwmFingerprint("fp-v2", 3_000L));
        assertEquals(0, dao.countLegs());
        assertEquals("fp-v2", dao.getMeta().mwmFingerprint);
    }

    @Test
    public void lruEviction_removesOldestEntriesBeyondLimit() {
        final RoadLegKey k1 = RoadLegKey.of(new LatLon(48.01, 9.00), new LatLon(48.02, 9.00), RoadLegKey.ROUTER_VEHICLE);
        final RoadLegKey k2 = RoadLegKey.of(new LatLon(48.02, 9.00), new LatLon(48.03, 9.00), RoadLegKey.ROUTER_VEHICLE);
        final RoadLegKey k3 = RoadLegKey.of(new LatLon(48.03, 9.00), new LatLon(48.04, 9.00), RoadLegKey.ROUTER_VEHICLE);

        dao.upsertPreservingPolylines(
                List.of(
                        new RoadLegCacheEntity(k1, 100.0, 10.0, null, 1_000L),
                        new RoadLegCacheEntity(k2, 200.0, 20.0, null, 2_000L)),
                2);
        // Touch k1 so k2 becomes the oldest
        dao.findLegsAndTouch(List.of(k1), 5_000L);

        // Insert k3 with maxEntries = 2 -> k2 should be evicted, k1 and k3 retained
        dao.upsertPreservingPolylines(
                List.of(new RoadLegCacheEntity(k3, 300.0, 30.0, null, 6_000L)),
                2);

        assertEquals(2, dao.countLegs());
        assertNotNull(dao.findLeg(k1.fromLatE6(), k1.fromLonE6(), k1.toLatE6(), k1.toLonE6(), k1.routerType()));
        assertNull(dao.findLeg(k2.fromLatE6(), k2.fromLonE6(), k2.toLatE6(), k2.toLonE6(), k2.routerType()));
        assertNotNull(dao.findLeg(k3.fromLatE6(), k3.fromLonE6(), k3.toLatE6(), k3.toLonE6(), k3.routerType()));
    }
}
