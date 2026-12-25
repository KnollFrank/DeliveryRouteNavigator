package de.deliveryroutenavigator.organicmaps.places.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.mlkit.nl.entityextraction.EntityExtractorOptions;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@RunWith(JUnit4.class)
public class MlKitAddressExtractorTest {

    @Test
    public void resolveModelIdentifier_mapsDachAndInternationalLatinLocales() {
        assertEquals(EntityExtractorOptions.GERMAN, MlKitAddressExtractor.resolveModelIdentifier(Locale.GERMANY));
        assertEquals(EntityExtractorOptions.GERMAN, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("de-AT")));
        assertEquals(EntityExtractorOptions.GERMAN, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("de-CH")));
        assertEquals(EntityExtractorOptions.FRENCH, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("fr-CH")));
        assertEquals(EntityExtractorOptions.ITALIAN, MlKitAddressExtractor.resolveModelIdentifier(Locale.ITALY));
        assertEquals(EntityExtractorOptions.ENGLISH, MlKitAddressExtractor.resolveModelIdentifier(Locale.UK));
        assertEquals(EntityExtractorOptions.ENGLISH, MlKitAddressExtractor.resolveModelIdentifier(Locale.US));
        assertEquals(EntityExtractorOptions.DUTCH, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("nl-NL")));
        assertEquals(EntityExtractorOptions.SPANISH, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("es-ES")));
        assertEquals(EntityExtractorOptions.POLISH, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("pl-PL")));
        assertEquals(EntityExtractorOptions.TURKISH, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("tr-TR")));
    }

    @Test
    public void resolveModelIdentifier_unsupportedOrNullLocale_fallsBackToEnglish() {
        assertEquals(EntityExtractorOptions.ENGLISH, MlKitAddressExtractor.resolveModelIdentifier(Locale.forLanguageTag("sv-SE")));
        assertEquals(EntityExtractorOptions.ENGLISH, MlKitAddressExtractor.resolveModelIdentifier(null));
    }

    @Test
    public void resolveLanguageOption_prefersSavedPreferenceOverDeviceLocale() {
        final MlKitAddressExtractor.LanguageOption saved =
                MlKitAddressExtractor.resolveLanguageOption(EntityExtractorOptions.FRENCH, Locale.GERMANY);
        assertEquals(EntityExtractorOptions.FRENCH, saved.modelId());
        assertEquals("Français", saved.displayName());

        final MlKitAddressExtractor.LanguageOption fallback =
                MlKitAddressExtractor.resolveLanguageOption(null, Locale.GERMANY);
        assertEquals(EntityExtractorOptions.GERMAN, fallback.modelId());
        assertEquals("Deutsch", fallback.displayName());

        final MlKitAddressExtractor.LanguageOption unknownSaved =
                MlKitAddressExtractor.resolveLanguageOption("unsupported", Locale.ITALY);
        assertEquals(EntityExtractorOptions.ITALIAN, unknownSaved.modelId());
        assertEquals("Italiano", unknownSaved.displayName());
    }

    @Test
    public void normalizeExtractedAddress_multilineGermanAddress_joinsWithComma() {
        assertEquals(
                "Sprollstr. 12, 72108 Rottenburg",
                MlKitAddressExtractor.normalizeExtractedAddress("Sprollstr. 12\n72108 Rottenburg"));
    }

    @Test
    public void normalizeExtractedAddress_collapsesDuplicateCommasWhitespaceAndStrayPunctuation() {
        assertEquals(
                "Sprollstr. 12, 72108 Rottenburg",
                MlKitAddressExtractor.normalizeExtractedAddress("  , Sprollstr.   12,\r\n  72108 Rottenburg : "));
    }

    @Test
    public void cleanLines_filtersBlankAndNullAndNormalizesSpaces() {
        final List<String> cleaned = MlKitAddressExtractor.cleanLines(
                Arrays.asList("  Sprollstr.  12 ", null, "   ", "\t72108   Rottenburg\n"));

        assertEquals(List.of("Sprollstr. 12", "72108 Rottenburg"), cleaned);
    }

    @Test
    public void selectBestAddressFromCandidates_prefersLongestNormalizedAddress() {
        final Optional<String> best = MlKitAddressExtractor.selectBestAddressFromCandidates(
                List.of("Sprollstr. 12", "Sprollstr. 12\n72108 Rottenburg"));

        assertTrue(best.isPresent());
        assertEquals("Sprollstr. 12, 72108 Rottenburg", best.get());
    }

    @Test
    public void normalizedKey_ignoresCaseAndExtraWhitespace() {
        assertEquals(
                MlKitAddressExtractor.normalizedKey("Sprollstr. 12, 72108 Rottenburg"),
                MlKitAddressExtractor.normalizedKey("  sprollstr.   12,  72108  rottenburg "));
    }
}
