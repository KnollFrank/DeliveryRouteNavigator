package de.deliveryroutenavigator.organicmaps.places.overview;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StopIndexFormatterTest {

    @Test
    public void getIndexLetter_formatsSingleAndMultiLetterIndices() {
        assertEquals("A", StopIndexFormatter.getIndexLetter(0));
        assertEquals("B", StopIndexFormatter.getIndexLetter(1));
        assertEquals("Z", StopIndexFormatter.getIndexLetter(25));
        assertEquals("AA", StopIndexFormatter.getIndexLetter(26));
        assertEquals("AB", StopIndexFormatter.getIndexLetter(27));
    }

    @Test
    public void getIndexLetter_negativePositionReturnsEmpty() {
        assertEquals("", StopIndexFormatter.getIndexLetter(-1));
    }
}
