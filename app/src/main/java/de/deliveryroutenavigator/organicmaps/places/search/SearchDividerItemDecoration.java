package de.deliveryroutenavigator.organicmaps.places.search;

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

class SearchDividerItemDecoration extends RecyclerView.ItemDecoration {

    private final Drawable divider;
    private final int heightPx;
    private final int defaultInsetPx;
    private final int historyInsetStartPx;

    SearchDividerItemDecoration(@NonNull final Context context) {
        final int dividerColor =
                MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorOutlineVariant,
                        Color.LTGRAY);
        this.divider = new ColorDrawable(dividerColor);
        this.heightPx = context.getResources().getDimensionPixelSize(R.dimen.manage_route_divider_height);
        this.defaultInsetPx = context.getResources().getDimensionPixelSize(R.dimen.search_margin_base);
        this.historyInsetStartPx =
                context.getResources().getDimensionPixelSize(R.dimen.search_history_divider_inset_start);
    }

    @Override
    public void onDraw(@NonNull final Canvas canvas,
                       @NonNull final RecyclerView parent,
                       @NonNull final RecyclerView.State state) {
        final RecyclerView.Adapter<?> rawAdapter = parent.getAdapter();
        if (!(rawAdapter instanceof final PlacesSearchAdapter adapter)) {
            return;
        }
        final int parentLeft = parent.getPaddingLeft();
        final int parentRight = parent.getWidth() - parent.getPaddingRight();
        final boolean isRtl = parent.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

        for (int i = 0; i < parent.getChildCount(); i++) {
            final View child = parent.getChildAt(i);
            final RecyclerView.ViewHolder vh = parent.getChildViewHolder(child);
            final int pos = vh != null ? vh.getBindingAdapterPosition() : RecyclerView.NO_POSITION;
            if (!adapter.shouldDrawDividerAfter(pos)) {
                continue;
            }
            final int insetStart = adapter.isHistoryItem(pos) ? historyInsetStartPx : defaultInsetPx;
            final int insetEnd = defaultInsetPx;
            final int left = parentLeft + (isRtl ? insetEnd : insetStart);
            final int right = parentRight - (isRtl ? insetStart : insetEnd);
            final int top = child.getBottom();
            divider.setBounds(left, top, right, top + heightPx);
            divider.draw(canvas);
        }
    }
}
