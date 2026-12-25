package de.deliveryroutenavigator.organicmaps.places.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class AddressScanStabilizerTest {

    private static final GermanAddressExtractor.ExtractedAddress COMPLETE_ADDRESS =
            new GermanAddressExtractor.ExtractedAddress("Sprollstr. 12", "72108", "Rottenburg", true);

    private static final GermanAddressExtractor.ExtractedAddress OTHER_ADDRESS =
            new GermanAddressExtractor.ExtractedAddress("Marktplatz 5", "72108", "Rottenburg", true);

    private static final GermanAddressExtractor.ExtractedAddress STREET_ONLY =
            new GermanAddressExtractor.ExtractedAddress("Sprollstr. 12", "", "", false);

    @Test
    public void onFrameResult_threeConsistentCompleteFrames_confirmsAddress() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        final AddressScanStabilizer.Update first = stabilizer.onFrameResult(COMPLETE_ADDRESS);
        assertEquals(COMPLETE_ADDRESS, first.displayCandidate());
        assertNull(first.confirmedAddress());

        final AddressScanStabilizer.Update second = stabilizer.onFrameResult(COMPLETE_ADDRESS);
        assertEquals(COMPLETE_ADDRESS, second.displayCandidate());
        assertNull(second.confirmedAddress());

        final AddressScanStabilizer.Update third = stabilizer.onFrameResult(COMPLETE_ADDRESS);
        assertEquals(COMPLETE_ADDRESS, third.displayCandidate());
        assertEquals(COMPLETE_ADDRESS, third.confirmedAddress());
    }

    @Test
    public void onFrameResult_singleDroppedFrameBetweenMatches_stillConfirms() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        stabilizer.onFrameResult(COMPLETE_ADDRESS);
        stabilizer.onFrameResult(COMPLETE_ADDRESS);

        final AddressScanStabilizer.Update missed = stabilizer.onFrameResult(null);
        assertEquals(COMPLETE_ADDRESS, missed.displayCandidate());
        assertNull(missed.confirmedAddress());

        final AddressScanStabilizer.Update confirmed = stabilizer.onFrameResult(COMPLETE_ADDRESS);
        assertNotNull(confirmed.confirmedAddress());
        assertEquals(COMPLETE_ADDRESS, confirmed.confirmedAddress());
    }

    @Test
    public void onFrameResult_differentAddressResetsHitCount() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        stabilizer.onFrameResult(COMPLETE_ADDRESS);
        stabilizer.onFrameResult(COMPLETE_ADDRESS);

        final AddressScanStabilizer.Update switched = stabilizer.onFrameResult(OTHER_ADDRESS);
        assertEquals(OTHER_ADDRESS, switched.displayCandidate());
        assertNull(switched.confirmedAddress());

        assertNull(stabilizer.onFrameResult(OTHER_ADDRESS).confirmedAddress());
        assertEquals(OTHER_ADDRESS, stabilizer.onFrameResult(OTHER_ADDRESS).confirmedAddress());
    }

    @Test
    public void onFrameResult_incompleteAddress_displaysButNeverAutoConfirms() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(2);

        for (int i = 0; i < 5; i++) {
            final AddressScanStabilizer.Update update = stabilizer.onFrameResult(STREET_ONLY);
            assertEquals(STREET_ONLY, update.displayCandidate());
            assertNull(update.confirmedAddress());
        }
    }
}
