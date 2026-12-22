package de.deliveryroutenavigator.organicmaps.places.overview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.color.MaterialColors;

import de.deliveryroutenavigator.R;

class SectionDividerItemDecoration extends RecyclerView.ItemDecoration {

    private final Drawable divider;
    private final int heightPx;
    private final int insetStartPx;

    SectionDividerItemDecoration(@NonNull final Context context) {
        final int dividerColor =
                MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorOutlineVariant,
                        Color.LTGRAY);
        this.divider = new ColorDrawable(dividerColor);
        this.heightPx = context.getResources().getDimensionPixelSize(R.dimen.manage_route_divider_height);
        this.insetStartPx = context.getResources().getDimensionPixelSize(R.dimen.manage_route_divider_inset_start);
    }

    @Override
    public void onDraw(@NonNull final Canvas canvas,
                       @NonNull final RecyclerView parent,
                       @NonNull final RecyclerView.State state) {
        final RecyclerView.Adapter<?> adapter = parent.getAdapter();
        if (adapter == null) {
            return;
        }
        final int itemCount = adapter.getItemCount();
        final int left = parent.getPaddingLeft() + insetStartPx;
        final int right = parent.getWidth() - parent.getPaddingRight();
        for (int i = 0; i < parent.getChildCount(); i++) {
            final View child = parent.getChildAt(i);
            final RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            final int pos = vh != null ? vh.getBindingAdapterPosition() : RecyclerView.NO_POSITION;
            if (pos >= 0 && pos < itemCount - 1) {
                final int top = child.getBottom();
                divider.setBounds(left, top, right, top + heightPx);
                divider.draw(canvas);
            }
        }
    }
}
