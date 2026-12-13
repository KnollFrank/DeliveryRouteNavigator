package de.deliveryroutenavigator;

import static de.deliveryroutenavigator.common.ui.UiHelper.setHeight;
import static de.deliveryroutenavigator.common.ui.UiHelper.setTopMargin;

import android.view.View;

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

    private final ActivityMainBinding binding;
    private final MapController mapController;
    private final PixelConverter pixelConverter;

    public UiHelper(final ActivityMainBinding binding,
                    final MapController mapController,
                    final PixelConverter pixelConverter) {
        this.binding = binding;
        this.mapController = mapController;
        this.pixelConverter = pixelConverter;
    }

    public void keepMapVisibleAboveBottomSheet(final BottomSheetBehavior<?> bottomSheetBehavior) {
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
        ViewCompat.setOnApplyWindowInsetsListener(
                binding.getRoot(),
                new OnApplyWindowInsetsListener() {

                    @Override
                    public @NonNull WindowInsetsCompat onApplyWindowInsets(@NonNull final View view, @NonNull final WindowInsetsCompat insets) {
                        setTopInsets(getTopOfSystemBars(insets));
                        return insets;
                    }

                    private static int getTopOfSystemBars(final WindowInsetsCompat insets) {
                        return insets
                                .getInsets(WindowInsetsCompat.Type.systemBars())
                                .top;
                    }

                    private void setTopInsets(final int topInset) {
                        setTopMargin(binding.btnBurgerMenu, topInset);
                        setTopMargin(binding.mapButtons, topInset);
                        setHeight(binding.drawerContent.drawerHeaderTopSpacer, topInset + pixelConverter.dpToPx(8));
                    }
                });
        ViewCompat.requestApplyInsets(binding.getRoot());
        binding.bottomSheet.post(this::makeMapVisibleAboveBottomSheet);
    }

    private void makeMapVisibleAboveBottomSheet() {
        this
                .getVisibleBottomSheetHeight(binding)
                .ifPresent(visibleBottomSheetHeight -> mapController.updateBottomWidgetsOffset(-1, visibleBottomSheetHeight));
    }

    private Optional<Integer> getVisibleBottomSheetHeight(final ActivityMainBinding binding) {
        final int rootHeight = binding.main.getHeight();
        return rootHeight > 0 ?
                Optional.of(Math.max(0, rootHeight - binding.bottomSheet.getTop())) :
                Optional.empty();
    }
}
