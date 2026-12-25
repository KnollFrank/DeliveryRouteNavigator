package de.deliveryroutenavigator.organicmaps.places.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts German postal addresses (street + house number + 5-digit PLZ + city)
 * from OCR text lines, ignoring surrounding delivery-slip noise such as product lines,
 * prices, dates, PZN numbers, barcodes, or recipient names.
 */
public final class GermanAddressExtractor {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    // Matches a 5-digit German postal code (01000-99999), optionally prefixed with D- / DE-,
    // followed by a city name.
    private static final Pattern PLZ_CITY_PATTERN = Pattern.compile(
            "(?:^|[\\s,;·|])(?:(?:D|DE)\\s*-\\s*)?(?<!\\d)((?:0[1-9]|[1-9]\\d)\\d{3})(?!\\d)\\s+([\\p{L}][\\p{L}\\s.\\-'/()]{1,45})$"
    );

    // Matches a street name followed by a German house number (e.g. "Sprollstr. 12", "Hauptstraße 15a",
    // "Bahnhofstr. 4-6", "Im Winkel 8/1", "Sprollstr.12").
    private static final Pattern STREET_HOUSE_NUMBER_PATTERN = Pattern.compile(
            "^([\\p{L}][\\p{L}0-9.\\-'\\s]{1,50}?)(?:\\s+|(?<=\\.))(\\d{1,4}(?:\\s?[a-zA-Z])?(?:\\s?[-/]\\s?\\d{1,4}[a-zA-Z]?)?)$"
    );

    // Matches common German street suffixes/keywords (case-insensitive).
    private static final Pattern STREET_KEYWORD_PATTERN = Pattern.compile(
            "(?i)(?:str\\.?|stra(?:ß|ss)e|weg|platz|allee|gasse|ring|damm|ufer|berg|hof|markt|"
                    + "steig|pfad|chaussee|graben|zeile|promenade|anger|brühl|winkel|tor|kamp|heide|"
                    + "garten|gärten|höhe|blick|tal|bach|feld|äcker|acker|wiesen|wiese|wall|park)\\b"
                    + "|(?i)^(?:am|an der|an den|im|in der|in den|auf dem|auf der|zum|zur|bei der|hinter dem|vor dem|unter den)\\s+"
    );

    // Rejects lines that clearly belong to receipts, invoices, medications, dates, or metadata.
    private static final Pattern NON_ADDRESS_NOISE_PATTERN = Pattern.compile(
            "(?i)(?:€|EUR\\b|\\bmg/ml\\b|\\d\\s*(?:ml|mg|µg|mcg)\\b|\\bmikrogramm\\b|\\bPZN\\b|\\bEAN\\b|"
                    + "\\bIBAN\\b|\\bBIC\\b|\\bUSt\\b|\\bMwSt\\b|\\bTel\\.?\\b|\\bFax\\.?\\b|"
                    + "\\bMobil\\b|\\bwww\\.|https?://|@|\\bBediener\\b|\\bLieferzettel\\b|"
                    + "\\bLieferschein\\b|\\bRechnung\\b|\\bBeleg\\b|\\bQuittung\\b|\\bAuftrag\\b|"
                    + "\\bKunden?[-\\s]?Nr\\.?|\\bBestell|\\bDatum\\b|\\bUhr\\b|\\bSumme\\b|"
                    + "\\bGesamt\\b|\\bnoch zu zahlen\\b|\\bBarzahlung\\b|"
                    + "\\bNr\\.?\\s*\\d|\\bPos\\.?\\s*\\d|\\bStk\\.?\\b|\\bStück\\b|\\bPackung\\b|"
                    + "\\d{1,2}\\.\\d{1,2}\\.\\d{2,4}|\\d{1,2}:\\d{2}|^\\d+\\s*[*xX]\\s+)"
    );

    // Matches optional intermediate address supplements (floor, apartment, c/o, building part).
    private static final Pattern ADDRESS_SUPPLEMENT_PATTERN = Pattern.compile(
            "(?i)^(?:c/o\\b.*|bei\\b.*|eg\\b.*|ug\\b.*|dg\\b.*|\\d+\\.?\\s*og\\b.*|"
                    + "etage\\b.*|whg\\.?\\b.*|wohnung\\b.*|app\\.?\\b.*|apartment\\b.*|"
                    + "hinterhaus\\b.*|vorderhaus\\b.*|seitenflügel\\b.*|aufgang\\b.*|block\\b.*|haus\\s+[a-z0-9]{1,3})$"
    );

    private static final Pattern SENDER_HINT_PATTERN = Pattern.compile(
            "(?i)\\b(?:absender|abs\\.|von:|rücksendung|apotheke|gmbh|ag|kg|ohg|gbr)\\b"
    );

    private static final Pattern LETTER_COUNT_PATTERN = Pattern.compile("\\p{L}");

    private GermanAddressExtractor() {
    }

    public record TextLineInput(@NonNull String text, boolean insideFocusArea, float textHeight) {
    }

