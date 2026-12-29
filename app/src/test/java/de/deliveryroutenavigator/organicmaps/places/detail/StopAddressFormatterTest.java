package de.deliveryroutenavigator.organicmaps.places.detail;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StopAddressFormatterTest {

    @Test
    public void format_streetSearchResult_combinesWithoutDuplicatingTitleOrCity() {
        final StopAddressFormatter.FormattedStopAddress result =
                StopAddressFormatter.format(
                        "Hauptstraße 1",
                        "",
                        "72108 Rottenburg am Neckar, Baden-Württemberg",
                        "Hauptstraße 1, Rottenburg am Neckar");

        assertEquals("Hauptstraße 1", result.primaryTitle());
        assertEquals("", result.subtitle());
        assertEquals("72108 Rottenburg am Neckar, Baden-Württemberg", result.detailedAddress());
    }

    @Test
    public void format_poiSearchResult_prependsResolvedStreetBeforeStoredRegion() {
        final StopAddressFormatter.FormattedStopAddress result =
                StopAddressFormatter.format(
                        "Bäckerei Müller",
                        "Bäckerei",
                        "72108 Rottenburg am Neckar, Baden-Württemberg",
                        "Marktplatz 5, Rottenburg am Neckar");

        assertEquals("Bäckerei Müller", result.primaryTitle());
        assertEquals("", result.subtitle());
        assertEquals("Marktplatz 5, 72108 Rottenburg am Neckar, Baden-Württemberg", result.detailedAddress());
    }

    @Test
    public void format_poiWithDistinctCategory_keepsSubtitle() {
        final StopAddressFormatter.FormattedStopAddress result =
                StopAddressFormatter.format(
                        "Zum Ochsen",
                        "Restaurant",
                        "Marktplatz 5, 72108 Rottenburg am Neckar",
                        "Marktplatz 5, Rottenburg am Neckar");

        assertEquals("Zum Ochsen", result.primaryTitle());
        assertEquals("Restaurant", result.subtitle());
        assertEquals("Marktplatz 5, 72108 Rottenburg am Neckar", result.detailedAddress());
    }

    @Test
    public void format_myPositionStop_usesResolvedOfflineAddress() {
        final StopAddressFormatter.FormattedStopAddress result =
                StopAddressFormatter.format(
                        "My position",
                        "",
                        "",
                        "Bahnhofstraße 12, 72108 Rottenburg am Neckar");

        assertEquals("My position", result.primaryTitle());
        assertEquals("", result.subtitle());
        assertEquals("Bahnhofstraße 12, 72108 Rottenburg am Neckar", result.detailedAddress());
    }

    @Test
    public void format_onlyTitle_doesNotRepeatTitleAsDetailedAddress() {
        final StopAddressFormatter.FormattedStopAddress result =
                StopAddressFormatter.format("Hauptstraße 1", null, null, null);

        assertEquals("Hauptstraße 1", result.primaryTitle());
        assertEquals("", result.subtitle());
        assertEquals("", result.detailedAddress());
    }

    @Test
    public void format_resolvedMoreSpecificThanStored_keepsMoreSpecificSegment() {
        final StopAddressFormatter.FormattedStopAddress result =
                StopAddressFormatter.format(
                        "Hauptstraße 1",
                        "",
                        "Rottenburg am Neckar",
                        "Hauptstraße 1, 72108 Rottenburg am Neckar");

        assertEquals("Hauptstraße 1", result.primaryTitle());
        assertEquals("72108 Rottenburg am Neckar", result.detailedAddress());
    }

    @Test
    public void initialEditQuery_returnsTrimmedTitleWhenPresent() {
        assertEquals(
                "Hauptstraße 1",
                StopAddressFormatter.initialEditQuery(
                        false,
                        "  Hauptstraße 1  ",
                        "72108 Rottenburg am Neckar"));
    }

    @Test
    public void initialEditQuery_fallsBackToStoredAddressWhenTitleBlank() {
        assertEquals(
                "72108 Rottenburg am Neckar",
                StopAddressFormatter.initialEditQuery(
                        false,
                        "   ",
                        " 72108 Rottenburg am Neckar "));
    }

    @Test
    public void initialEditQuery_returnsEmptyForMyPosition() {
        assertEquals(
                "",
                StopAddressFormatter.initialEditQuery(
                        true,
                        "My position",
                        "Hauptstraße 1"));
    }
}
