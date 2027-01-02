package de.deliveryroutenavigator.organicmaps.routing;

import android.content.Context;
import android.text.InputType;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.function.Consumer;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.settings.SettingsPreferences;

/**
 * Shared dialog helper for choosing either the app-wide default stop duration or an individual
 * stop's custom service duration.
 */
public final class StopDurationDialogHelper {

    private static final int[] PRESET_DURATION_SECONDS = {
            0, 30, 60, 120, 180, 300, 600, 900
    };

    private StopDurationDialogHelper() {
    }

    @NonNull
    public static String formatDuration(@NonNull final Context context, final int durationSeconds) {
        return TimeWindowFormatter.formatStopDuration(
                durationSeconds,
                context.getString(R.string.time_unit_minute),
                context.getString(R.string.time_unit_second));
    }

    /**
     * Shows a picker for the app-wide default stop duration (always returns a non-null duration
     * in seconds).
     */
    public static void showDefaultDurationPicker(@NonNull final Context context,
                                                 final int currentDurationSeconds,
                                                 @NonNull final Consumer<Integer> onSelectedSeconds) {
        showPicker(
                context,
                R.string.settings_default_stop_duration_dialog_title,
                false,
                currentDurationSeconds,
                currentDurationSeconds,
                selected -> {
                    if (selected != null) {
                        onSelectedSeconds.accept(selected);
                    }
                });
    }

    /**
     * Shows a picker for an individual stop's service duration. Selecting the "Default" entry passes
     * {@code null} to {@code onSelectedSeconds}.
     */
    public static void showStopDurationPicker(@NonNull final Context context,
                                              @Nullable final Integer currentCustomDurationSeconds,
                                              final int defaultDurationSeconds,
                                              @NonNull final Consumer<Integer> onSelectedSeconds) {
        showPicker(
                context,
                R.string.stop_detail_service_duration_dialog_title,
                true,
                currentCustomDurationSeconds,
                defaultDurationSeconds,
                onSelectedSeconds);
    }

    private static void showPicker(@NonNull final Context context,
                                   @StringRes final int titleRes,
                                   final boolean includeDefaultOption,
                                   @Nullable final Integer currentDurationSeconds,
                                   final int defaultDurationSeconds,
                                   @NonNull final Consumer<Integer> onSelectedSeconds) {
        final int offset = includeDefaultOption ? 1 : 0;
        final int customIndex = offset + PRESET_DURATION_SECONDS.length;
        final CharSequence[] labels = new CharSequence[customIndex + 1];

        int checkedIndex = -1;
        if (includeDefaultOption) {
            labels[0] = context.getString(
                    R.string.stop_detail_service_duration_default,
                    formatDuration(context, defaultDurationSeconds));
            if (currentDurationSeconds == null) {
                checkedIndex = 0;
            }
        }
        for (int i = 0; i < PRESET_DURATION_SECONDS.length; i++) {
            final int preset = PRESET_DURATION_SECONDS[i];
            labels[offset + i] = formatDuration(context, preset);
            if (currentDurationSeconds != null && currentDurationSeconds == preset) {
                checkedIndex = offset + i;
            }
        }
        labels[customIndex] = context.getString(R.string.stop_detail_service_duration_custom);
        if (checkedIndex == -1 && currentDurationSeconds != null) {
            checkedIndex = customIndex;
        }

        new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setSingleChoiceItems(labels, checkedIndex, (dialog, which) -> {
                    dialog.dismiss();
                    if (includeDefaultOption && which == 0) {
                        onSelectedSeconds.accept(null);
                    } else if (which == customIndex) {
                        final int initialSeconds =
                                currentDurationSeconds != null ? currentDurationSeconds : defaultDurationSeconds;
                        showCustomMinutesDialog(context, titleRes, initialSeconds, onSelectedSeconds);
                    } else {
                        onSelectedSeconds.accept(PRESET_DURATION_SECONDS[which - offset]);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static void showCustomMinutesDialog(@NonNull final Context context,
                                                @StringRes final int titleRes,
                                                final int initialSeconds,
                                                @NonNull final Consumer<Integer> onSelectedSeconds) {
        final EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint(R.string.stop_detail_service_duration_custom_hint);
        final int initialMinutes = Math.round(initialSeconds / 60f);
        input.setText(String.valueOf(initialMinutes));
        input.setSelection(input.getText().length());

        final int horizontalPadding = Math.round(24 * context.getResources().getDisplayMetrics().density);
        final int topPadding = Math.round(12 * context.getResources().getDisplayMetrics().density);
        final FrameLayout container = new FrameLayout(context);
        container.setPadding(horizontalPadding, topPadding, horizontalPadding, 0);
        container.addView(input);

        new MaterialAlertDialogBuilder(context)
                .setTitle(titleRes)
                .setView(container)
                .setPositiveButton(R.string.ok, (dialog, which) -> {
                    final String raw = input.getText() != null ? input.getText().toString().trim() : "";
                    try {
                        final int minutes = Integer.parseInt(raw);
                        final int maxMinutes = SettingsPreferences.MAX_STOP_SERVICE_DURATION_SECONDS / 60;
                        if (minutes < 0 || minutes > maxMinutes) {
                            Toast.makeText(
                                            context,
                                            R.string.stop_detail_service_duration_invalid,
                                            Toast.LENGTH_SHORT)
                                    .show();
                            return;
                        }
                        onSelectedSeconds.accept(minutes * 60);
                    } catch (final NumberFormatException e) {
                        Toast.makeText(
                                        context,
                                        R.string.stop_detail_service_duration_invalid,
                                        Toast.LENGTH_SHORT)
                                .show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
