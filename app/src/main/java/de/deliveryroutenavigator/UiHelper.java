package de.deliveryroutenavigator;

import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.Insets;
import androidx.core.view.OnApplyWindowInsetsListener;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;

import org.jspecify.annotations.NonNull;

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
        ViewCompat.setOnApplyWindowInsetsListener(
                binding.getRoot(),
                new OnApplyWindowInsetsListener() {

                    @Override
                    public @NonNull WindowInsetsCompat onApplyWindowInsets(@NonNull final View view, @NonNull final WindowInsetsCompat insets) {
                        final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                        final int topInset = systemBars.top;
                        setTopMargin(binding.btnBurgerMenu, topInset);
                        setTopMargin(binding.mapButtons, topInset);
                        final ViewGroup.LayoutParams spacerParams = binding.drawerContent.drawerHeaderTopSpacer.getLayoutParams();
                        spacerParams.height = topInset + pixelConverter.dpToPx(8);
                        binding.drawerContent.drawerHeaderTopSpacer.setLayoutParams(spacerParams);
                        return insets;
                    }
                });
        ViewCompat.requestApplyInsets(binding.getRoot());
        mapController.updateBottomWidgetsOffset(-1, pixelConverter.dpToPx(120));
    }

    private static void setTopMargin(final View view, final int topInset) {
        if (view.getLayoutParams() instanceof final ViewGroup.MarginLayoutParams params) {
            params.topMargin = topInset;
            view.setLayoutParams(params);
        }
    }
}
