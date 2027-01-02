package de.deliveryroutenavigator.organicmaps.routing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import app.organicmaps.sdk.bookmarks.data.MapObject;

public class RouteScheduleCalculatorTest {

    @Test
    public void resolveStartTimeSeconds_prefersPlannedStartOverNow() {
        final Route routeWithoutPlanned = new Route(null, List.of(), null);
        assertEquals(8 * 3600 + 15 * 60 + 30,
                RouteScheduleCalculator.resolveStartTimeSeconds(routeWithoutPlanned, 8 * 3600 + 15 * 60 + 30));

        final Route routeWithPlanned = routeWithoutPlanned.withPlannedStartMinuteOfDay(9 * 60 + 30);
        assertEquals(9 * 3600 + 30 * 60,
                RouteScheduleCalculator.resolveStartTimeSeconds(routeWithPlanned, 8 * 3600));

        // Clamps negative or out-of-day nowSecondsOfDay
        assertEquals(0, RouteScheduleCalculator.resolveStartTimeSeconds(routeWithoutPlanned, -100));
        assertEquals(24 * 3600 - 1, RouteScheduleCalculator.resolveStartTimeSeconds(routeWithoutPlanned, 25 * 3600));
    }

    @Test
    public void calculate_emptyAndSingleStopRoutes() {
        final Route empty = Route.empty().withPlannedStartMinuteOfDay(8 * 60);
        final RouteSchedule emptySchedule = RouteScheduleCalculator.calculate(empty, List.of(), 120, 0);
        assertNotNull(emptySchedule);
        assertEquals(8 * 3600, emptySchedule.startTimeSeconds(), 1e-6);
        assertEquals(8 * 3600, emptySchedule.endTimeSeconds(), 1e-6);
        assertEquals(0.0, emptySchedule.totalDurationSeconds(), 1e-6);
        assertTrue(emptySchedule.stopSchedules().isEmpty());

        final Stop delivery = createStop("Stop A", DeliveryStatus.PENDING, 9 * 60, 10 * 60, null);
        final Route singleDelivery = new Route(null, List.of(delivery), null, 8 * 60 + 30);
        final RouteSchedule singleSchedule = RouteScheduleCalculator.calculate(singleDelivery, List.of(), 180, 0);
        assertNotNull(singleSchedule);
        assertEquals(1, singleSchedule.stopSchedules().size());
        final RouteSchedule.StopSchedule s0 = singleSchedule.stopSchedule(0);
        assertNotNull(s0);
        assertEquals(8 * 3600 + 30 * 60, s0.arrivalSeconds(), 1e-6);
        assertEquals(30 * 60, s0.waitingSeconds(), 1e-6);
        assertTrue(s0.hasWaitingTime());
        assertEquals(9 * 3600, s0.serviceStartSeconds(), 1e-6);
        assertEquals(180, s0.serviceDurationSeconds());
        assertEquals(9 * 3600 + 180, s0.departureSeconds(), 1e-6);
        assertEquals(RouteSchedule.TimeWindowStatus.WAITING, s0.timeWindowStatus());
        assertNull(s0.drivingToNextSeconds());
    }

    @Test
    public void calculate_returnsNullWhenLegDurationsMissingOrInvalid() {
        final Route route = new Route(
                createStop("Start"),
                List.of(createStop("A"), createStop("B")),
                null,
                8 * 60);

        assertNull(RouteScheduleCalculator.calculate(route, null, 120, 0));
        assertNull(RouteScheduleCalculator.calculate(route, List.of(300.0), 120, 0));
        assertNull(RouteScheduleCalculator.calculate(route, Arrays.asList(300.0, null), 120, 0));
        assertNull(RouteScheduleCalculator.calculate(route, List.of(300.0, -5.0), 120, 0));
        assertNull(RouteScheduleCalculator.calculate(route, List.of(300.0, Double.NaN), 120, 0));
    }

