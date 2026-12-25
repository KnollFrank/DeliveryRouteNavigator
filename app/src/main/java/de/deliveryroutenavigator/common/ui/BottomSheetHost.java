package de.deliveryroutenavigator.common.ui;

import androidx.annotation.NonNull;

public interface BottomSheetHost {

    void expandBottomSheet();

    void setStopNavigationArrows(
            boolean showPrevious,
            boolean showNext,
            @NonNull Runnable onPreviousClick,
            @NonNull Runnable onNextClick);

    void clearStopNavigationArrows();
}
