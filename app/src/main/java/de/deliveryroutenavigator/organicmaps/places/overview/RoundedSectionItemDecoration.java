package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import de.deliveryroutenavigator.R;

class RoundedSectionItemDecoration extends RecyclerView.ItemDecoration {

    private final float cornerRadius;
    private final Paint paint;
    private final RectF rect = new RectF();

    RoundedSectionItemDecoration(@NonNull final Context context) {
        this.cornerRadius = context.getResources().getDimension(R.dimen.manage_route_corner_radius);
        this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        this.paint.setColor(ContextCompat.getColor(context, R.color.manage_route_background));
    }

    @Override
    public void onDraw(@NonNull final Canvas canvas,
                       @NonNull final RecyclerView parent,
                       @NonNull final RecyclerView.State state) {
        final RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (adapter == null || parent.getChildCount() == 0) {
            return;
        }

        int top = Integer.MAX_VALUE;
        int bottom = Integer.MIN_VALUE;
        int firstPosition = Integer.MAX_VALUE;
        int lastPosition = RecyclerView.NO_POSITION;
        boolean found = false;

        for (int i = 0; i < parent.getChildCount(); i++) {
            final View child = parent.getChildAt(i);
            final RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            if (child.getTop() < top) {
                top = child.getTop();
            }
            if (child.getBottom() > bottom) {
                bottom = child.getBottom();
            }
            found = true;
            if (vh != null) {
                final int position = vh.getBindingAdapterPosition();
                if (position != RecyclerView.NO_POSITION) {
                    firstPosition = Math.min(firstPosition, position);
                    lastPosition = Math.max(lastPosition, position);
                }
            }
        }
        if (!found) {
            return;
        }

        float rectTop = top;
        float rectBottom = bottom;
        if (lastPosition != RecyclerView.NO_POSITION) {
            if (firstPosition > 0) {
                rectTop = Math.min(rectTop, -cornerRadius);
            }
            if (lastPosition < adapter.getItemCount() - 1) {
                rectBottom = Math.max(rectBottom, parent.getHeight() + cornerRadius);
            }
        }
        final float left = parent.getPaddingLeft();
        final float right = parent.getWidth() - parent.getPaddingRight();
        rect.set(left, rectTop, right, rectBottom);
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint);
    }
}
