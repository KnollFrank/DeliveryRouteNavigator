package de.deliveryroutenavigator.common.ui;

import android.view.Window;
import android.view.WindowManager;

import java.util.function.Consumer;

public class WindowUtils {

    private final Window window;

    public enum ScreenState {

        ON,
        OFF
    }

    public WindowUtils(final Window window) {
        this.window = window;
    }

    public static WindowUtils of(final Window window) {
        return new WindowUtils(window);
    }

    public void keepScreen(final ScreenState screenState) {
        this
                .getAddOrClearFlags(screenState)
                .accept(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private Consumer<Integer> getAddOrClearFlags(final ScreenState screenState) {
        return switch (screenState) {
            case ON -> window::addFlags;
            case OFF -> window::clearFlags;
        };
    }
}
