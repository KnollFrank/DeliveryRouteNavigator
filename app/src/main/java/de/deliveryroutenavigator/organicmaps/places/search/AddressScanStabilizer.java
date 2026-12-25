package de.deliveryroutenavigator.organicmaps.places.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Stabilizes live OCR address detections across consecutive camera frames so that
 * a complete address is only auto-confirmed once it has been read consistently,
 * while tolerating a single dropped/blurry frame during autofocus.
 */
final class AddressScanStabilizer {

    static final int DEFAULT_REQUIRED_HITS = 3;
    private static final int MAX_CONSECUTIVE_MISSES = 2;

    private final int requiredHits;
    @Nullable
    private GermanAddressExtractor.ExtractedAddress lastDisplayCandidate;
    @Nullable
    private String activeCompleteKey;
    private int stableHitCount;
    private int consecutiveMisses;

    AddressScanStabilizer() {
        this(DEFAULT_REQUIRED_HITS);
    }

    AddressScanStabilizer(final int requiredHits) {
        this.requiredHits = Math.max(1, requiredHits);
    }

    record Update(
            @Nullable GermanAddressExtractor.ExtractedAddress displayCandidate,
            @Nullable GermanAddressExtractor.ExtractedAddress confirmedAddress) {
    }

    @NonNull
    Update onFrameResult(@Nullable final GermanAddressExtractor.ExtractedAddress detected) {
        if (detected == null) {
            consecutiveMisses++;
            if (consecutiveMisses > MAX_CONSECUTIVE_MISSES) {
                reset();
            }
            return new Update(lastDisplayCandidate, null);
        }

        consecutiveMisses = 0;
        lastDisplayCandidate = detected;

        if (!detected.isComplete()) {
            activeCompleteKey = null;
            stableHitCount = 0;
            return new Update(lastDisplayCandidate, null);
        }

        final String key = detected.normalizedKey();
        if (key.equals(activeCompleteKey)) {
            stableHitCount++;
        } else {
            activeCompleteKey = key;
            stableHitCount = 1;
        }

        final GermanAddressExtractor.ExtractedAddress confirmed =
                stableHitCount >= requiredHits ? detected : null;
        return new Update(lastDisplayCandidate, confirmed);
    }

    void reset() {
        lastDisplayCandidate = null;
        activeCompleteKey = null;
        stableHitCount = 0;
        consecutiveMisses = 0;
    }
}