    public record ExtractedAddress(
            @NonNull String street,
            @NonNull String postalCode,
            @NonNull String city,
            boolean isComplete) {

        @NonNull
        public String formattedQuery() {
            if (!isComplete || (postalCode.isEmpty() && city.isEmpty())) {
                return street;
            }
            final StringBuilder sb = new StringBuilder(street).append(", ");
            if (!postalCode.isEmpty()) {
                sb.append(postalCode);
                if (!city.isEmpty()) {
                    sb.append(' ');
                }
            }
            sb.append(city);
            return sb.toString();
        }

        @NonNull
        public String normalizedKey() {
            return WHITESPACE.matcher(formattedQuery().trim().toLowerCase(Locale.GERMANY)).replaceAll(" ");
        }
    }

    private record ScoredCandidate(@NonNull ExtractedAddress address, float score) {
    }

    private record PlzCityMatch(
            @NonNull String prefixBeforePlz,
            @NonNull String postalCode,
            @NonNull String city) {
    }

    @NonNull
    public static Optional<ExtractedAddress> extractFromLines(@NonNull final List<String> rawLines) {
        final List<TextLineInput> inputs = new ArrayList<>(rawLines.size());
        for (final String line : rawLines) {
            if (line != null) {
                inputs.add(new TextLineInput(line, true, 1f));
            }
        }
        return extract(inputs);
    }

    @NonNull
    public static Optional<ExtractedAddress> extract(@NonNull final List<TextLineInput> rawLines) {
        final List<TextLineInput> cleanedLines = new ArrayList<>(rawLines.size());
        float maxHeight = 1f;
        for (final TextLineInput input : rawLines) {
            final String normalized = normalizeLine(input.text());
            if (!normalized.isEmpty()) {
                cleanedLines.add(new TextLineInput(normalized, input.insideFocusArea(), Math.max(0f, input.textHeight())));
                if (input.textHeight() > maxHeight) {
                    maxHeight = input.textHeight();
                }
            }
        }

        if (cleanedLines.isEmpty()) {
            return Optional.empty();
        }

        final List<ScoredCandidate> completeCandidates = new ArrayList<>();

        for (int i = 0; i < cleanedLines.size(); i++) {
            final TextLineInput line = cleanedLines.get(i);
            final PlzCityMatch plzCity = parsePlzCity(line.text());
            if (plzCity == null) {
                continue;
            }

            // Case 1: Single-line address ("Sprollstr. 12, 72108 Rottenburg")
            if (!plzCity.prefixBeforePlz().isEmpty()) {
                final String street = parseStreetLine(plzCity.prefixBeforePlz());
                if (street != null) {
                    final float score = computeScore(
                            street,
                            line.insideFocusArea(),
                            true,
                            line.textHeight() / maxHeight,
                            hasSenderHintNearby(cleanedLines, i));
                    completeCandidates.add(new ScoredCandidate(
                            new ExtractedAddress(street, plzCity.postalCode(), plzCity.city(), true),
                            score));
                    continue;
                }
            }

            // Case 2: Street immediately above PLZ + City line (index i - 1),
            // or at index i - 2 if index i - 1 is a floor/apartment/c/o supplement.
            final int streetIndex = findStreetLineAbove(cleanedLines, i);
            if (streetIndex >= 0) {
                final TextLineInput streetLine = cleanedLines.get(streetIndex);
                final String street = parseStreetLine(streetLine.text());
                if (street != null) {
                    final boolean inFocus = line.insideFocusArea() || streetLine.insideFocusArea();
                    final boolean adjacent = (i - streetIndex) == 1;
                    final float avgRelativeHeight = ((line.textHeight() + streetLine.textHeight()) * 0.5f) / maxHeight;
                    final float score = computeScore(
                            street,
                            inFocus,
                            adjacent,
                            avgRelativeHeight,
                            hasSenderHintNearby(cleanedLines, streetIndex));
                    completeCandidates.add(new ScoredCandidate(
                            new ExtractedAddress(street, plzCity.postalCode(), plzCity.city(), true),
                            score));
                }
            }
        }

        if (!completeCandidates.isEmpty()) {
            return completeCandidates.stream()
                    .max(Comparator.comparingDouble(ScoredCandidate::score))
                    .map(ScoredCandidate::address);
        }

        // Fallback: If no PLZ + city was found yet, look for a strong street + house number line
        // so the user can still manually confirm it if the label lacks a PLZ.
        return findBestStreetOnlyFallback(cleanedLines, maxHeight);
    }

    private static int findStreetLineAbove(@NonNull final List<TextLineInput> lines, final int plzIndex) {
        if (plzIndex <= 0) {
            return -1;
        }
        final String prev = lines.get(plzIndex - 1).text();
        if (parseStreetLine(prev) != null) {
            return plzIndex - 1;
        }
        if (plzIndex >= 2 && isAddressSupplement(prev) && parseStreetLine(lines.get(plzIndex - 2).text()) != null) {
            return plzIndex - 2;
        }
        return -1;
    }

