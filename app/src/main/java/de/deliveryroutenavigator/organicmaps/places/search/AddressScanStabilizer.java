package de.deliveryroutenavigator.organicmaps.places.search;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

/**
 * Stabilizes live OCR + ML Kit address detections across consecutive camera frames so that
 * an address is only auto-confirmed once it has been read consistently, while tolerating
 * brief autofocus flicker.
 */
final class AddressScanStabilizer {

    static final int DEFAULT_REQUIRED_HITS = 3;
    private static final int MAX_CONSECUTIVE_MISSES = 2;

    private final int requiredHits;
    @Nullable
    private String lastDisplayCandidate;
    @Nullable
    private String activeKey;
    private int stableHitCount;
    private int consecutiveMisses;

    AddressScanStabilizer() {
        this(DEFAULT_REQUIRED_HITS);
    }

    AddressScanStabilizer(final int requiredHits) {
        this.requiredHits = Math.max(1, requiredHits);
    }

    record Update(
            @Nullable String displayCandidate,
            @Nullable String confirmedAddress) {
    }

    @NonNull
    Update onFrameResult(@Nullable final String detectedAddress) {
        if (detectedAddress == null || detectedAddress.isBlank()) {
            consecutiveMisses++;
            if (consecutiveMisses > MAX_CONSECUTIVE_MISSES) {
                reset();
            }
            return new Update(lastDisplayCandidate, null);
        }

        consecutiveMisses = 0;
        lastDisplayCandidate = detectedAddress;

        final String key = MlKitAddressExtractor.normalizedKey(detectedAddress);
        if (Objects.equals(key, activeKey)) {
            stableHitCount++;
        } else {
            activeKey = key;
            stableHitCount = 1;
        }

        final String confirmed = stableHitCount >= requiredHits ? detectedAddress : null;
        return new Update(lastDisplayCandidate, confirmed);
    }

    void reset() {
        lastDisplayCandidate = null;
        activeKey = null;
        stableHitCount = 0;
        consecutiveMisses = 0;
    }
}
