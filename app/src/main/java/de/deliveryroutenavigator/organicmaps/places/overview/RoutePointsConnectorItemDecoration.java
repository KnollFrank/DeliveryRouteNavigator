package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import de.deliveryroutenavigator.R;

class RoutePointsConnectorItemDecoration extends RecyclerView.ItemDecoration {

    private final float iconGapPx;
    private final float dotRadiusPx;
    private final Paint paint;
    private final List<View> rows = new ArrayList<>();

    RoutePointsConnectorItemDecoration(@NonNull final Context context) {
        final float density = context.getResources().getDisplayMetrics().density;
        this.iconGapPx = 3f * density;
        this.dotRadiusPx = 1.75f * density;
        this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        this.paint.setColor(
                MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorOnSurfaceVariant,
                        Color.GRAY));
        this.paint.setStrokeWidth(2f * density);
    }

    @Override
    public void onDraw(@NonNull final Canvas canvas,
                       @NonNull final RecyclerView parent,
                       @NonNull final RecyclerView.State state) {
        final RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (adapter == null) {
            return;
        }
        rows.clear();
        int firstPosition = Integer.MAX_VALUE;
        int lastPosition = RecyclerView.NO_POSITION;
        for (int i = 0; i < parent.getChildCount(); i++) {
            final View child = parent.getChildAt(i);
            final RecyclerView.ViewHolder holder = parent.getChildViewHolder(child);
            rows.add(child);
            if (holder != null) {
                final int position = holder.getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION) {
                    firstPosition = Math.min(firstPosition, position);
                    lastPosition = Math.max(lastPosition, position);
                }
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        rows.sort(Comparator.comparingDouble(View::getY));

        for (int i = 1; i < rows.size(); i++) {
            final View upperRow = rows.get(i - 1);
            final View lowerRow = rows.get(i);
            final View upperIcon = upperRow.findViewById(R.id.type_icon);
            final View lowerIcon = lowerRow.findViewById(R.id.type_icon);
            if (upperIcon == null || lowerIcon == null) {
                continue;
            }
            final float x = upperRow.getLeft() + upperIcon.getLeft() + upperIcon.getWidth() / 2f;
            final float top = upperRow.getY() + upperIcon.getBottom() + iconGapPx;
            final float bottom = lowerRow.getY() + lowerIcon.getTop() - iconGapPx;
            final boolean dotted =
                    !(parent.getChildViewHolder(upperRow) instanceof ViewHolder)
                            || !(parent.getChildViewHolder(lowerRow) instanceof ViewHolder);
            drawConnector(canvas, x, top, bottom, dotted);
        }

        if (lastPosition == RecyclerView.NO_POSITION) {
            return;
        }
        if (firstPosition > 0) {
            final View row = rows.get(0);
            final View icon = row.findViewById(R.id.type_icon);
            if (icon != null) {
                final float x = row.getLeft() + icon.getLeft() + icon.getWidth() / 2f;
                final float top = row.getY() - row.getHeight() + icon.getBottom() + iconGapPx;
                final float bottom = row.getY() + icon.getTop() - iconGapPx;
                final boolean dotted =
                        adapter.getItemViewType(firstPosition) != StopsAdapter.TYPE_STOP
                                || adapter.getItemViewType(firstPosition - 1) != StopsAdapter.TYPE_STOP;
                drawConnector(canvas, x, top, bottom, dotted);
            }
        }
        if (lastPosition < adapter.getItemCount() - 1) {
            final View row = rows.get(rows.size() - 1);
            final View icon = row.findViewById(R.id.type_icon);
            if (icon != null) {
                final float x = row.getLeft() + icon.getLeft() + icon.getWidth() / 2f;
                final float top = row.getY() + icon.getBottom() + iconGapPx;
                final float bottom = row.getY() + row.getHeight() + icon.getTop() - iconGapPx;
                final boolean dotted =
                        adapter.getItemViewType(lastPosition) != StopsAdapter.TYPE_STOP
                                || adapter.getItemViewType(lastPosition + 1) != StopsAdapter.TYPE_STOP;
                drawConnector(canvas, x, top, bottom, dotted);
            }
        }
    }

    private void drawConnector(@NonNull final Canvas canvas,
                               final float x,
                               final float top,
                               final float bottom,
                               final boolean dotted) {
        if (bottom <= top) {
            return;
        }
        if (dotted) {
            drawThreeDots(canvas, x, top, bottom);
        } else {
            canvas.drawLine(x, top, x, bottom, paint);
        }
    }

    private void drawThreeDots(@NonNull final Canvas canvas,
                               final float x,
                               final float top,
                               final float bottom) {
        final float step = (bottom - top - 2f * dotRadiusPx) / 2f;
        for (int i = 0; i <= 2; i++) {
            canvas.drawCircle(x, top + dotRadiusPx + i * step, dotRadiusPx, paint);
        }
    }
}
