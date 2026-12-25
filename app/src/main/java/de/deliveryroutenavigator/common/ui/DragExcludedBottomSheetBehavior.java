package de.deliveryroutenavigator.common.ui;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.IdRes;
import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

@Keep
public class DragExcludedBottomSheetBehavior<V extends View> extends BottomSheetBehavior<V> {

    private final Rect excludedVisibleRect = new Rect();
    private final int[] parentLocation = new int[2];
    @IdRes
    private int dragExcludedViewId = View.NO_ID;
    private boolean touchStartedInExcludedView;

    @Keep
    public DragExcludedBottomSheetBehavior() {
        super();
    }

    @Keep
    public DragExcludedBottomSheetBehavior(@NonNull final Context context,
                                           @Nullable final AttributeSet attrs) {
        super(context, attrs);
    }

    public void setDragExcludedViewId(@IdRes final int dragExcludedViewId) {
        this.dragExcludedViewId = dragExcludedViewId;
    }

    @Override
    public boolean onInterceptTouchEvent(@NonNull final CoordinatorLayout parent,
                                         @NonNull final V child,
                                         @NonNull final MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchStartedInExcludedView = isPointInExcludedView(parent, child, event);
        }
        if (touchStartedInExcludedView) {
            return false;
        }
        return super.onInterceptTouchEvent(parent, child, event);
    }

    @Override
    public boolean onTouchEvent(@NonNull final CoordinatorLayout parent,
                                @NonNull final V child,
                                @NonNull final MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchStartedInExcludedView = isPointInExcludedView(parent, child, event);
        }
        if (touchStartedInExcludedView) {
            return false;
        }
        return super.onTouchEvent(parent, child, event);
    }

    @Override
    public boolean onStartNestedScroll(@NonNull final CoordinatorLayout coordinatorLayout,
                                       @NonNull final V child,
                                       @NonNull final View directTargetChild,
                                       @NonNull final View target,
                                       final int axes,
                                       final int type) {
        if (touchStartedInExcludedView) {
            return false;
        }
        return super.onStartNestedScroll(coordinatorLayout, child, directTargetChild, target, axes, type);
    }

    @Override
    public boolean onNestedPreFling(@NonNull final CoordinatorLayout coordinatorLayout,
                                    @NonNull final V child,
                                    @NonNull final View target,
                                    final float velocityX,
                                    final float velocityY) {
        if (touchStartedInExcludedView) {
            return false;
        }
        return super.onNestedPreFling(coordinatorLayout, child, target, velocityX, velocityY);
    }

    private boolean isPointInExcludedView(@NonNull final CoordinatorLayout parent,
                                          @NonNull final V child,
                                          @NonNull final MotionEvent event) {
        if (dragExcludedViewId == View.NO_ID) {
            return false;
        }
        final View excludedView = child.findViewById(dragExcludedViewId);
        if (excludedView == null
                || !excludedView.isShown()
                || !excludedView.getGlobalVisibleRect(excludedVisibleRect)) {
            return false;
        }
        parent.getLocationInWindow(parentLocation);
        final int xInWindow = parentLocation[0] + (int) event.getX();
        final int yInWindow = parentLocation[1] + (int) event.getY();
        return excludedVisibleRect.contains(xInWindow, yInWindow);
    }
}
