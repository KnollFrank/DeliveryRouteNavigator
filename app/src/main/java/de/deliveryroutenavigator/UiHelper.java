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
    private static final int MAP_BUTTONS_GAP_DP = 12;
    private static final int MAP_ATTRIBUTION_GAP_DP = 8;
    private static final float MAP_BUTTONS_INTERACTIVE_ALPHA_THRESHOLD = 0.05f;
    private static final int FIT_ROUTE_HORIZONTAL_PADDING_DP = 24;
    private static final int FIT_ROUTE_TOP_PADDING_DP = 36;
    private static final int FIT_ROUTE_BOTTOM_PADDING_DP = 24;
    private static final int FIT_ROUTE_MIN_VISIBLE_HEIGHT_DP = 120;
    private static final float BASELINE_DENSITY_DPI = 160.0f;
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

    record MapButtonsPlacement(float translationY, float alpha, boolean interactive) {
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
        updateMapButtonsPosition();
    }

    public void keepMapVisibleAboveBottomSheet(final BottomSheetBehavior<?> bottomSheetBehavior) {
        this.bottomSheetBehavior = bottomSheetBehavior;
        final int baseExpandedOffset = bottomSheetBehavior.getExpandedOffset();
        this.baseBottomSheetContentPaddingBottom = binding.bottomSheetContent.getPaddingBottom();
        if (binding.mapButtons.getLayoutParams() instanceof final CoordinatorLayout.LayoutParams params) {
            params.setBehavior(new CoordinatorLayout.Behavior<>() {

                @Override
                public boolean layoutDependsOn(
                        @androidx.annotation.NonNull final CoordinatorLayout parent,
                        @androidx.annotation.NonNull final View child,
                        @androidx.annotation.NonNull final View dependency) {
                    return dependency == binding.bottomSheet
                            || dependency == binding.navigationBottomContainer
                            || dependency == binding.navigationPanel
                            || dependency == binding.arrivalPanel;
                }

                @Override
                public boolean onDependentViewChanged(
                        @androidx.annotation.NonNull final CoordinatorLayout parent,
                        @androidx.annotation.NonNull final View child,
                        @androidx.annotation.NonNull final View dependency) {
                    updateMapButtonsPosition();
                    return false;
                }

                @Override
                public boolean onLayoutChild(
                        @androidx.annotation.NonNull final CoordinatorLayout parent,
                        @androidx.annotation.NonNull final View child,
                        final int layoutDirection) {
                    parent.onLayoutChild(child, layoutDirection);
                    updateMapButtonsPosition();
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
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateMapButtonsPosition());
        binding.tvMapAttribution.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateMapAttributionPosition());
        binding.btnRecenter.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateMapAttributionPosition());
        binding.btnBurgerMenu.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                        updateMapAttributionPosition());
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
                        setTopMargin(binding.navigationBanner, topInset + pixelConverter.dpToPx(12));
                        setHeight(binding.drawerContent.drawerHeaderTopSpacer, topInset + pixelConverter.dpToPx(8));
                        bottomSheetBehavior.setExpandedOffset(Math.max(baseExpandedOffset, topInset));
                        updateCompassOffset();
                        updateMapButtonsPosition();
                        updateMapAttributionPosition();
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
        return getVisibleMapViewport(getMapButtonsAnchorTop(mapHeight));
    }

    public Optional<ZoomHelper.Viewport> getVisibleMapViewportAboveHalfExpandedBottomSheet() {
        final int mapHeight = binding.map.getHeight();
        if (mapHeight <= 0) {
            return Optional.empty();
        }
        final int halfExpandedSheetTop = getHalfExpandedBottomSheetTop(mapHeight);
        return getVisibleMapViewport(Math.min(getMapButtonsAnchorTop(mapHeight), halfExpandedSheetTop));
    }

    private Optional<ZoomHelper.Viewport> getVisibleMapViewport(final int bottomObstructionTop) {
        final int mapWidth = binding.map.getWidth();
        final int mapHeight = binding.map.getHeight();
        final int topObstructionBottom = getTopObstructionBottom();
        final int horizontalPadding = pixelConverter.dpToPx(FIT_ROUTE_HORIZONTAL_PADDING_DP);
        final int topPadding = topObstructionBottom + pixelConverter.dpToPx(FIT_ROUTE_TOP_PADDING_DP);
        final int bottomPadding = pixelConverter.dpToPx(FIT_ROUTE_BOTTOM_PADDING_DP);
        final int minVisibleHeight = pixelConverter.dpToPx(FIT_ROUTE_MIN_VISIBLE_HEIGHT_DP);
        final int collapsedSheetTop = mapHeight - getCollapsedBottomSheetHeight();
        final float density = resolveMapDensity();
        return computeVisibleMapViewport(
                mapWidth,
                mapHeight,
                horizontalPadding,
                topPadding,
                bottomPadding,
                minVisibleHeight,
                bottomObstructionTop,
                collapsedSheetTop,
                density);
    }

    static Optional<ZoomHelper.Viewport> computeVisibleMapViewport(
            final int mapWidth,
            final int mapHeight,
            final int horizontalPadding,
            final int topPadding,
            final int bottomPadding,
            final int minVisibleHeight,
            final int bottomObstructionTop,
            final int collapsedSheetTop,
            final float density) {
        if (mapWidth <= 0 || mapHeight <= 0 || density <= 0.0f) {
            return Optional.empty();
        }
        final int visibleLeft = Math.min(horizontalPadding, mapWidth / 4);
        final int visibleRight = Math.max(visibleLeft + 1, mapWidth - visibleLeft);
        final int candidateBottom = bottomObstructionTop - bottomPadding;
        final int effectiveBottom;
        if (candidateBottom - topPadding >= minVisibleHeight) {
            effectiveBottom = candidateBottom;
        } else {
            effectiveBottom = Math.max(topPadding + 1, collapsedSheetTop - bottomPadding);
        }
        final int effectiveTop = Math.min(topPadding, effectiveBottom - 1);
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

    private int getTopObstructionBottom() {
        if (binding.navigationBanner.getVisibility() == View.VISIBLE && binding.navigationBanner.getHeight() > 0) {
            return Math.max(topInset, binding.navigationBanner.getBottom());
        }
        return topInset;
    }

    private float resolveMapDensity() {
        final int densityDpi = binding.getRoot().getResources().getConfiguration().densityDpi;
        if (densityDpi > 0) {
            return densityDpi / BASELINE_DENSITY_DPI;
        }
        return binding.getRoot().getResources().getDisplayMetrics().density;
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
        updateMapButtonsPosition();
        updateMapAttributionPosition();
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

    private void updateMapButtonsPosition() {
        if (binding.mapButtons.getVisibility() != View.VISIBLE) {
            return;
        }
        final int rootHeight = binding.main.getHeight();
        final int containerHeight = binding.mapButtons.getHeight();
        if (rootHeight <= 0 || containerHeight <= 0) {
            return;
        }
        final int gapPx = pixelConverter.dpToPx(MAP_BUTTONS_GAP_DP);
        final int anchorTop = getMapButtonsAnchorTop(rootHeight);
        final int minTop = getMapButtonsMinTop(gapPx);
        final MapButtonsPlacement placement =
                computeMapButtonsPlacement(
                        binding.mapButtons.getTop(),
                        containerHeight,
                        anchorTop,
                        minTop,
                        gapPx);
        binding.mapButtons.setTranslationY(placement.translationY());
        binding.mapButtons.setAlpha(placement.alpha());
        binding.myPosition.setClickable(placement.interactive());
        binding.myPosition.setFocusable(placement.interactive());
        binding.btnEntireRoute.setClickable(placement.interactive());
        binding.btnEntireRoute.setFocusable(placement.interactive());
        updateMapAttributionPosition();
    }

    private void updateMapAttributionPosition() {
        if (binding.tvMapAttribution.getVisibility() != View.VISIBLE) {
            return;
        }
        final int rootHeight = binding.main.getHeight();
        final int attributionHeight = binding.tvMapAttribution.getHeight();
        if (rootHeight <= 0 || attributionHeight <= 0) {
            return;
        }
        final int gapPx = pixelConverter.dpToPx(MAP_ATTRIBUTION_GAP_DP);
        final int anchorTop = getMapAttributionAnchorTop(rootHeight);
        final int minTop = getMapAttributionMinTop(gapPx);
        final MapButtonsPlacement placement =
                computeMapButtonsPlacement(
                        binding.tvMapAttribution.getTop(),
                        attributionHeight,
                        anchorTop,
                        minTop,
                        gapPx);
        binding.tvMapAttribution.setTranslationY(placement.translationY());
        binding.tvMapAttribution.setAlpha(placement.alpha());
        binding.tvMapAttribution.setClickable(placement.interactive());
        binding.tvMapAttribution.setFocusable(placement.interactive());
    }

    private int getMapAttributionAnchorTop(final int rootHeight) {
        final int baseAnchorTop = getMapButtonsAnchorTop(rootHeight);
        if (binding.btnRecenter.getVisibility() == View.VISIBLE
                && binding.btnRecenter.getHeight() > 0
                && binding.navigationBottomContainer.getHeight() > 0) {
            final int recenterTopInMain =
                    binding.navigationBottomContainer.getTop() + binding.btnRecenter.getTop();
            return Math.min(baseAnchorTop, recenterTopInMain);
        }
        return baseAnchorTop;
    }

    private int getMapAttributionMinTop(final int gapPx) {
        final int baseMinTop = topInset + gapPx;
        if (binding.btnBurgerMenu.getVisibility() == View.VISIBLE && binding.btnBurgerMenu.getBottom() > 0) {
            return Math.max(baseMinTop, binding.btnBurgerMenu.getBottom() + gapPx);
        }
        return baseMinTop;
    }

    static MapButtonsPlacement computeMapButtonsPlacement(
            final int containerLayoutTop,
            final int containerHeight,
            final int anchorTop,
            final int minTop,
            final int gapPx) {
        final int desiredTop = anchorTop - gapPx - containerHeight;
        final int actualTop = Math.max(minTop, desiredTop);
        final float translationY = actualTop - containerLayoutTop;
        final int overlap = Math.max(0, minTop - desiredTop);
        final float alpha = containerHeight > 0
                ? Math.max(0.0f, Math.min(1.0f, 1.0f - (overlap / (float) containerHeight)))
                : 1.0f;
        final boolean interactive = alpha > MAP_BUTTONS_INTERACTIVE_ALPHA_THRESHOLD;
        return new MapButtonsPlacement(translationY, alpha, interactive);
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

    private int getMapButtonsAnchorTop(final int rootHeight) {
        final int sheetTop = getBottomSheetTop(rootHeight);
        final View activePanel = getActiveBottomOverlayPanel();
        if (activePanel != null
                && activePanel.getHeight() > 0
                && binding.navigationBottomContainer.getHeight() > 0) {
            final int panelTopInMain = binding.navigationBottomContainer.getTop() + activePanel.getTop();
            return Math.min(sheetTop, panelTopInMain);
        }
        return sheetTop;
    }

    private int getMapButtonsMinTop(final int gapPx) {
        return topInset + gapPx;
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
