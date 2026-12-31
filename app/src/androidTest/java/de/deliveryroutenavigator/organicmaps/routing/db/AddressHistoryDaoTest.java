package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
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

@RunWith(AndroidJUnit4.class)
public class AddressHistoryDaoTest {

    private RouteDatabase database;
    private AddressHistoryDao dao;

    @Before
    public void setUp() {
        final Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, RouteDatabase.class).build();
        dao = database.addressHistoryDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void recordAndTrim_ordersMostRecentFirstDeduplicatesAndTrimsOldest() {
        dao.recordAndTrim(
                new AddressHistoryEntity("burgstraße 14|tübingen", "Burgstraße 14", "", "Tübingen", 48.50, 9.00, 1_000L),
                2);
        dao.recordAndTrim(
                new AddressHistoryEntity("zehntscheuerweg 5|tübingen", "Zehntscheuerweg 5", "", "Tübingen", 48.51, 9.01, 2_000L),
                2);
        // Re-recording an existing entry updates its timestamp and moves it to the top.
        dao.recordAndTrim(
                new AddressHistoryEntity("burgstraße 14|tübingen", "Burgstraße 14", "", "Tübingen", 48.50, 9.00, 3_000L),
                2);

        List<AddressHistoryEntity> recent = dao.getRecent(10);
        assertEquals(2, recent.size());
        assertEquals("Burgstraße 14", recent.get(0).title);
        assertEquals("Zehntscheuerweg 5", recent.get(1).title);

        // Adding a 3rd entry trims the oldest ("Zehntscheuerweg 5") because maxEntries == 2.
        dao.recordAndTrim(
                new AddressHistoryEntity("leipziger straße 7|rottenburg", "Leipziger Straße 7", "", "Rottenburg", 48.47, 8.93, 4_000L),
                2);

        recent = dao.getRecent(10);
        assertEquals(2, recent.size());
        assertEquals("Leipziger Straße 7", recent.get(0).title);
        assertEquals("Burgstraße 14", recent.get(1).title);

        dao.deleteByKey("burgstraße 14|tübingen");
        recent = dao.getRecent(10);
        assertEquals(1, recent.size());
        assertEquals("Leipziger Straße 7", recent.get(0).title);

        dao.deleteByKey("leipziger straße 7|rottenburg");
        assertTrue(dao.getRecent(10).isEmpty());
    }
}
