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

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;
import de.deliveryroutenavigator.organicmaps.routing.StopOrder;
import de.deliveryroutenavigator.organicmaps.routing.StopRole;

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
    public void saveActiveRoute_persistsUpdatesAndKeepsRouteWhenStopsCleared() {
        final List<RouteStopEntity> initialStops = List.of(
                new RouteStopEntity(0L, 0, true, "Mein Standort", "", "", 48.50, 9.00, DeliveryStatus.PENDING, StopRole.START),
                new RouteStopEntity(0L, 1, false, "Stop A", "Bäckerei", "Hauptstr. 1", 48.52, 9.05, DeliveryStatus.PENDING, StopRole.STOP));

        routeDao.saveActiveRoute(initialStops, "Di., 29. Dez.", 1_000L);

        final RouteEntity activeRoute = routeDao.getActiveRoute();
        assertNotNull(activeRoute);
        assertEquals("Di., 29. Dez.", activeRoute.name);
        final List<RouteStopEntity> loaded = routeDao.getActiveRouteStops();
        assertEquals(2, loaded.size());
        assertEquals("Mein Standort", loaded.get(0).title);
        assertEquals("Stop A", loaded.get(1).title);

        routeDao.updateActiveRouteStopDeliveryStatus(1, DeliveryStatus.DELIVERED, 2_000L);
        assertEquals(DeliveryStatus.DELIVERED, routeDao.getActiveRouteStops().get(1).deliveryStatus);

        routeDao.updateActiveRouteStopOrder(1, StopOrder.FIRST, 2_500L);
        assertEquals(StopOrder.FIRST, routeDao.getActiveRouteStops().get(1).stopOrder);

        routeDao.saveActiveRoute(List.of(), "Ignored", 3_000L);
        final RouteEntity stillActive = routeDao.getActiveRoute();
        assertNotNull(stillActive);
        assertEquals(activeRoute.id, stillActive.id);
        assertTrue(routeDao.getActiveRouteStops().isEmpty());
        assertTrue(routeDao.getStopsForRoute(activeRoute.id).isEmpty());
    }

    @Test
    public void multipleRoutes_createRenameSwitchCleanly() {
        final long route1Id = routeDao.createRoute("Tour Nord", 1_000L);
        routeDao.insertStops(List.of(
                new RouteStopEntity(route1Id, 0, false, "Nord 1", "", "Addr N1", 48.60, 9.10, DeliveryStatus.DELIVERED, StopRole.STOP)));

        final long route2Id = routeDao.createRoute("Tour Süd", 2_000L);
        routeDao.insertStops(List.of(
                new RouteStopEntity(route2Id, 0, true, "Start", "", "", 48.40, 8.90, DeliveryStatus.PENDING, StopRole.START),
                new RouteStopEntity(route2Id, 1, false, "Süd 1", "", "Addr S1", 48.41, 8.91, DeliveryStatus.NOT_DELIVERED, StopRole.STOP)));

        assertEquals(2, routeDao.getAllRoutesWithStops().size());
        assertEquals(route2Id, routeDao.getActiveRoute().id);

        routeDao.updateRouteName(route1Id, "Tour Nord Ost", 2_500L);
        assertEquals("Tour Nord Ost", routeDao.getRouteById(route1Id).name);

        final List<RouteStopEntity> switchedStops = routeDao.switchActiveRoute(route1Id, 3_000L);
        assertEquals(route1Id, routeDao.getActiveRoute().id);
        assertEquals(1, switchedStops.size());
        assertEquals("Nord 1", switchedStops.get(0).title);
        assertEquals(DeliveryStatus.DELIVERED, switchedStops.get(0).deliveryStatus);
    }

    @Test
    public void duplicateRoute_copiesAllOrOnlyOpenStopsWithResetStatus() {
        final long sourceId = routeDao.createRoute("Stammtour", 1_000L);
        routeDao.insertStops(List.of(
                new RouteStopEntity(sourceId, 0, false, "Depot", "", "Depotweg 1", 48.50, 9.00, DeliveryStatus.DELIVERED, StopRole.START, StopOrder.AUTO),
                new RouteStopEntity(sourceId, 1, false, "Kunde 1", "", "Str 1", 48.51, 9.01, DeliveryStatus.DELIVERED, StopRole.STOP, StopOrder.FIRST),
                new RouteStopEntity(sourceId, 2, false, "Kunde 2", "", "Str 2", 48.52, 9.02, DeliveryStatus.NOT_DELIVERED, StopRole.STOP, StopOrder.AUTO),
                new RouteStopEntity(sourceId, 3, false, "Kunde 3", "", "Str 3", 48.53, 9.03, DeliveryStatus.PENDING, StopRole.STOP, StopOrder.LAST),
                new RouteStopEntity(sourceId, 4, false, "Ziel", "", "Depotweg 1", 48.50, 9.00, DeliveryStatus.DELIVERED, StopRole.END, StopOrder.AUTO)));

        final long fullCopyId = routeDao.duplicateRoute(sourceId, "Stammtour (Kopie)", false, 2_000L);
        assertEquals(fullCopyId, routeDao.getActiveRoute().id);
        final List<RouteStopEntity> fullCopyStops = routeDao.getStopsForRoute(fullCopyId);
        assertEquals(5, fullCopyStops.size());
        assertEquals(StopOrder.FIRST, fullCopyStops.get(1).stopOrder);
        assertEquals(StopOrder.AUTO, fullCopyStops.get(2).stopOrder);
        assertEquals(StopOrder.LAST, fullCopyStops.get(3).stopOrder);
        for (int i = 0; i < fullCopyStops.size(); i++) {
            assertEquals(i, fullCopyStops.get(i).position);
            assertEquals(DeliveryStatus.PENDING, fullCopyStops.get(i).deliveryStatus);
        }

        final long openOnlyId = routeDao.duplicateRoute(sourceId, "Stammtour (Offen)", true, 3_000L);
        assertEquals(openOnlyId, routeDao.getActiveRoute().id);
        final List<RouteStopEntity> openStops = routeDao.getStopsForRoute(openOnlyId);
        assertEquals(4, openStops.size());
        assertEquals("Depot", openStops.get(0).title);
        assertEquals(StopRole.START, openStops.get(0).stopRole);
        assertEquals("Kunde 2", openStops.get(1).title);
        assertEquals(StopOrder.AUTO, openStops.get(1).stopOrder);
        assertEquals("Kunde 3", openStops.get(2).title);
        assertEquals(StopOrder.LAST, openStops.get(2).stopOrder);
        assertEquals("Ziel", openStops.get(3).title);
        assertEquals(StopRole.END, openStops.get(3).stopRole);
        for (int i = 0; i < openStops.size(); i++) {
            assertEquals(i, openStops.get(i).position);
            assertEquals(DeliveryStatus.PENDING, openStops.get(i).deliveryStatus);
        }
    }

    @Test
    public void deleteRouteAndEnsureActive_switchesToFallbackWhenActiveDeleted() {
        final long route1Id = routeDao.createRoute("Route 1", 1_000L);
        routeDao.insertStops(List.of(
                new RouteStopEntity(route1Id, 0, false, "Stop 1", "", "Addr 1", 48.50, 9.00, DeliveryStatus.PENDING, StopRole.STOP)));
        final long route2Id = routeDao.createRoute("Route 2", 2_000L);
        routeDao.insertStops(List.of(
                new RouteStopEntity(route2Id, 0, false, "Stop 2", "", "Addr 2", 48.51, 9.01, DeliveryStatus.PENDING, StopRole.STOP)));
        final long route3Id = routeDao.createRoute("Route 3", 3_000L);

        // Deleting an inactive route keeps route 3 active
        final RouteDao.DeleteRouteOutcome inactiveDelete =
                routeDao.deleteRouteAndEnsureActive(route1Id, 4_000L);
        assertFalse(inactiveDelete.activeRouteChanged());
        assertEquals(route3Id, routeDao.getActiveRoute().id);

        // Deleting active route 3 activates fallback route 2
        final RouteDao.DeleteRouteOutcome activeDelete =
                routeDao.deleteRouteAndEnsureActive(route3Id, 5_000L);
        assertTrue(activeDelete.activeRouteChanged());
        assertEquals(route2Id, routeDao.getActiveRoute().id);
        assertEquals(1, activeDelete.activeStops().size());
        assertEquals("Stop 2", activeDelete.activeStops().get(0).title);

        // Deleting the last route leaves no active route
        final RouteDao.DeleteRouteOutcome lastDelete =
                routeDao.deleteRouteAndEnsureActive(route2Id, 6_000L);
        assertTrue(lastDelete.activeRouteChanged());
        assertNull(routeDao.getActiveRoute());
        assertTrue(lastDelete.activeStops().isEmpty());
        assertNull(lastDelete.activeSortedSignature());
    }

    @Test
    public void sortedSignature_persistsAcrossEditsSwitchesAndDuplication() {
        final List<RouteStopEntity> stops = List.of(
                new RouteStopEntity(0L, 0, false, "Start", "", "Str 0", 48.50, 9.00, DeliveryStatus.PENDING, StopRole.START),
                new RouteStopEntity(0L, 1, false, "Stop A", "", "Str 1", 48.51, 9.01, DeliveryStatus.PENDING, StopRole.STOP),
                new RouteStopEntity(0L, 2, false, "Stop B", "", "Str 2", 48.52, 9.02, DeliveryStatus.PENDING, StopRole.STOP));

        routeDao.saveSortedActiveRoute(stops, "Sortierte Tour", "sig-v1", 1_000L);
        final RouteEntity sortedRoute = routeDao.getActiveRoute();
        assertNotNull(sortedRoute);
        assertEquals("sig-v1", sortedRoute.sortedSignature);
        assertEquals("sig-v1", routeDao.getActiveRouteSnapshot().sortedSignature());

        // Subsequent stop order edit or stop replacement keeps the original sorted signature
        routeDao.updateActiveRouteStopOrder(1, StopOrder.LAST, 1_500L);
        assertEquals("sig-v1", routeDao.getActiveRouteSnapshot().sortedSignature());

        final List<RouteStopEntity> editedStops = List.of(
                new RouteStopEntity(0L, 0, false, "Start", "", "Str 0", 48.50, 9.00, DeliveryStatus.PENDING, StopRole.START),
                new RouteStopEntity(0L, 1, false, "Stop A neu", "", "Str 1b", 48.55, 9.05, DeliveryStatus.PENDING, StopRole.STOP),
                new RouteStopEntity(0L, 2, false, "Stop B", "", "Str 2", 48.52, 9.02, DeliveryStatus.DELIVERED, StopRole.STOP));
        routeDao.saveActiveRoute(editedStops, "Ignored", 2_000L);
        assertEquals("sig-v1", routeDao.getActiveRouteSnapshot().sortedSignature());

        // Full duplicate preserves sorted signature; open-only duplicate clears it
        final long fullCopyId = routeDao.duplicateRoute(sortedRoute.id, "Kopie", false, 2_500L);
        assertEquals("sig-v1", routeDao.getRouteSnapshot(fullCopyId).sortedSignature());

        final long openCopyId = routeDao.duplicateRoute(sortedRoute.id, "Offen", true, 3_000L);
        assertNull(routeDao.getRouteSnapshot(openCopyId).sortedSignature());

        // Switching back returns original sorted signature
        final RouteDao.ActiveRouteSnapshot switchedBack =
                routeDao.switchActiveRouteSnapshot(sortedRoute.id, 3_500L);
        assertEquals("sig-v1", switchedBack.sortedSignature());

        // Clearing all stops resets sorted signature to null
        routeDao.saveActiveRoute(List.of(), "Ignored", 4_000L);
        assertNull(routeDao.getActiveRouteSnapshot().sortedSignature());
    }
}