    @NonNull
    private static Optional<ExtractedAddress> findBestStreetOnlyFallback(
            @NonNull final List<TextLineInput> lines,
            final float maxHeight) {
        ScoredCandidate best = null;
        for (int i = 0; i < lines.size(); i++) {
            final TextLineInput line = lines.get(i);
            final String street = parseStreetLine(line.text());
            if (street == null || !hasStreetKeyword(street)) {
                continue;
            }
            float score = (line.insideFocusArea() ? 40f : 0f) + (line.textHeight() / maxHeight) * 15f;
            if (hasSenderHintNearby(lines, i)) {
                score -= 25f;
            }
            if (best == null || score > best.score()) {
                best = new ScoredCandidate(new ExtractedAddress(street, "", "", false), score);
            }
        }
        return Optional.ofNullable(best).map(ScoredCandidate::address);
    }

    private static float computeScore(
            @NonNull final String street,
            final boolean insideFocusArea,
            final boolean adjacent,
            final float relativeHeight,
            final boolean senderHintNearby) {
        float score = 50f;
        if (insideFocusArea) {
            score += 40f;
        }
        if (hasStreetKeyword(street)) {
            score += 20f;
        }
        if (adjacent) {
            score += 10f;
        }
        score += relativeHeight * 15f;
        if (senderHintNearby) {
            score -= 30f;
        }
        return score;
    }

    private static boolean hasSenderHintNearby(@NonNull final List<TextLineInput> lines, final int lineIndex) {
        final int start = Math.max(0, lineIndex - 2);
        for (int i = start; i <= lineIndex; i++) {
            if (SENDER_HINT_PATTERN.matcher(lines.get(i).text()).find()) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static PlzCityMatch parsePlzCity(@NonNull final String line) {
        if (NON_ADDRESS_NOISE_PATTERN.matcher(line).find()) {
            return null;
        }
        final Matcher matcher = PLZ_CITY_PATTERN.matcher(line);
        if (!matcher.find()) {
            return null;
        }
        final String postalCode = matcher.group(1);
        final String rawCity = matcher.group(2);
        if (postalCode == null || rawCity == null) {
            return null;
        }
        final String city = cleanCity(rawCity);
        if (city.isEmpty() || countLetters(city) < 2) {
            return null;
        }
        final String prefix = cleanStreetPrefix(line.substring(0, matcher.start()));
        return new PlzCityMatch(prefix, postalCode, city);
    }

    @Nullable
    private static String parseStreetLine(@NonNull final String rawLine) {
        final String line = cleanStreetPrefix(rawLine);
        if (line.length() < 4 || NON_ADDRESS_NOISE_PATTERN.matcher(line).find()) {
            return null;
        }
        if (isAddressSupplement(line)) {
            return null;
        }
        final Matcher matcher = STREET_HOUSE_NUMBER_PATTERN.matcher(line);
        if (!matcher.matches()) {
            return null;
        }
        final String streetName = matcher.group(1);
        final String houseNumber = matcher.group(2);
        if (streetName == null || houseNumber == null) {
            return null;
        }
        final String trimmedName = streetName.trim();
        if (countLetters(trimmedName) < 3) {
            return null;
        }
        // Reject lines where the "street" looks like a standalone number or purely technical token
        if (trimmedName.endsWith(":") || trimmedName.contains(":")) {
            return null;
        }
        final String normalizedHouseNumber = normalizeHouseNumber(houseNumber);
        return trimmedName + " " + normalizedHouseNumber;
    }

    private static boolean hasStreetKeyword(@NonNull final String street) {
        return STREET_KEYWORD_PATTERN.matcher(street).find();
    }

    private static boolean isAddressSupplement(@NonNull final String line) {
        return ADDRESS_SUPPLEMENT_PATTERN.matcher(line.trim()).matches();
    }

    @NonNull
    private static String normalizeLine(@NonNull final String line) {
        return WHITESPACE.matcher(line.trim()).replaceAll(" ");
    }

    @NonNull
    private static String cleanStreetPrefix(@NonNull final String text) {
        String result = text.trim();
        while (!result.isEmpty()) {
            final char last = result.charAt(result.length() - 1);
            if (last == ',' || last == ';' || last == '·' || last == '|' || last == '-') {
                result = result.substring(0, result.length() - 1).trim();
            } else {
                break;
            }
        }
        return result;
    }

    @NonNull
    private static String cleanCity(@NonNull final String rawCity) {
        String city = rawCity.trim();
        while (!city.isEmpty()) {
            final char last = city.charAt(city.length() - 1);
            if (last == ',' || last == ';' || last == ':' || last == '-' || last == '/') {
                city = city.substring(0, city.length() - 1).trim();
            } else {
                break;
            }
        }
        return city;
    }

    @NonNull
    private static String normalizeHouseNumber(@NonNull final String houseNumber) {
        // Normalize spaces around hyphens/slashes: "4 - 6" -> "4-6", "8 / 1" -> "8/1"
        String normalized = houseNumber.trim()
                .replaceAll("\\s*-\\s*", "-")
                .replaceAll("\\s*/\\s*", "/");
        return WHITESPACE.matcher(normalized).replaceAll(" ");
    }

    private static int countLetters(@NonNull final String text) {
        int count = 0;
        final Matcher matcher = LETTER_COUNT_PATTERN.matcher(text);
        while (matcher.find()) {
            count++;
        }
        return count;
    }
}
