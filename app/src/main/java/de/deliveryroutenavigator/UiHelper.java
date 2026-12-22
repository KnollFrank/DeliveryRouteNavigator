package de.deliveryroutenavigator;

import static de.deliveryroutenavigator.common.ui.UiHelper.setBottomMargin;
import static de.deliveryroutenavigator.common.ui.UiHelper.setHeight;
import static de.deliveryroutenavigator.common.ui.UiHelper.setTopMargin;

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
import de.deliveryroutenavigator.databinding.ActivityMainBinding;

class UiHelper {

    private static final int NO_OFFSET = -1;

    private final ActivityMainBinding binding;
    private final MapController mapController;
    private final PixelConverter pixelConverter;
    private BottomSheetBehavior<?> bottomSheetBehavior;
    private int bottomInset;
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
        final int basePeekHeight = bottomSheetBehavior.getPeekHeight();
        final int baseBottomSheetContentPaddingBottom = binding.bottomSheetContent.getPaddingBottom();
        bottomSheetBehavior.addBottomSheetCallback(
                new BottomSheetBehavior.BottomSheetCallback() {

                    @Override
                    public void onStateChanged(@androidx.annotation.NonNull final View bottomSheetView, final int newState) {
                        makeMapVisibleAboveBottomSheet();
                    }

                    @Override
                    public void onSlide(@androidx.annotation.NonNull final View bottomSheetView, final float slideOffset) {
                        makeMapVisibleAboveBottomSheet();
                    }
                });
        binding.navigationPanel.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> makeMapVisibleAboveBottomSheet());
        binding.navigationBottomContainer.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> makeMapVisibleAboveBottomSheet());
        binding.bottomSheet.addOnLayoutChangeListener(
                (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> makeMapVisibleAboveBottomSheet());
        ViewCompat.setOnApplyWindowInsetsListener(
                binding.getRoot(),
                new OnApplyWindowInsetsListener() {

                    @Override
                    public @NonNull WindowInsetsCompat onApplyWindowInsets(@NonNull final View view, @NonNull final WindowInsetsCompat insets) {
                        final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                        setTopInsets(systemBars.top);
                        setBottomInsets(systemBars.bottom);
                        return insets;
                    }

                    private void setTopInsets(final int topInset) {
                        setTopMargin(binding.btnBurgerMenu, topInset);
                        setTopMargin(binding.mapButtons, topInset);
                        setTopMargin(binding.navigationBanner, topInset + pixelConverter.dpToPx(12));
                        setHeight(binding.drawerContent.drawerHeaderTopSpacer, topInset + pixelConverter.dpToPx(8));
                    }

                    private void setBottomInsets(final int bottomInset) {
                        UiHelper.this.bottomInset = bottomInset;
                        if (basePeekHeight >= 0) {
                            bottomSheetBehavior.setPeekHeight(basePeekHeight + bottomInset);
                        }
                        binding.bottomSheetContent.setPadding(
                                binding.bottomSheetContent.getPaddingLeft(),
                                binding.bottomSheetContent.getPaddingTop(),
                                binding.bottomSheetContent.getPaddingRight(),
                                baseBottomSheetContentPaddingBottom + bottomInset);
                        makeMapVisibleAboveBottomSheet();
                    }
                });
        ViewCompat.requestApplyInsets(binding.getRoot());
        binding.bottomSheet.post(this::makeMapVisibleAboveBottomSheet);
    }

    public void makeMapVisibleAboveBottomSheet() {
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
