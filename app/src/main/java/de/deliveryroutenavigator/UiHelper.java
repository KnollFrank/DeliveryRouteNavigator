package de.deliveryroutenavigator;

import static de.deliveryroutenavigator.common.ui.UiUtils.setBottomMargin;
import static de.deliveryroutenavigator.common.ui.UiUtils.setHeight;
import static de.deliveryroutenavigator.common.ui.UiUtils.setTopMargin;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import org.jspecify.annotations.NonNull;

import java.util.Optional;

import app.organicmaps.sdk.MapController;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;
import de.deliveryroutenavigator.organicmaps.routing.ZoomHelper;

class UiHelper {

    private static final int NO_OFFSET = -1;
    private static final int ENTIRE_ROUTE_BUTTON_GAP_DP = 12;
    private static final float ENTIRE_ROUTE_INTERACTIVE_ALPHA_THRESHOLD = 0.05f;
    private static final int FIT_ROUTE_HORIZONTAL_PADDING_DP = 36;
    private static final int FIT_ROUTE_TOP_PADDING_DP = 64;
    private static final int FIT_ROUTE_BOTTOM_PADDING_DP = 48;
    private static final int FIT_ROUTE_MIN_VISIBLE_HEIGHT_DP = 120;
    private static final int STOP_NAV_ARROW_FALLBACK_HEIGHT_DP = 48;

    private final ActivityMainBinding binding;
    private final MapController mapController;
    private final PixelConverter pixelConverter;
    private BottomSheetBehavior<?> bottomSheetBehavior;
    private int baseBottomSheetContentPaddingBottom;
    private boolean routeHasStops;
    private int topInset;
    private int imeBottomInset;
    private int lastCompassOffsetX = NO_OFFSET;
    private int lastCompassOffsetY = NO_OFFSET;
    private int lastBottomWidgetsOffsetY = NO_OFFSET;
    private int lastRoutingOffsetY = NO_OFFSET;
    private final Runnable syncBottomSheetLayoutRunnable = () -> {
        updateBottomSheetContentBottomPadding();
        makeMapVisibleAboveBottomSheet();
    };

    record EntireRouteButtonPlacement(float translationY, float alpha, boolean interactive) {
    }

    public UiHelper(final ActivityMainBinding binding,
                    final MapController mapController,
                    final PixelConverter pixelConverter) {
        this.binding = binding;
        this.mapController = mapController;
        this.pixelConverter = pixelConverter;
    }

    public void setRouteHasStops(final boolean routeHasStops) {
        this.routeHasStops = routeHasStops;
        updateEntireRouteButtonVisibility();
        updateEntireRouteButtonPosition();
    }

