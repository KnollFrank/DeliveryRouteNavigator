package de.deliveryroutenavigator.organicmaps.places.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.List;
import java.util.Optional;

@RunWith(JUnit4.class)
public class GermanAddressExtractorTest {

    @Test
    public void extract_pharmacyDeliverySlip_extractsRecipientAddressIgnoringNoise() {
        final List<String> slipLines = List.of(
                "Bediener: Pavlishcheva, Oleksandra",
                "31.07.2026",
                "11:29:39",
                "1 * MONOPROST 50 Mikrogramm/ml Augentr.i",
                "90X0,2ml ORIGA",
                "PZN: 16665150",
                "1 * SIMBRINZA 10 mg/ml + 2 mg/ml Augentr",
                "3X5ml EMRA",
                "PZN: 11127850",
                "noch zu zahlen:",
                "0,00 €",
                "Colaj, Arijete",
                "Sprollstr. 12",
                "72108 Rottenburg",
                "Lieferzettel",
                "Nr. 208039"
        );

        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extractFromLines(slipLines);

        assertTrue(result.isPresent());
        assertTrue(result.get().isComplete());
        assertEquals("Sprollstr. 12", result.get().street());
        assertEquals("72108", result.get().postalCode());
        assertEquals("Rottenburg", result.get().city());
        assertEquals("Sprollstr. 12, 72108 Rottenburg", result.get().formattedQuery());
    }

    @Test
    public void extract_senderAndRecipientAddresses_prefersRecipientOverPharmacySender() {
        final List<GermanAddressExtractor.TextLineInput> lines = List.of(
                new GermanAddressExtractor.TextLineInput("Neckar-Apotheke", false, 18f),
                new GermanAddressExtractor.TextLineInput("Marktplatz 1", false, 18f),
                new GermanAddressExtractor.TextLineInput("72108 Rottenburg", false, 18f),
                new GermanAddressExtractor.TextLineInput("Max Mustermann", true, 36f),
                new GermanAddressExtractor.TextLineInput("Bahnhofstr. 4-6", true, 36f),
                new GermanAddressExtractor.TextLineInput("72072 Tübingen", true, 36f)
        );

        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extract(lines);

        assertTrue(result.isPresent());
        assertEquals("Bahnhofstr. 4-6, 72072 Tübingen", result.get().formattedQuery());
    }

    @Test
    public void extract_singleLineAddressWithCountryPrefix_parsesCleanly() {
        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extractFromLines(List.of("Hauptstraße 15a, DE-72108 Rottenburg am Neckar"));

        assertTrue(result.isPresent());
        assertTrue(result.get().isComplete());
        assertEquals("Hauptstraße 15a, 72108 Rottenburg am Neckar", result.get().formattedQuery());
    }

    @Test
    public void extract_missingSpaceAfterDotAndSlashHouseNumber_normalizesStreet() {
        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extractFromLines(List.of(
                        "Sprollstr.12/1",
                        "D-72108 Rottenburg-Ergenzingen"
                ));

        assertTrue(result.isPresent());
        assertEquals("Sprollstr. 12/1, 72108 Rottenburg-Ergenzingen", result.get().formattedQuery());
    }

    @Test
    public void extract_addressWithFloorSupplementBetweenStreetAndPlz_extractsAddress() {
        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extractFromLines(List.of(
                        "Erika Musterfrau",
                        "Am Oberen Tor 7b",
                        "2. OG",
                        "72108 Rottenburg"
                ));

        assertTrue(result.isPresent());
        assertTrue(result.get().isComplete());
        assertEquals("Am Oberen Tor 7b, 72108 Rottenburg", result.get().formattedQuery());
    }

    @Test
    public void extract_twoCandidateAddresses_prefersAddressInsideFocusArea() {
        final List<GermanAddressExtractor.TextLineInput> lines = List.of(
                new GermanAddressExtractor.TextLineInput("Königstraße 10", false, 30f),
                new GermanAddressExtractor.TextLineInput("70173 Stuttgart", false, 30f),
                new GermanAddressExtractor.TextLineInput("Sprollstr. 12", true, 30f),
                new GermanAddressExtractor.TextLineInput("72108 Rottenburg", true, 30f)
        );

        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extract(lines);

        assertTrue(result.isPresent());
        assertEquals("Sprollstr. 12, 72108 Rottenburg", result.get().formattedQuery());
    }

    @Test
    public void extract_streetOnlyWithoutPostalCode_returnsIncompleteFallback() {
        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extractFromLines(List.of(
                        "Colaj, Arijete",
                        "Sprollstr. 12"
                ));

        assertTrue(result.isPresent());
        assertFalse(result.get().isComplete());
        assertEquals("Sprollstr. 12", result.get().formattedQuery());
    }

    @Test
    public void extract_onlyReceiptNoiseWithoutAddress_returnsEmpty() {
        final List<String> noiseLines = List.of(
                "Bediener: Pavlishcheva, Oleksandra",
                "31.07.2026 11:29:39",
                "1 * MONOPROST 50 Mikrogramm/ml",
                "PZN: 16665150",
                "noch zu zahlen: 0,00 €",
                "Lieferzettel",
                "Nr. 208039"
        );

        final Optional<GermanAddressExtractor.ExtractedAddress> result =
                GermanAddressExtractor.extractFromLines(noiseLines);

        assertTrue(result.isEmpty());
    }
}
