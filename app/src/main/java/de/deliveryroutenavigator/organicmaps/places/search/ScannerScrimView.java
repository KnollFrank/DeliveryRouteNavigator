package de.deliveryroutenavigator.organicmaps.places.search;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Draws a translucent dark scrim across the camera preview except for a rounded rectangular
 * viewfinder cutout, making it visually obvious that only text inside the frame is scanned.
 */
public class ScannerScrimView extends View {

    private static final int SCRIM_COLOR = 0x88000000;

    private final RectF cutoutRect = new RectF();
    private final Path cutoutPath = new Path();
    private float cornerRadiusPx;

    public ScannerScrimView(@NonNull final Context context) {
        super(context);
    }

    public ScannerScrimView(@NonNull final Context context, @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    public ScannerScrimView(@NonNull final Context context,
                            @Nullable final AttributeSet attrs,
                            final int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setCutoutRect(final float left,
                              final float top,
                              final float right,
                              final float bottom,
                              final float cornerRadiusPx) {
        if (cutoutRect.left == left
                && cutoutRect.top == top
                && cutoutRect.right == right
                && cutoutRect.bottom == bottom
                && this.cornerRadiusPx == cornerRadiusPx) {
            return;
        }
        cutoutRect.set(left, top, right, bottom);
        this.cornerRadiusPx = cornerRadiusPx;
        cutoutPath.reset();
        if (!cutoutRect.isEmpty()) {
            cutoutPath.addRoundRect(cutoutRect, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW);
        }
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull final Canvas canvas) {
        super.onDraw(canvas);
        if (cutoutRect.isEmpty()) {
            canvas.drawColor(SCRIM_COLOR);
            return;
        }
        canvas.save();
        canvas.clipOutPath(cutoutPath);
        canvas.drawColor(SCRIM_COLOR);
        canvas.restore();
    }
}
