package de.deliveryroutenavigator.common;

import android.util.DisplayMetrics;

public class PixelConverter {

    private final float pxPerDp;
    private final float dpPerPx;

    public static PixelConverter of(final DisplayMetrics displayMetrics) {
        return new PixelConverter(displayMetrics.density);
    }

    public PixelConverter(final float pxPerDp) {
        this.pxPerDp = pxPerDp;
        this.dpPerPx = 1.0f / pxPerDp;
    }

    public float pxToDp(final int px) {
        return px * dpPerPx;
    }

    public int dpToPx(final float dp) {
        return Math.round(dp * pxPerDp);
    }
}
