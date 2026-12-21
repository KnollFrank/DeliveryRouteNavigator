package de.deliveryroutenavigator.common.ui;

import android.view.View;
import android.view.ViewGroup;

public class UiHelper {

    private UiHelper() {
    }

    public static void setTopMargin(final View view, final int topMargin) {
        if (view.getLayoutParams() instanceof final ViewGroup.MarginLayoutParams marginLayoutParams) {
            marginLayoutParams.topMargin = topMargin;
            view.setLayoutParams(marginLayoutParams);
        }
    }

    public static void setBottomMargin(final View view, final int bottomMargin) {
        if (view.getLayoutParams() instanceof final ViewGroup.MarginLayoutParams marginLayoutParams) {
            marginLayoutParams.bottomMargin = bottomMargin;
            view.setLayoutParams(marginLayoutParams);
        }
    }

    public static void setHeight(final View view, final int height) {
        final ViewGroup.LayoutParams layoutParams = view.getLayoutParams();
        layoutParams.height = height;
        view.setLayoutParams(layoutParams);
    }
}
