package de.deliveryroutenavigator.organicmaps.places.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class AddressScanStabilizerTest {

    private static final String ADDRESS_A = "Sprollstr. 12, 72108 Rottenburg";
    private static final String ADDRESS_A_DIFF_CASE = "sprollstr. 12,  72108 rottenburg";
    private static final String ADDRESS_B = "Marktplatz 5, 72108 Rottenburg";

    @Test
    public void onFrameResult_threeConsistentFrames_confirmsAddress() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        final AddressScanStabilizer.Update first = stabilizer.onFrameResult(ADDRESS_A);
        assertEquals(ADDRESS_A, first.displayCandidate());
        assertNull(first.confirmedAddress());

        final AddressScanStabilizer.Update second = stabilizer.onFrameResult(ADDRESS_A_DIFF_CASE);
        assertEquals(ADDRESS_A_DIFF_CASE, second.displayCandidate());
        assertNull(second.confirmedAddress());

        final AddressScanStabilizer.Update third = stabilizer.onFrameResult(ADDRESS_A);
        assertEquals(ADDRESS_A, third.displayCandidate());
        assertEquals(ADDRESS_A, third.confirmedAddress());
    }

    @Test
    public void onFrameResult_singleDroppedFrameBetweenMatches_stillConfirms() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        stabilizer.onFrameResult(ADDRESS_A);
        stabilizer.onFrameResult(ADDRESS_A);

        final AddressScanStabilizer.Update missed = stabilizer.onFrameResult(null);
        assertEquals(ADDRESS_A, missed.displayCandidate());
        assertNull(missed.confirmedAddress());

        final AddressScanStabilizer.Update confirmed = stabilizer.onFrameResult(ADDRESS_A);
        assertNotNull(confirmed.confirmedAddress());
        assertEquals(ADDRESS_A, confirmed.confirmedAddress());
    }

    @Test
    public void onFrameResult_differentAddressResetsHitCount() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        stabilizer.onFrameResult(ADDRESS_A);
        stabilizer.onFrameResult(ADDRESS_A);

        final AddressScanStabilizer.Update switched = stabilizer.onFrameResult(ADDRESS_B);
        assertEquals(ADDRESS_B, switched.displayCandidate());
        assertNull(switched.confirmedAddress());

        assertNull(stabilizer.onFrameResult(ADDRESS_B).confirmedAddress());
        assertEquals(ADDRESS_B, stabilizer.onFrameResult(ADDRESS_B).confirmedAddress());
    }

    @Test
    public void onFrameResult_moreThanTwoConsecutiveMisses_clearsCandidate() {
        final AddressScanStabilizer stabilizer = new AddressScanStabilizer(3);

        stabilizer.onFrameResult(ADDRESS_A);
        assertEquals(ADDRESS_A, stabilizer.onFrameResult(null).displayCandidate());
        assertEquals(ADDRESS_A, stabilizer.onFrameResult(null).displayCandidate());
        assertNull(stabilizer.onFrameResult(null).displayCandidate());
    }
}