    public void keepMapVisibleAboveBottomSheet(final BottomSheetBehavior<?> bottomSheetBehavior) {
        this.bottomSheetBehavior = bottomSheetBehavior;
        final int baseExpandedOffset = bottomSheetBehavior.getExpandedOffset();
        this.baseBottomSheetContentPaddingBottom = binding.bottomSheetContent.getPaddingBottom();
        if (binding.btnEntireRoute.getLayoutParams() instanceof final CoordinatorLayout.LayoutParams params) {
            params.setBehavior(new CoordinatorLayout.Behavior<>() {

                @Override
                public boolean layoutDependsOn(
                        @androidx.annotation.NonNull final CoordinatorLayout parent,
                        @androidx.annotation.NonNull final View child,
                        @androidx.annotation.NonNull final View dependency) {
                    return dependency == binding.bottomSheet
                            || dependency == binding.mapButtons
                            || dependency == binding.navigationPanel
                            || dependency == binding.arrivalPanel;
                }

                @Override
                public boolean onDependentViewChanged(
                        @androidx.annotation.NonNull final CoordinatorLayout parent,
                        @androidx.annotation.NonNull final View child,
                        @androidx.annotation.NonNull final View dependency) {
                    updateEntireRouteButtonPosition();
                    return false;
                }

                @Override
                public boolean onLayoutChild(
                        @androidx.annotation.NonNull final CoordinatorLayout parent,
                        @androidx.annotation.NonNull final View child,
                        final int layoutDirection) {
                    parent.onLayoutChild(child, layoutDirection);
                    updateEntireRouteButtonPosition();
                    return true;
                }
            });
        }
        bottomSheetBehavior.addBottomSheetCallback(
                new BottomSheetBehavior.BottomSheetCallback() {

                    @Override
                    public void onStateChanged(@androidx.annotation.NonNull final View bottomSheetView, final int newState) {
                        updateBottomSheetContentBottomPadding();
                        makeMapVisibleAboveBottomSheet();
                    }

                    @Override
                    public void onSlide(@androidx.annotation.NonNull final View bottomSheetView, final float slideOffset) {
                        makeMapVisibleAboveBottomSheet();
                    }
                });
        binding.mapButtons.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    updateCompassOffset();
                    scheduleBottomSheetLayoutSync();
                });
        binding.myPosition.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    updateCompassOffset();
                    scheduleBottomSheetLayoutSync();
                });
        binding.navigationBanner.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateCompassOffset());
        binding.navigationPanel.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> scheduleBottomSheetLayoutSync());
        binding.arrivalPanel.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> scheduleBottomSheetLayoutSync());
        binding.navigationBottomContainer.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> scheduleBottomSheetLayoutSync());
        // BottomSheetBehavior.onLayoutChild lays out bottomSheet at top=0 before calling
        // ViewCompat.offsetTopAndBottom; defer reading bottomSheet.getTop() until after layout completes.
        binding.bottomSheet.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        scheduleBottomSheetLayoutSync());
        binding.bottomSheetBody.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateStopNavigationArrowsPosition());
        binding.btnBottomSheetPreviousStop.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateStopNavigationArrowsPosition());
        binding.btnBottomSheetNextStop.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateStopNavigationArrowsPosition());
        ViewCompat.setOnApplyWindowInsetsListener(
                binding.activityRoot,
                new OnApplyWindowInsetsListener() {

                    @Override
                    public @NonNull WindowInsetsCompat onApplyWindowInsets(@NonNull final View view, @NonNull final WindowInsetsCompat insets) {
                        final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                        final Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
                        view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
                        setTopInsets(systemBars.top);
                        setImeBottomInset(computeRemainingImeBottomInset(ime.bottom, systemBars.bottom));
                        scheduleBottomSheetLayoutSync();
                        return insets.inset(systemBars.left, 0, systemBars.right, systemBars.bottom);
                    }

                    private void setTopInsets(final int topInset) {
                        UiHelper.this.topInset = topInset;
                        setTopMargin(binding.btnBurgerMenu, topInset);
                        setTopMargin(binding.mapButtons, topInset);
                        setTopMargin(binding.navigationBanner, topInset + pixelConverter.dpToPx(12));
                        setHeight(binding.drawerContent.drawerHeaderTopSpacer, topInset + pixelConverter.dpToPx(8));
                        bottomSheetBehavior.setExpandedOffset(Math.max(baseExpandedOffset, topInset));
                        updateCompassOffset();
                        updateEntireRouteButtonPosition();
                    }

                    private void setImeBottomInset(final int imeBottomInset) {
                        UiHelper.this.imeBottomInset = imeBottomInset;
                        updateBottomSheetContentBottomPadding();
                        makeMapVisibleAboveBottomSheet();
                    }
                });
        ViewCompat.requestApplyInsets(binding.activityRoot);
        scheduleBottomSheetLayoutSync();
    }

    static int computeRemainingImeBottomInset(final int imeBottom, final int systemBarBottom) {
        return Math.max(0, imeBottom - systemBarBottom);
    }

    private void scheduleBottomSheetLayoutSync() {
        binding.bottomSheet.removeCallbacks(syncBottomSheetLayoutRunnable);
        binding.bottomSheet.post(syncBottomSheetLayoutRunnable);
    }

    public Optional<ZoomHelper.Viewport> getVisibleMapViewport() {
        final int mapHeight = binding.map.getHeight();
        if (mapHeight <= 0) {
            return Optional.empty();
        }
        return getVisibleMapViewport(getBottomSheetTop(mapHeight));
    }

    public Optional<ZoomHelper.Viewport> getVisibleMapViewportAboveHalfExpandedBottomSheet() {
        final int mapHeight = binding.map.getHeight();
        if (mapHeight <= 0) {
            return Optional.empty();
        }
        final int halfExpandedSheetTop = getHalfExpandedBottomSheetTop(mapHeight);
        return getVisibleMapViewport(Math.min(getBottomSheetTop(mapHeight), halfExpandedSheetTop));
    }

    private Optional<ZoomHelper.Viewport> getVisibleMapViewport(final int sheetTop) {
        final int mapWidth = binding.map.getWidth();
        final int mapHeight = binding.map.getHeight();
        if (mapWidth <= 0 || mapHeight <= 0) {
            return Optional.empty();
        }
        final int horizontalPadding = pixelConverter.dpToPx(FIT_ROUTE_HORIZONTAL_PADDING_DP);
        final int visibleLeft = Math.min(horizontalPadding, mapWidth / 4);
        final int visibleRight = Math.max(visibleLeft + 1, mapWidth - visibleLeft);
        final int topPadding = topInset + pixelConverter.dpToPx(FIT_ROUTE_TOP_PADDING_DP);
        final int bottomPadding = pixelConverter.dpToPx(FIT_ROUTE_BOTTOM_PADDING_DP);
        final int minVisibleHeight = pixelConverter.dpToPx(FIT_ROUTE_MIN_VISIBLE_HEIGHT_DP);

        final int candidateBottom = sheetTop - bottomPadding;
        final int effectiveBottom;
        if (candidateBottom - topPadding >= minVisibleHeight) {
            effectiveBottom = candidateBottom;
        } else {
            final int collapsedSheetTop = mapHeight - getCollapsedBottomSheetHeight();
            effectiveBottom = Math.max(topPadding + 1, collapsedSheetTop - bottomPadding);
        }
        final int effectiveTop = Math.min(topPadding, effectiveBottom - 1);
        final float density = binding.getRoot().getResources().getDisplayMetrics().density;
        final ZoomHelper.Viewport viewport =
                new ZoomHelper.Viewport(
                        mapWidth,
                        mapHeight,
                        visibleLeft,
                        effectiveTop,
                        visibleRight,
                        effectiveBottom,
                        density);
        return viewport.isValid() ? Optional.of(viewport) : Optional.empty();
    }

    private int getHalfExpandedBottomSheetTop(final int rootHeight) {
        final float halfExpandedRatio = bottomSheetBehavior != null
                ? bottomSheetBehavior.getHalfExpandedRatio()
                : 0.5f;
        return Math.round(rootHeight * (1.0f - halfExpandedRatio));
    }

    private void updateBottomSheetContentBottomPadding() {
        if (bottomSheetBehavior == null) {
            return;
        }
        final int state = bottomSheetBehavior.getState();
        if (state == BottomSheetBehavior.STATE_DRAGGING || state == BottomSheetBehavior.STATE_SETTLING) {
            return;
        }
        final int hiddenBottomPx = binding.bottomSheet.getHeight() > 0 ? Math.max(0, binding.bottomSheet.getTop()) : 0;
        final int desiredPaddingBottom = baseBottomSheetContentPaddingBottom + imeBottomInset + hiddenBottomPx;
        if (binding.bottomSheetContent.getPaddingBottom() == desiredPaddingBottom) {
            return;
        }
        if (binding.bottomSheetContent.isInLayout()) {
            binding.bottomSheetContent.post(this::updateBottomSheetContentBottomPadding);
            return;
        }
        binding.bottomSheetContent.setPadding(
                binding.bottomSheetContent.getPaddingLeft(),
                binding.bottomSheetContent.getPaddingTop(),
                binding.bottomSheetContent.getPaddingRight(),
                desiredPaddingBottom);
    }

    public void makeMapVisibleAboveBottomSheet() {
        updateCompassOffset();
        updateEntireRouteButtonVisibility();
        updateEntireRouteButtonPosition();
        updateStopNavigationArrowsPosition();
        if (updateNavigationBottomContainerMargin()) {
            return;
        }
        this
                .getVisibleBottomSheetHeight(binding)
                .ifPresent(offsetY -> {
                    if (offsetY != lastBottomWidgetsOffsetY) {
                        lastBottomWidgetsOffsetY = offsetY;
                        mapController.updateBottomWidgetsOffset(-1, offsetY);
                    }
                });
        this
                .getRoutingOffsetY(binding)
                .ifPresent(offsetY -> {
                    if (offsetY != lastRoutingOffsetY) {
                        lastRoutingOffsetY = offsetY;
                        mapController.updateMyPositionRoutingOffset(offsetY);
                    }
                });
    }

    private void updateEntireRouteButtonVisibility() {
        final boolean shouldShow = routeHasStops && getActiveBottomOverlayPanel() == null;
        final int desiredVisibility = shouldShow ? View.VISIBLE : View.GONE;
        if (binding.btnEntireRoute.getVisibility() != desiredVisibility) {
            binding.btnEntireRoute.setVisibility(desiredVisibility);
        }
    }

    private void updateEntireRouteButtonPosition() {
        if (binding.btnEntireRoute.getVisibility() != View.VISIBLE) {
            return;
        }
        final int rootHeight = binding.main.getHeight();
        final int buttonHeight = binding.btnEntireRoute.getHeight();
        if (rootHeight <= 0 || buttonHeight <= 0) {
            return;
        }
        final int gapPx = pixelConverter.dpToPx(ENTIRE_ROUTE_BUTTON_GAP_DP);
        final int sheetTop = getBottomSheetTop(rootHeight);
        final int minTop = getEntireRouteButtonMinTop(gapPx);
        final EntireRouteButtonPlacement placement =
                computeEntireRouteButtonPlacement(
                        binding.btnEntireRoute.getTop(),
                        buttonHeight,
                        sheetTop,
                        minTop,
                        gapPx);
        binding.btnEntireRoute.setTranslationY(placement.translationY());
        binding.btnEntireRoute.setAlpha(placement.alpha());
        binding.btnEntireRoute.setClickable(placement.interactive());
        binding.btnEntireRoute.setFocusable(placement.interactive());
    }

    static EntireRouteButtonPlacement computeEntireRouteButtonPlacement(
            final int buttonLayoutTop,
            final int buttonHeight,
            final int sheetTop,
            final int minTop,
            final int gapPx) {
        final int desiredTop = sheetTop - gapPx - buttonHeight;
        final int actualTop = Math.max(minTop, desiredTop);
        final float translationY = actualTop - buttonLayoutTop;
        final int overlap = Math.max(0, minTop - desiredTop);
        final float alpha = buttonHeight > 0
                ? Math.max(0.0f, Math.min(1.0f, 1.0f - (overlap / (float) buttonHeight)))
                : 1.0f;
        final boolean interactive = alpha > ENTIRE_ROUTE_INTERACTIVE_ALPHA_THRESHOLD;
        return new EntireRouteButtonPlacement(translationY, alpha, interactive);
    }

    public void updateStopNavigationArrowsPosition() {
        final boolean previousVisible = binding.btnBottomSheetPreviousStop.getVisibility() == View.VISIBLE;
        final boolean nextVisible = binding.btnBottomSheetNextStop.getVisibility() == View.VISIBLE;
        if (!previousVisible && !nextVisible) {
            return;
        }
        final int rootHeight = binding.main.getHeight();
        if (rootHeight <= 0) {
            return;
        }
        final int buttonHeight = resolveStopNavigationArrowHeight();
        final int sheetTop = getBottomSheetTop(rootHeight);
        final float translationY =
                computeStopNavigationArrowsTranslationY(
                        rootHeight,
                        sheetTop,
                        binding.bottomSheetBody.getTop(),
                        imeBottomInset,
                        buttonHeight);
        if (previousVisible) {
            binding.btnBottomSheetPreviousStop.setTranslationY(translationY);
        }
        if (nextVisible) {
            binding.btnBottomSheetNextStop.setTranslationY(translationY);
        }
    }

    private int resolveStopNavigationArrowHeight() {
        if (binding.btnBottomSheetPreviousStop.getHeight() > 0) {
            return binding.btnBottomSheetPreviousStop.getHeight();
        }
        if (binding.btnBottomSheetNextStop.getHeight() > 0) {
            return binding.btnBottomSheetNextStop.getHeight();
        }
        return pixelConverter.dpToPx(STOP_NAV_ARROW_FALLBACK_HEIGHT_DP);
    }

    static float computeStopNavigationArrowsTranslationY(
            final int rootHeight,
            final int sheetTop,
            final int bodyTopInSheet,
            final int bottomInset,
            final int buttonHeight) {
        final int visibleSheetHeight = Math.max(0, rootHeight - sheetTop - bottomInset);
        final int visibleBodyHeight = Math.max(0, visibleSheetHeight - bodyTopInSheet);
        final float maxTop = Math.max(0f, visibleBodyHeight - buttonHeight);
        final float desiredTop = (visibleSheetHeight - buttonHeight) / 2f - bodyTopInSheet;
        return Math.max(0f, Math.min(maxTop, desiredTop));
    }

    private int getBottomSheetTop(final int rootHeight) {
        if (binding.bottomSheet.getVisibility() == View.VISIBLE && binding.bottomSheet.getHeight() > 0) {
            return binding.bottomSheet.getTop();
        }
        return rootHeight;
    }

    private int getEntireRouteButtonMinTop(final int gapPx) {
        final int topSafe = topInset + gapPx;
        if (binding.mapButtons.getVisibility() == View.VISIBLE
                && binding.myPosition.getVisibility() == View.VISIBLE
                && binding.myPosition.getHeight() > 0) {
            final int myPositionBottom = binding.mapButtons.getTop() + binding.myPosition.getBottom();
            return Math.max(topSafe, myPositionBottom + gapPx);
        }
        return topSafe;
    }

    private void updateCompassOffset() {
        getCompassOffset()
                .ifPresent(offset -> {
                    if (offset.x() != lastCompassOffsetX || offset.y() != lastCompassOffsetY) {
                        lastCompassOffsetX = offset.x();
                        lastCompassOffsetY = offset.y();
                        mapController.updateCompassOffset(offset.x(), offset.y());
                    }
                });
    }

    private Optional<CompassOffset> getCompassOffset() {
        final int rootWidth = binding.main.getWidth();
        if (rootWidth <= 0) {
            return Optional.empty();
        }
        if (binding.mapButtons.getVisibility() == View.VISIBLE
                && binding.myPosition.getVisibility() == View.VISIBLE) {
            if (binding.myPosition.getWidth() <= 0 || binding.myPosition.getHeight() <= 0) {
                return Optional.empty();
            }
            final int myPositionBottom = binding.mapButtons.getTop() + binding.myPosition.getBottom();
            final int myPositionCenterX =
                    binding.mapButtons.getLeft()
                            + binding.myPosition.getLeft()
                            + binding.myPosition.getWidth() / 2;
            final int defaultCompassMarginX =
                    binding.getRoot().getResources().getDimensionPixelSize(app.organicmaps.sdk.R.dimen.margin_compass)
                            + binding.getRoot().getResources().getDimensionPixelSize(app.organicmaps.sdk.R.dimen.nav_frame_padding);
            final int offsetX = Math.max(0, rootWidth - myPositionCenterX - defaultCompassMarginX);
            final int offsetY = Math.max(topInset, myPositionBottom);
            return Optional.of(new CompassOffset(offsetX, offsetY));
        }
        if (binding.navigationBanner.getVisibility() == View.VISIBLE) {
            if (binding.navigationBanner.getHeight() <= 0) {
                return Optional.empty();
            }
            final int offsetY = Math.max(topInset, binding.navigationBanner.getBottom());
            return Optional.of(new CompassOffset(0, offsetY));
        }
        return Optional.of(new CompassOffset(0, topInset));
    }

    private record CompassOffset(int x, int y) {
    }

    private boolean updateNavigationBottomContainerMargin() {
        final int desiredMargin = getCollapsedBottomSheetHeight() + pixelConverter.dpToPx(12);
        if (binding.navigationBottomContainer.getLayoutParams() instanceof final ViewGroup.MarginLayoutParams params
                && params.bottomMargin != desiredMargin) {
            setBottomMargin(binding.navigationBottomContainer, desiredMargin);
            return true;
        }
        return false;
    }

    private int getCollapsedBottomSheetHeight() {
        if (binding.bottomSheet.getVisibility() == View.VISIBLE
                && bottomSheetBehavior != null
                && bottomSheetBehavior.getPeekHeight() >= 0) {
            return bottomSheetBehavior.getPeekHeight();
        }
        return 0;
    }

    @Nullable
    private View getActiveBottomOverlayPanel() {
        if (binding.navigationPanel.getVisibility() == View.VISIBLE) {
            return binding.navigationPanel;
        }
        if (binding.arrivalPanel.getVisibility() == View.VISIBLE) {
            return binding.arrivalPanel;
        }
        return null;
    }

    private Optional<Integer> getRoutingOffsetY(final ActivityMainBinding binding) {
        final int rootHeight = binding.main.getHeight();
        if (rootHeight <= 0) {
            return Optional.empty();
        }
        final int collapsedBottomSheetHeight = getCollapsedBottomSheetHeight();
        final int offsetY;
        final View activePanel = getActiveBottomOverlayPanel();
        if (activePanel != null) {
            if (activePanel.getHeight() <= 0 || binding.navigationBottomContainer.getHeight() <= 0) {
                return Optional.empty();
            }
            final int panelTopInMain = binding.navigationBottomContainer.getTop() + activePanel.getTop();
            final int panelHeight = Math.max(0, rootHeight - panelTopInMain);
            offsetY = Math.max(collapsedBottomSheetHeight, panelHeight);
        } else {
            offsetY = collapsedBottomSheetHeight;
        }
        return Optional.of(Math.min(offsetY, rootHeight / 2));
    }

    private Optional<Integer> getVisibleBottomSheetHeight(final ActivityMainBinding binding) {
        final int rootHeight = binding.main.getHeight();
        if (rootHeight <= 0) {
            return Optional.empty();
        }
        final int bottomSheetHeight =
                binding.bottomSheet.getVisibility() == View.VISIBLE && binding.bottomSheet.getTop() > 0 ?
                        Math.max(0, rootHeight - binding.bottomSheet.getTop()) :
                        getCollapsedBottomSheetHeight();
        final View activePanel = getActiveBottomOverlayPanel();
        if (activePanel != null) {
            if (activePanel.getHeight() <= 0 || binding.navigationBottomContainer.getHeight() <= 0) {
                return Optional.empty();
            }
            final int panelTopInMain = binding.navigationBottomContainer.getTop() + activePanel.getTop();
            final int panelHeight = Math.max(0, rootHeight - panelTopInMain);
            return Optional.of(Math.max(bottomSheetHeight, panelHeight));
        }
        return Optional.of(bottomSheetHeight);
    }
}
