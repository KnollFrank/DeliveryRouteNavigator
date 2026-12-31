package de.deliveryroutenavigator.organicmaps.places.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class AddressHistoryMatcherTest {

    private static AddressHistoryEntry entry(final String title,
                                             final String subtitle,
                                             final String address,
                                             final double lat,
                                             final double lon,
                                             final long lastUsedAt) {
        return new AddressHistoryEntry(
                AddressHistoryMatcher.createDedupKey(title, address),
                title,
                subtitle,
                address,
                lat,
                lon,
                lastUsedAt);
    }

    @Test
    public void createDedupKey_normalizesWhitespaceCaseAndUmlauts() {
        assertEquals(
                "österbergstraße 14|tübingen-hirschau",
                AddressHistoryMatcher.createDedupKey("  Österbergstraße 14 ", " Tübingen-Hirschau  "));
    }

    @Test
    public void filter_emptyQuery_returnsMostRecentUpToLimit() {
        final List<AddressHistoryEntry> history = List.of(
                entry("Burgstraße 14", "", "Tübingen-Hirschau", 48.50, 9.00, 3_000L),
                entry("Zehntscheuerweg 5", "", "Tübingen-Hirschau", 48.51, 9.01, 2_000L),
                entry("Spitzbergstraße 46", "", "Tübingen-Hirschau", 48.52, 9.02, 1_000L));

        final List<AddressHistoryEntry> filtered = AddressHistoryMatcher.filter(history, "   ", 2);
        assertEquals(2, filtered.size());
        assertEquals("Burgstraße 14", filtered.get(0).title());
        assertEquals("Zehntscheuerweg 5", filtered.get(1).title());
    }

    @Test
    public void filter_ranksPrefixMatchesBeforeSubstringAndSortsByRecency() {
        final List<AddressHistoryEntry> history = List.of(
                entry("Altenburger Straße 2", "", "Reutlingen", 48.49, 9.21, 5_000L),
                entry("Burgstraße 14", "", "Tübingen-Hirschau", 48.50, 9.00, 1_000L),
                entry("Burgweg 8", "", "Lichtenstein", 48.41, 9.25, 4_000L),
                entry("Schlossweg 1", "", "Burgdorf", 48.45, 9.10, 6_000L));

        final List<AddressHistoryEntry> filtered = AddressHistoryMatcher.filter(history, "burg", 10);
        assertEquals(4, filtered.size());
        assertEquals("Burgweg 8", filtered.get(0).title());
        assertEquals("Burgstraße 14", filtered.get(1).title());
        assertEquals("Schlossweg 1", filtered.get(2).title());
        assertEquals("Altenburger Straße 2", filtered.get(3).title());
    }

    @Test
    public void filter_supportsMultiTokenAndGermanEszettNormalization() {
        final List<AddressHistoryEntry> history = List.of(
                entry("Burgstraße 14", "", "Tübingen-Hirschau", 48.50, 9.00, 3_000L),
                entry("Leipziger Straße 7", "", "Rottenburg am Neckar", 48.47, 8.93, 2_000L));

        final List<AddressHistoryEntry> byEszett =
                AddressHistoryMatcher.filter(history, "burgstrasse tübingen", 5);
        assertEquals(1, byEszett.size());
        assertEquals("Burgstraße 14", byEszett.get(0).title());

        final List<AddressHistoryEntry> byStreetAndCity =
                AddressHistoryMatcher.filter(history, "straße rottenburg", 5);
        assertEquals(1, byStreetAndCity.size());
        assertEquals("Leipziger Straße 7", byStreetAndCity.get(0).title());
    }

    @Test
    public void findMatchRanges_handlesEszettAndMergesOverlappingTokens() {
        final List<int[]> ranges =
                AddressHistoryMatcher.findMatchRanges("Burgstraße 14", "burgstrasse");
        assertEquals(1, ranges.size());
        assertEquals(0, ranges.get(0)[0]);
        assertEquals("Burgstraße".length(), ranges.get(0)[1]);

        final List<int[]> multiRanges =
                AddressHistoryMatcher.findMatchRanges("Burgstraße 14", "burg 14");
        assertEquals(2, multiRanges.size());
        assertEquals(0, multiRanges.get(0)[0]);
        assertEquals(4, multiRanges.get(0)[1]);
        assertEquals(11, multiRanges.get(1)[0]);
        assertEquals(13, multiRanges.get(1)[1]);
    }

    @Test
    public void isDuplicatePlace_matchesByKeyOrNearbySameTitle() {
        final List<AddressHistoryEntry> displayed = List.of(
                entry("Burgstraße 14", "", "Tübingen-Hirschau", 48.5010, 9.0020, 1_000L));

        assertTrue(AddressHistoryMatcher.isDuplicatePlace(
                "Burgstraße 14", "Tübingen-Hirschau", 48.6000, 9.1000, displayed));
        assertTrue(AddressHistoryMatcher.isDuplicatePlace(
                "Burgstrasse 14", "Tübingen, Baden-Württemberg", 48.5011, 9.0021, displayed));
        assertFalse(AddressHistoryMatcher.isDuplicatePlace(
                "Burgstraße 14", "Stuttgart", 48.7758, 9.1829, displayed));
        assertFalse(AddressHistoryMatcher.isDuplicatePlace(
                "Zehntscheuerweg 5", "Tübingen-Hirschau", 48.5010, 9.0020, displayed));
    }

    @Test
    public void displayFields_fallbackCleanlyWithoutDuplicatingTitle() {
        final AddressHistoryEntry withAddress =
                entry("Burgstraße 14", "Wohnhaus", "Tübingen-Hirschau", 48.50, 9.00, 1_000L);
        assertEquals("Burgstraße 14", withAddress.displayTitle());
        assertEquals("Tübingen-Hirschau", withAddress.displaySecondaryText());

        final AddressHistoryEntry withSubtitleOnly =
                entry("Reutlingen Hbf", "Bahnhof", "", 48.49, 9.20, 1_000L);
        assertEquals("Reutlingen Hbf", withSubtitleOnly.displayTitle());
        assertEquals("Bahnhof", withSubtitleOnly.displaySecondaryText());

        final AddressHistoryEntry addressOnly =
                entry("", "", "Tübingen-Hirschau", 48.50, 9.00, 1_000L);
        assertEquals("Tübingen-Hirschau", addressOnly.displayTitle());
        assertEquals("", addressOnly.displaySecondaryText());
    }
}