    @Test
    public void calculate_propagatesDrivingWaitingServiceAndEvaluatesAllTimeWindowStatuses() {
        // Start at 08:00 (28800 s)
        // Leg 0->1: 10 min (600 s) -> arrive Stop1 at 08:10, TW 08:30-09:00 -> WAIT 20 min (1200 s),
        //   serviceStart 08:30, individual service 5 min (300 s) -> depart 08:35
        // Leg 1->2: 15 min (900 s) -> arrive Stop2 at 08:50, TW 08:45-09:15 -> ON_TIME,
        //   default service 2 min (120 s) -> depart 08:52
        // Leg 2->3: 20 min (1200 s) -> arrive Stop3 at 09:12, TW until 09:00 -> MISSED,
        //   individual service 0 s -> depart 09:12
        // Leg 3->4: 8 min (480 s) -> arrive End at 09:20, service 0 s -> end 09:20
        final Stop start = createStop("Depot");
        final Stop stop1 = createStop("Stop 1", DeliveryStatus.PENDING, 8 * 60 + 30, 9 * 60, 300);
        final Stop stop2 = createStop("Stop 2", DeliveryStatus.PENDING, 8 * 60 + 45, 9 * 60 + 15, null);
        final Stop stop3 = createStop("Stop 3", DeliveryStatus.PENDING, null, 9 * 60, 0);
        final Stop end = createStop("Depot End");

        final Route route = new Route(start, List.of(stop1, stop2, stop3), end, 8 * 60);
        final RouteSchedule schedule = RouteScheduleCalculator.calculate(
                route,
                List.of(600.0, 900.0, 1200.0, 480.0),
                120,
                7 * 3600);

        assertNotNull(schedule);
        assertEquals(8 * 3600, schedule.startTimeSeconds(), 1e-6);
        assertEquals(9 * 3600 + 20 * 60, schedule.endTimeSeconds(), 1e-6);
        assertEquals(80 * 60, schedule.totalDurationSeconds(), 1e-6);
        assertEquals(600.0 + 900.0 + 1200.0 + 480.0, schedule.totalDrivingSeconds(), 1e-6);
        assertEquals(1200.0, schedule.totalWaitingSeconds(), 1e-6);
        assertEquals(300.0 + 120.0 + 0.0, schedule.totalServiceSeconds(), 1e-6);
        assertEquals(1, schedule.missedTimeWindowCount());
        assertTrue(schedule.hasMissedTimeWindows());

        // Start (index 0): 0 service duration, NONE status
        final RouteSchedule.StopSchedule sStart = schedule.stopSchedule(0);
        assertNotNull(sStart);
        assertEquals(0, sStart.serviceDurationSeconds());
        assertEquals(RouteSchedule.TimeWindowStatus.NONE, sStart.timeWindowStatus());
        assertNotNull(sStart.drivingToNextSeconds());
        assertEquals(600.0, sStart.drivingToNextSeconds(), 1e-6);

        // Stop 1 (index 1): WAITING
        final RouteSchedule.StopSchedule s1 = schedule.stopSchedule(1);
        assertNotNull(s1);
        assertEquals(8 * 3600 + 10 * 60, s1.arrivalSeconds(), 1e-6);
        assertEquals(1200.0, s1.waitingSeconds(), 1e-6);
        assertTrue(s1.hasWaitingTime());
        assertEquals(8 * 3600 + 30 * 60, s1.serviceStartSeconds(), 1e-6);
        assertEquals(300, s1.serviceDurationSeconds());
        assertEquals(8 * 3600 + 35 * 60, s1.departureSeconds(), 1e-6);
        assertEquals(RouteSchedule.TimeWindowStatus.WAITING, s1.timeWindowStatus());
        assertFalse(s1.hasActiveTimeWindowWarning());
        assertNotNull(s1.drivingToNextSeconds());
        assertEquals(900.0, s1.drivingToNextSeconds(), 1e-6);

        // Stop 2 (index 2): ON_TIME
        final RouteSchedule.StopSchedule s2 = schedule.stopSchedule(2);
        assertNotNull(s2);
        assertEquals(8 * 3600 + 50 * 60, s2.arrivalSeconds(), 1e-6);
        assertEquals(0.0, s2.waitingSeconds(), 1e-6);
        assertFalse(s2.hasWaitingTime());
        assertEquals(120, s2.serviceDurationSeconds());
        assertEquals(8 * 3600 + 52 * 60, s2.departureSeconds(), 1e-6);
        assertEquals(RouteSchedule.TimeWindowStatus.ON_TIME, s2.timeWindowStatus());
        assertFalse(s2.hasActiveTimeWindowWarning());
        assertNotNull(s2.drivingToNextSeconds());
        assertEquals(1200.0, s2.drivingToNextSeconds(), 1e-6);

        // Stop 3 (index 3): MISSED (pending -> active warning)
        final RouteSchedule.StopSchedule s3 = schedule.stopSchedule(3);
        assertNotNull(s3);
        assertEquals(9 * 3600 + 12 * 60, s3.arrivalSeconds(), 1e-6);
        assertEquals(0, s3.serviceDurationSeconds());
        assertEquals(RouteSchedule.TimeWindowStatus.MISSED, s3.timeWindowStatus());
        assertTrue(s3.hasActiveTimeWindowWarning());
        assertNotNull(s3.drivingToNextSeconds());
        assertEquals(480.0, s3.drivingToNextSeconds(), 1e-6);

        // End (index 4): 0 service duration, null drivingToNext
        final RouteSchedule.StopSchedule sEnd = schedule.stopSchedule(4);
        assertNotNull(sEnd);
        assertEquals(9 * 3600 + 20 * 60, sEnd.arrivalSeconds(), 1e-6);
        assertEquals(0, sEnd.serviceDurationSeconds());
        assertNull(sEnd.drivingToNextSeconds());
        assertEquals(RouteSchedule.TimeWindowStatus.NONE, sEnd.timeWindowStatus());
    }

