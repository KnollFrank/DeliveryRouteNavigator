package de.deliveryroutenavigator.organicmaps.places.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.mlkit.nl.entityextraction.Entity;
import com.google.mlkit.nl.entityextraction.EntityAnnotation;
import com.google.mlkit.nl.entityextraction.EntityExtraction;
import com.google.mlkit.nl.entityextraction.EntityExtractionParams;
import com.google.mlkit.nl.entityextraction.EntityExtractor;
import com.google.mlkit.nl.entityextraction.EntityExtractorOptions;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Extracts physical addresses from OCR text lines using Google ML Kit Entity Extraction
 * ({@link Entity#TYPE_ADDRESS}) configured for the device's language.
 */
public final class MlKitAddressExtractor implements Closeable {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern LINE_BREAKS = Pattern.compile("\\s*[\\r\\n]+\\s*");
    private static final Pattern MULTIPLE_COMMAS = Pattern.compile("\\s*,\\s*(?:,\\s*)+");
    private static final Set<Integer> ADDRESS_ONLY_FILTER = Set.of(Entity.TYPE_ADDRESS);

    public record LanguageOption(@NonNull String modelId, @NonNull String displayName) {
    }

    /**
     * Latin-script languages supported by both ML Kit Latin Text Recognition and
     * ML Kit Entity Extraction ({@link Entity#TYPE_ADDRESS}).
     */
    public static final List<LanguageOption> SUPPORTED_LANGUAGES = List.of(
            new LanguageOption(EntityExtractorOptions.GERMAN, "Deutsch"),
            new LanguageOption(EntityExtractorOptions.ENGLISH, "English"),
            new LanguageOption(EntityExtractorOptions.SPANISH, "Español"),
            new LanguageOption(EntityExtractorOptions.FRENCH, "Français"),
            new LanguageOption(EntityExtractorOptions.ITALIAN, "Italiano"),
            new LanguageOption(EntityExtractorOptions.DUTCH, "Nederlands"),
            new LanguageOption(EntityExtractorOptions.POLISH, "Polski"),
            new LanguageOption(EntityExtractorOptions.PORTUGUESE, "Português"),
            new LanguageOption(EntityExtractorOptions.TURKISH, "Türkçe")
    );

    private final EntityExtractor entityExtractor;
    private volatile boolean modelReady;
    private volatile boolean closed;

    public MlKitAddressExtractor(@NonNull final String modelId) {
        final EntityExtractorOptions options = new EntityExtractorOptions.Builder(modelId).build();
        this.entityExtractor = EntityExtraction.getClient(options);
    }

    @NonNull
    public static MlKitAddressExtractor forModelId(@NonNull final String modelId) {
        return new MlKitAddressExtractor(modelId);
    }

    @NonNull
    public static LanguageOption resolveLanguageOption(
            @Nullable final String savedModelId,
            @Nullable final Locale fallbackLocale) {
        if (savedModelId != null) {
            for (final LanguageOption option : SUPPORTED_LANGUAGES) {
                if (option.modelId().equals(savedModelId)) {
                    return option;
                }
            }
        }
        final String modelId = resolveModelIdentifier(fallbackLocale);
        for (final LanguageOption option : SUPPORTED_LANGUAGES) {
            if (option.modelId().equals(modelId)) {
                return option;
            }
        }
        return SUPPORTED_LANGUAGES.get(1); // English fallback
    }

    @NonNull
    public static String resolveModelIdentifier(@Nullable final Locale locale) {
        if (locale == null) {
            return EntityExtractorOptions.ENGLISH;
        }
        final String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        return switch (language) {
            case "de" -> EntityExtractorOptions.GERMAN;
            case "en" -> EntityExtractorOptions.ENGLISH;
            case "es" -> EntityExtractorOptions.SPANISH;
            case "fr" -> EntityExtractorOptions.FRENCH;
            case "it" -> EntityExtractorOptions.ITALIAN;
            case "nl" -> EntityExtractorOptions.DUTCH;
            case "pl" -> EntityExtractorOptions.POLISH;
            case "pt" -> EntityExtractorOptions.PORTUGUESE;
            case "tr" -> EntityExtractorOptions.TURKISH;
            default -> EntityExtractorOptions.ENGLISH;
        };
    }

    public boolean isModelReady() {
        return modelReady && !closed;
    }

    public void prepareModel(
            @NonNull final Runnable onDownloadStarted,
            @NonNull final Runnable onReady,
            @NonNull final Consumer<Exception> onFailed) {
        if (closed) {
            return;
        }
        entityExtractor.isModelDownloaded()
                .addOnSuccessListener(downloaded -> {
                    if (closed) {
                        return;
                    }
                    if (Boolean.TRUE.equals(downloaded)) {
                        modelReady = true;
                        onReady.run();
                        return;
                    }
                    onDownloadStarted.run();
                    entityExtractor.downloadModelIfNeeded()
                            .addOnSuccessListener(unused -> {
                                if (closed) {
                                    return;
                                }
                                modelReady = true;
                                onReady.run();
                            })
                            .addOnFailureListener(e -> {
                                if (!closed) {
                                    onFailed.accept(e);
                                }
                            });
                })
                .addOnFailureListener(e -> {
                    if (closed) {
                        return;
                    }
                    onDownloadStarted.run();
                    entityExtractor.downloadModelIfNeeded()
                            .addOnSuccessListener(unused -> {
                                if (closed) {
                                    return;
                                }
                                modelReady = true;
                                onReady.run();
                            })
                            .addOnFailureListener(downloadError -> {
                                if (!closed) {
                                    onFailed.accept(downloadError);
                                }
                            });
                });
    }

    public void extractAddress(
            @NonNull final List<String> linesInFrame,
            @NonNull final Consumer<Optional<String>> onResult) {
        if (!isModelReady()) {
            onResult.accept(Optional.empty());
            return;
        }
        final List<String> cleanedLines = cleanLines(linesInFrame);
        if (cleanedLines.isEmpty()) {
            onResult.accept(Optional.empty());
            return;
        }

        final String newlineJoined = String.join("\n", cleanedLines);
        annotateText(newlineJoined, address -> {
            if (address.isPresent() || cleanedLines.size() < 2 || closed) {
                onResult.accept(address);
                return;
            }
            // Retry with comma-separated lines when a multi-line address was not bridged across newlines.
            final String commaJoined = String.join(", ", cleanedLines);
            annotateText(commaJoined, onResult);
        });
    }

    private void annotateText(
            @NonNull final String inputText,
            @NonNull final Consumer<Optional<String>> onResult) {
        if (closed) {
            onResult.accept(Optional.empty());
            return;
        }
        final EntityExtractionParams params = new EntityExtractionParams.Builder(inputText)
                .setEntityTypesFilter(ADDRESS_ONLY_FILTER)
                .build();
        entityExtractor.annotate(params)
                .addOnSuccessListener(annotations -> {
                    if (closed) {
                        onResult.accept(Optional.empty());
                        return;
                    }
                    onResult.accept(selectBestAddress(annotations));
                })
                .addOnFailureListener(e -> onResult.accept(Optional.empty()));
    }

    @NonNull
    private static Optional<String> selectBestAddress(@NonNull final List<EntityAnnotation> annotations) {
        final List<String> addressTexts = new ArrayList<>();
        for (final EntityAnnotation annotation : annotations) {
            if (hasAddressEntity(annotation)) {
                addressTexts.add(annotation.getAnnotatedText());
            }
        }
        return selectBestAddressFromCandidates(addressTexts);
    }

    private static boolean hasAddressEntity(@NonNull final EntityAnnotation annotation) {
        for (final Entity entity : annotation.getEntities()) {
            if (entity.getType() == Entity.TYPE_ADDRESS) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    static List<String> cleanLines(@NonNull final List<String> rawLines) {
        final List<String> result = new ArrayList<>(rawLines.size());
        for (final String line : rawLines) {
            if (line == null) {
                continue;
            }
            final String normalized = WHITESPACE.matcher(line.trim()).replaceAll(" ");
            if (!normalized.isEmpty()) {
                result.add(normalized);
            }
        }
        return result;
    }

    @NonNull
    static Optional<String> selectBestAddressFromCandidates(@NonNull final List<String> rawCandidates) {
        return rawCandidates.stream()
                .map(MlKitAddressExtractor::normalizeExtractedAddress)
                .filter(candidate -> !candidate.isEmpty())
                .max(Comparator.comparingInt(String::length));
    }

    @NonNull
    static String normalizeExtractedAddress(@Nullable final String rawAddress) {
        if (rawAddress == null) {
            return "";
        }
        String text = LINE_BREAKS.matcher(rawAddress.trim()).replaceAll(", ");
        text = MULTIPLE_COMMAS.matcher(text).replaceAll(", ");
        text = WHITESPACE.matcher(text).replaceAll(" ").trim();
        text = trimStrayPunctuation(text);
        return text;
    }

    @NonNull
    static String normalizedKey(@NonNull final String address) {
        return WHITESPACE.matcher(address.trim().toLowerCase(Locale.ROOT)).replaceAll(" ");
    }

    @NonNull
    private static String trimStrayPunctuation(@NonNull final String input) {
        int start = 0;
        int end = input.length();
        while (start < end && isStrayPunctuation(input.charAt(start))) {
            start++;
        }
        while (end > start && isStrayPunctuation(input.charAt(end - 1))) {
            end--;
        }
        return input.substring(start, end).trim();
    }

    private static boolean isStrayPunctuation(final char ch) {
        return ch == ',' || ch == ';' || ch == ':' || ch == '·' || ch == '|' || Character.isWhitespace(ch);
    }

    @Override
    public void close() {
        closed = true;
        modelReady = false;
        entityExtractor.close();
    }
}
