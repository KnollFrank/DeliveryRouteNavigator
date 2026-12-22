package de.deliveryroutenavigator.organicmaps.places.overview;

import androidx.annotation.NonNull;

public final class StopIndexFormatter {

    private StopIndexFormatter() {
    }

    @NonNull
    public static String getIndexLetter(final int position) {
        if (position < 0) {
            return "";
        }
        final StringBuilder sb = new StringBuilder();
        int p = position;
        do {
            sb.insert(0, (char) ('A' + (p % 26)));
            p = (p / 26) - 1;
        } while (p >= 0);
        return sb.toString();
    }
}
