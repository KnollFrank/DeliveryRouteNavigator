package de.deliveryroutenavigator.organicmaps.routing.management;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import de.deliveryroutenavigator.organicmaps.routing.RouteSummary;

public class RouteListGrouperTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    @Test
    public void groupAndFilter_splitsActiveTodayAndPastSortedNewestFirst() {
        final long nowMillis = LocalDate.of(2026, 12, 29).atTime(15, 0).atZone(BERLIN).toInstant().toEpochMilli();
        final long todayMorning = LocalDate.of(2026, 12, 29).atTime(8, 0).atZone(BERLIN).toInstant().toEpochMilli();
        final long todayNoon = LocalDate.of(2026, 12, 29).atTime(12, 0).atZone(BERLIN).toInstant().toEpochMilli();
        final long yesterday = LocalDate.of(2026, 12, 28).atTime(10, 0).atZone(BERLIN).toInstant().toEpochMilli();
        final long lastWeek = LocalDate.of(2026, 12, 22).atTime(10, 0).atZone(BERLIN).toInstant().toEpochMilli();

        final RouteSummary activePast = summary(1L, "Aktive Tour", yesterday, nowMillis, true, List.of("Bahnhofstr. 1"));
        final RouteSummary todayOlder = summary(2L, "Heute Früh", todayMorning, todayMorning, false, List.of("Markt 2"));
        final RouteSummary todayNewer = summary(3L, "Heute Mittag", todayNoon, todayNoon, false, List.of("Gartenweg 3"));
        final RouteSummary pastOlder = summary(4L, "Letzte Woche", lastWeek, lastWeek, false, List.of("Schulstr. 4"));
        final RouteSummary pastNewer = summary(5L, "Gestern", yesterday, yesterday, false, List.of("Kirchplatz 5"));

        final List<RouteListItem> grouped = RouteListGrouper.groupAndFilter(
                List.of(pastOlder, todayOlder, activePast, pastNewer, todayNewer),
                "",
                nowMillis,
                Locale.GERMAN,
                BERLIN);

        assertEquals(8, grouped.size());
        assertEquals(new RouteListItem.SectionHeader(RouteListItem.Section.ACTIVE), grouped.get(0));
        assertEquals(new RouteListItem.RouteItem(activePast), grouped.get(1));
        assertEquals(new RouteListItem.SectionHeader(RouteListItem.Section.TODAY), grouped.get(2));
        assertEquals(new RouteListItem.RouteItem(todayNewer), grouped.get(3));
        assertEquals(new RouteListItem.RouteItem(todayOlder), grouped.get(4));
        assertEquals(new RouteListItem.SectionHeader(RouteListItem.Section.PAST), grouped.get(5));
        assertEquals(new RouteListItem.RouteItem(pastNewer), grouped.get(6));
        assertEquals(new RouteListItem.RouteItem(pastOlder), grouped.get(7));
    }

    @Test
    public void groupAndFilter_filtersByStopAddressAndOmitsEmptySections() {
        final long nowMillis = LocalDate.of(2026, 12, 29).atTime(15, 0).atZone(BERLIN).toInstant().toEpochMilli();
        final long yesterday = LocalDate.of(2026, 12, 28).atTime(10, 0).atZone(BERLIN).toInstant().toEpochMilli();

        final RouteSummary active = summary(1L, "Aktive Tour", nowMillis, nowMillis, true, List.of("Hauptstr. 1"));
        final RouteSummary past = summary(2L, "Alt", yesterday, yesterday, false, List.of("Lindenallee 9"));

        final List<RouteListItem> filtered = RouteListGrouper.groupAndFilter(
                List.of(active, past),
                "lindenallee",
                nowMillis,
                Locale.GERMAN,
                BERLIN);

        assertEquals(2, filtered.size());
        assertEquals(new RouteListItem.SectionHeader(RouteListItem.Section.PAST), filtered.get(0));
        assertEquals(new RouteListItem.RouteItem(past), filtered.get(1));

        final List<RouteListItem> noMatches = RouteListGrouper.groupAndFilter(
                List.of(active, past),
                "nicht vorhanden",
                nowMillis,
                Locale.GERMAN,
                BERLIN);
        assertTrue(noMatches.isEmpty());
    }

    private static RouteSummary summary(final long id,
                                        final String name,
                                        final long createdAt,
                                        final long updatedAt,
                                        final boolean active,
                                        final List<String> searchableTexts) {
        return new RouteSummary(
                id,
                name,
                createdAt,
                updatedAt,
                active,
                2,
                1,
                0,
                1,
                false,
                false,
                null,
                null,
                searchableTexts);
    }
}
