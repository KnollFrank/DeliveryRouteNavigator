package de.deliveryroutenavigator;

import static de.deliveryroutenavigator.common.ui.UiUtils.setBottomMargin;
import static de.deliveryroutenavigator.common.ui.UiUtils.setHeight;
import static de.deliveryroutenavigator.common.ui.UiUtils.setTopMargin;

import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import org.jspecify.annotations.NonNull;

import java.util.Optional;

import app.organicmaps.sdk.MapController;
import de.deliveryroutenavigator.common.PixelConverter;
import de.deliveryroutenavigator.common.ui.DragExcludedBottomSheetBehavior;
import de.deliveryroutenavigator.databinding.ActivityMainBinding;

class UiHelper {

    private static final int NO_OFFSET = -1;

    private final ActivityMainBinding binding;
    private final MapController mapController;
    private final PixelConverter pixelConverter;
    private BottomSheetBehavior<?> bottomSheetBehavior;
    private int baseBottomSheetContentPaddingBottom;
    private int topInset;
    private int rightInset;
    private int bottomInset;
    private int lastCompassOffsetX = NO_OFFSET;
    private int lastCompassOffsetY = NO_OFFSET;
    private int lastBottomWidgetsOffsetY = NO_OFFSET;
    private int lastRoutingOffsetY = NO_OFFSET;

    public UiHelper(final ActivityMainBinding binding,
                    final MapController mapController,
                    final PixelConverter pixelConverter) {
        this.binding = binding;
        this.mapController = mapController;
        this.pixelConverter = pixelConverter;
    }

    public void keepMapVisibleAboveBottomSheet(final BottomSheetBehavior<?> bottomSheetBehavior) {
        this.bottomSheetBehavior = bottomSheetBehavior;
        if (bottomSheetBehavior instanceof final DragExcludedBottomSheetBehavior<?> dragExcludedBehavior) {
            dragExcludedBehavior.setDragExcludedViewId(R.id.recyclerViewStops);
        }
        final int basePeekHeight = bottomSheetBehavior.getPeekHeight();
        this.baseBottomSheetContentPaddingBottom = binding.bottomSheetContent.getPaddingBottom();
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
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateCompassOffset());
        binding.myPosition.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateCompassOffset());
        binding.navigationBanner.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> updateCompassOffset());
        binding.navigationPanel.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> makeMapVisibleAboveBottomSheet());
        binding.navigationBottomContainer.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> makeMapVisibleAboveBottomSheet());
        binding.bottomSheet.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    updateBottomSheetContentBottomPadding();
                    makeMapVisibleAboveBottomSheet();
                });
        ViewCompat.setOnApplyWindowInsetsListener(
                binding.getRoot(),
                new OnApplyWindowInsetsListener() {

                    @Override
                    public @NonNull WindowInsetsCompat onApplyWindowInsets(@NonNull final View view, @NonNull final WindowInsetsCompat insets) {
                        final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                        rightInset = systemBars.right;
                        setTopInsets(systemBars.top);
                        setBottomInsets(systemBars.bottom);
                        return insets;
                    }

                    private void setTopInsets(final int topInset) {
                        UiHelper.this.topInset = topInset;
                        setTopMargin(binding.btnBurgerMenu, topInset);
                        setTopMargin(binding.mapButtons, topInset);
                        setTopMargin(binding.navigationBanner, topInset + pixelConverter.dpToPx(12));
                        setHeight(binding.drawerContent.drawerHeaderTopSpacer, topInset + pixelConverter.dpToPx(8));
                        updateCompassOffset();
                    }

                    private void setBottomInsets(final int bottomInset) {
                        UiHelper.this.bottomInset = bottomInset;
                        if (basePeekHeight >= 0) {
                            bottomSheetBehavior.setPeekHeight(basePeekHeight + bottomInset);
                        }
                        updateBottomSheetContentBottomPadding();
                        makeMapVisibleAboveBottomSheet();
                    }
                });
        ViewCompat.requestApplyInsets(binding.getRoot());
        binding.bottomSheet.post(() -> {
            updateBottomSheetContentBottomPadding();
            makeMapVisibleAboveBottomSheet();
        });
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
        final int desiredPaddingBottom = baseBottomSheetContentPaddingBottom + bottomInset + hiddenBottomPx;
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
            final int offsetX = Math.max(rightInset, rootWidth - myPositionCenterX - defaultCompassMarginX);
            final int offsetY = Math.max(topInset, myPositionBottom);
            return Optional.of(new CompassOffset(offsetX, offsetY));
        }
        if (binding.navigationBanner.getVisibility() == View.VISIBLE) {
            if (binding.navigationBanner.getHeight() <= 0) {
                return Optional.empty();
            }
            final int offsetY = Math.max(topInset, binding.navigationBanner.getBottom());
            return Optional.of(new CompassOffset(rightInset, offsetY));
        }
        return Optional.of(new CompassOffset(rightInset, topInset));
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
        return bottomInset;
    }

    private Optional<Integer> getRoutingOffsetY(final ActivityMainBinding binding) {
        final int rootHeight = binding.main.getHeight();
        if (rootHeight <= 0) {
            return Optional.empty();
        }
        final int collapsedBottomSheetHeight = getCollapsedBottomSheetHeight();
        final int offsetY;
        if (binding.navigationPanel.getVisibility() == View.VISIBLE) {
            if (binding.navigationPanel.getHeight() <= 0 || binding.navigationBottomContainer.getHeight() <= 0) {
                return Optional.empty();
            }
            final int panelTopInMain = binding.navigationBottomContainer.getTop() + binding.navigationPanel.getTop();
            final int navigationPanelHeight = Math.max(0, rootHeight - panelTopInMain);
            offsetY = Math.max(collapsedBottomSheetHeight, navigationPanelHeight);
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
        if (binding.navigationPanel.getVisibility() == View.VISIBLE) {
            if (binding.navigationPanel.getHeight() <= 0 || binding.navigationBottomContainer.getHeight() <= 0) {
                return Optional.empty();
            }
            final int panelTopInMain = binding.navigationBottomContainer.getTop() + binding.navigationPanel.getTop();
            final int navigationPanelHeight = Math.max(0, rootHeight - panelTopInMain);
            return Optional.of(Math.max(bottomSheetHeight, navigationPanelHeight));
        }
        return Optional.of(bottomSheetHeight);
    }
}
