package de.deliveryroutenavigator.organicmaps.places.detail;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

/**
 * Keeps a horizontal {@link ViewPager2} sized to the natural height of its active page when hosted
 * inside a vertically scrolling container such as a {@code NestedScrollView}.
 *
 * <p>{@link ViewPager2} with {@code layout_height="wrap_content"} locks onto the height of the
 * initially measured page and forces taller pages into that height, causing bottom views to be
 * compressed or clipped. This controller measures the active page with an unconstrained height spec
 * and updates the pager's height accordingly (growing immediately if a taller page becomes visible
 * and shrinking once scrolling settles).
 */
final class ViewPager2DynamicHeightController {

    private final ViewPager2 viewPager;
    private final Runnable updateHeightRunnable = this::updateHeightNow;
    private final ViewPager2.OnPageChangeCallback pageChangeCallback =
            new ViewPager2.OnPageChangeCallback() {

                @Override
                public void onPageSelected(final int position) {
                    scheduleUpdate();
                }

                @Override
                public void onPageScrollStateChanged(final int state) {
                    if (state == ViewPager2.SCROLL_STATE_IDLE) {
                        scheduleUpdate();
                    }
                }
            };
    private final View.OnLayoutChangeListener layoutChangeListener =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                final int oldWidth = oldRight - oldLeft;
                final int newWidth = right - left;
                final ViewGroup.LayoutParams params = view.getLayoutParams();
                final boolean heightStillWrapContent =
                        params != null && params.height == ViewGroup.LayoutParams.WRAP_CONTENT;
                if (newWidth > 0 && (newWidth != oldWidth || heightStillWrapContent)) {
                    scheduleUpdate();
                }
            };
    private final RecyclerView.OnChildAttachStateChangeListener childAttachStateChangeListener =
            new RecyclerView.OnChildAttachStateChangeListener() {

                @Override
                public void onChildViewAttachedToWindow(@NonNull final View view) {
                    scheduleUpdate();
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull final View view) {
                    // No-op; shrinking is handled once ViewPager2 reaches SCROLL_STATE_IDLE.
                }
            };

    @Nullable
    private RecyclerView internalRecyclerView;
    private boolean attached;

    ViewPager2DynamicHeightController(@NonNull final ViewPager2 viewPager) {
        this.viewPager = viewPager;
    }

    void attach() {
        if (attached) {
            return;
        }
        attached = true;
        viewPager.registerOnPageChangeCallback(pageChangeCallback);
        viewPager.addOnLayoutChangeListener(layoutChangeListener);
        internalRecyclerView = findInternalRecyclerView();
        if (internalRecyclerView != null) {
            internalRecyclerView.addOnChildAttachStateChangeListener(childAttachStateChangeListener);
        }
        scheduleUpdate();
    }

    void detach() {
        if (!attached) {
            return;
        }
        attached = false;
        viewPager.removeCallbacks(updateHeightRunnable);
        viewPager.unregisterOnPageChangeCallback(pageChangeCallback);
        viewPager.removeOnLayoutChangeListener(layoutChangeListener);
        if (internalRecyclerView != null) {
            internalRecyclerView.removeOnChildAttachStateChangeListener(childAttachStateChangeListener);
            internalRecyclerView = null;
        }
    }

    void scheduleUpdate() {
        if (!attached) {
            return;
        }
        viewPager.removeCallbacks(updateHeightRunnable);
        viewPager.post(updateHeightRunnable);
    }

    static int resolveTargetPagerHeight(
            final int currentLayoutHeight,
            final int currentMeasuredHeight,
            final int desiredHeight,
            final boolean allowShrink) {
        if (desiredHeight <= 0) {
            return currentLayoutHeight;
        }
        if (!allowShrink) {
            final int effectiveCurrentHeight =
                    currentLayoutHeight > 0 ? currentLayoutHeight : currentMeasuredHeight;
            if (effectiveCurrentHeight > 0 && desiredHeight <= effectiveCurrentHeight) {
                return currentLayoutHeight;
            }
        }
        return desiredHeight;
    }

    private void updateHeightNow() {
        if (!attached) {
            return;
        }
        if (viewPager.isInLayout()) {
            scheduleUpdate();
            return;
        }
        final RecyclerView recyclerView =
                internalRecyclerView != null ? internalRecyclerView : findInternalRecyclerView();
        if (recyclerView == null) {
            return;
        }
        final int pageWidth =
                viewPager.getWidth()
                        - viewPager.getPaddingLeft()
                        - viewPager.getPaddingRight()
                        - recyclerView.getPaddingLeft()
                        - recyclerView.getPaddingRight();
        if (pageWidth <= 0) {
            return;
        }
        final boolean isIdle = viewPager.getScrollState() == ViewPager2.SCROLL_STATE_IDLE;
        final int recyclerContentHeight =
                recyclerView.getHeight() - recyclerView.getPaddingTop() - recyclerView.getPaddingBottom();
        final int measuredContentHeight =
                isIdle
                        ? measureCurrentPageHeight(recyclerView, pageWidth, recyclerContentHeight)
                        : measureMaxAttachedPageHeight(recyclerView, pageWidth, recyclerContentHeight);
        if (measuredContentHeight <= 0) {
            return;
        }
        final int desiredHeight =
                measuredContentHeight
                        + recyclerView.getPaddingTop()
                        + recyclerView.getPaddingBottom()
                        + viewPager.getPaddingTop()
                        + viewPager.getPaddingBottom();
        final ViewGroup.LayoutParams layoutParams = viewPager.getLayoutParams();
        if (layoutParams == null) {
            return;
        }
        final int targetHeight =
                resolveTargetPagerHeight(
                        layoutParams.height,
                        viewPager.getHeight(),
                        desiredHeight,
                        isIdle);
        if (targetHeight > 0 && layoutParams.height != targetHeight) {
            layoutParams.height = targetHeight;
            viewPager.setLayoutParams(layoutParams);
        }
    }

    private int measureCurrentPageHeight(
            @NonNull final RecyclerView recyclerView,
            final int pageWidth,
            final int recyclerContentHeight) {
        final RecyclerView.LayoutManager layoutManager = recyclerView.getLayoutManager();
        if (layoutManager == null) {
            return 0;
        }
        final View currentPageView = layoutManager.findViewByPosition(viewPager.getCurrentItem());
        if (currentPageView == null) {
            return 0;
        }
        return measurePageUnconstrainedHeight(currentPageView, pageWidth, recyclerContentHeight);
    }

    private static int measureMaxAttachedPageHeight(
            @NonNull final RecyclerView recyclerView,
            final int pageWidth,
            final int recyclerContentHeight) {
        int maxHeight = 0;
        for (int i = 0; i < recyclerView.getChildCount(); i++) {
            final View child = recyclerView.getChildAt(i);
            if (child != null) {
                final int childHeight =
                        measurePageUnconstrainedHeight(child, pageWidth, recyclerContentHeight);
                maxHeight = Math.max(maxHeight, childHeight);
            }
        }
        return maxHeight;
    }

    private static int measurePageUnconstrainedHeight(
            @NonNull final View pageView,
            final int pageWidth,
            final int recyclerContentHeight) {
        final int horizontalMargins;
        final int verticalMargins;
        if (pageView.getLayoutParams() instanceof final ViewGroup.MarginLayoutParams marginParams) {
            horizontalMargins = marginParams.leftMargin + marginParams.rightMargin;
            verticalMargins = marginParams.topMargin + marginParams.bottomMargin;
        } else {
            horizontalMargins = 0;
            verticalMargins = 0;
        }
        final int childWidth = Math.max(0, pageWidth - horizontalMargins);
        final int widthSpec = View.MeasureSpec.makeMeasureSpec(childWidth, View.MeasureSpec.EXACTLY);
        final int heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        pageView.measure(widthSpec, heightSpec);
        final int unconstrainedHeight = pageView.getMeasuredHeight() + verticalMargins;
        if (recyclerContentHeight > 0 && pageView.getMeasuredHeight() != recyclerContentHeight) {
            final int restoredHeight = Math.max(0, recyclerContentHeight - verticalMargins);
            pageView.measure(
                    widthSpec,
                    View.MeasureSpec.makeMeasureSpec(restoredHeight, View.MeasureSpec.EXACTLY));
        }
        return unconstrainedHeight;
    }

    @Nullable
    private RecyclerView findInternalRecyclerView() {
        if (viewPager.getChildCount() > 0 && viewPager.getChildAt(0) instanceof final RecyclerView recyclerView) {
            return recyclerView;
        }
        return null;
    }
}