    @Test
    public void calculate_completedStopDoesNotTriggerActiveTimeWindowWarning() {
        final Stop start = createStop("Start");
        final Stop deliveredLate = createStop("Delivered", DeliveryStatus.DELIVERED, null, 8 * 60, 0);
        final Stop notDeliveredLate = createStop("NotDelivered", DeliveryStatus.NOT_DELIVERED, null, 8 * 60, 0);
        final Route route = new Route(start, List.of(deliveredLate, notDeliveredLate), null, 9 * 60);

        final RouteSchedule schedule = RouteScheduleCalculator.calculate(route, List.of(60.0, 60.0), 120, 0);
        assertNotNull(schedule);
        final RouteSchedule.StopSchedule s1 = schedule.stopSchedule(1);
        final RouteSchedule.StopSchedule s2 = schedule.stopSchedule(2);
        assertNotNull(s1);
        assertNotNull(s2);
        assertEquals(RouteSchedule.TimeWindowStatus.MISSED, s1.timeWindowStatus());
        assertFalse(s1.hasActiveTimeWindowWarning());
        assertEquals(RouteSchedule.TimeWindowStatus.MISSED, s2.timeWindowStatus());
        assertFalse(s2.hasActiveTimeWindowWarning());
        assertEquals(0, schedule.missedTimeWindowCount());
        assertFalse(schedule.hasMissedTimeWindows());
    }

    private static Stop createStop(final String title) {
        return createStop(title, DeliveryStatus.PENDING, null, null, null);
    }

    private static Stop createStop(final String title,
                                   final DeliveryStatus status,
                                   final Integer earliestMinute,
                                   final Integer latestMinute,
                                   final Integer serviceDurationSeconds) {
        return new Stop(
                MapObject.createMapObject(MapObject.SEARCH, title, "", 48.5, 9.0),
                status,
                StopOrder.AUTO,
                earliestMinute,
                latestMinute,
                serviceDurationSeconds);
    }
}
