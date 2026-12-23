package de.deliveryroutenavigator.organicmaps.routing.db;

import static org.junit.Assert.assertEquals;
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

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;

@RunWith(AndroidJUnit4.class)
public class RouteDaoTest {

    private RouteDatabase database;
    private RouteDao routeDao;

    @Before
    public void setUp() {
        final Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, RouteDatabase.class).build();
        routeDao = database.routeDao();
    }

    @After
    public void tearDown() {
        database.close();
    }

    @Test
    public void saveActiveRoute_persistsUpdatesAndDeletesWhenCleared() {
        final List<RouteStopEntity> initialStops = List.of(
                new RouteStopEntity(0L, 0, true, "Mein Standort", "", "", 48.50, 9.00, DeliveryStatus.PENDING),
                new RouteStopEntity(0L, 1, false, "Stop A", "Bäckerei", "Hauptstr. 1", 48.52, 9.05, DeliveryStatus.PENDING));

        routeDao.saveActiveRoute(initialStops, 1_000L);

        final RouteEntity activeRoute = routeDao.getActiveRoute();
        assertNotNull(activeRoute);
        final List<RouteStopEntity> loaded = routeDao.getActiveRouteStops();
        assertEquals(2, loaded.size());
        assertEquals("Mein Standort", loaded.get(0).title);
        assertEquals("Stop A", loaded.get(1).title);

        routeDao.updateActiveRouteStopDeliveryStatus(1, DeliveryStatus.DELIVERED, 2_000L);
        assertEquals(DeliveryStatus.DELIVERED, routeDao.getActiveRouteStops().get(1).deliveryStatus);

        routeDao.saveActiveRoute(List.of(), 3_000L);
        assertNull(routeDao.getActiveRoute());
        assertTrue(routeDao.getActiveRouteStops().isEmpty());
        assertTrue(routeDao.getStopsForRoute(activeRoute.id).isEmpty());
    }

    @Test
    public void multipleRoutes_coexistAndSwitchActiveCleanly() {
        final long route1Id = routeDao.insertRoute(new RouteEntity("Tour Nord", 1_000L, 1_000L, false));
        routeDao.insertStops(List.of(
                new RouteStopEntity(route1Id, 0, false, "Nord 1", "", "Addr N1", 48.60, 9.10, DeliveryStatus.DELIVERED)));

        final long route2Id = routeDao.insertRoute(new RouteEntity("Tour Süd", 2_000L, 2_000L, true));
        routeDao.insertStops(List.of(
                new RouteStopEntity(route2Id, 0, true, "Start", "", "", 48.40, 8.90, DeliveryStatus.PENDING),
                new RouteStopEntity(route2Id, 1, false, "Süd 1", "", "Addr S1", 48.41, 8.91, DeliveryStatus.NOT_DELIVERED)));

        assertEquals(2, routeDao.getAllRoutesWithStops().size());
        assertEquals(2, routeDao.getActiveRouteStops().size());
        assertEquals("Süd 1", routeDao.getActiveRouteStops().get(1).title);

        routeDao.setActiveRoute(route1Id, 3_000L);

        final RouteEntity active = routeDao.getActiveRoute();
        assertNotNull(active);
        assertEquals(route1Id, active.id);
        final List<RouteStopEntity> activeStops = routeDao.getActiveRouteStops();
        assertEquals(1, activeStops.size());
        assertEquals("Nord 1", activeStops.get(0).title);
        assertEquals(DeliveryStatus.DELIVERED, activeStops.get(0).deliveryStatus);

        final RouteWithStops route2WithStops = routeDao.getRouteWithStops(route2Id);
        assertNotNull(route2WithStops);
        assertEquals(2, route2WithStops.stops.size());
    }
}
