package de.deliveryroutenavigator.organicmaps.routing;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.android.material.color.MaterialColors;

import app.organicmaps.sdk.Framework;
import app.organicmaps.sdk.sound.TtsPlayer;
import app.organicmaps.sdk.util.Config;
import de.deliveryroutenavigator.R;

class VoiceGuidanceController {

    private static final float DISABLED_ICON_ALPHA = 0.38f;
    private static final float ENABLED_ICON_ALPHA = 1.0f;

    private final Context context;
    private final ImageButton toggleButton;
    private final Runnable stateChangedListener = this::updateButton;

    public VoiceGuidanceController(@NonNull final Context context,
                                   @NonNull final ImageButton toggleButton) {
        this.context = context;
        this.toggleButton = toggleButton;
        this.toggleButton.setOnClickListener(_view -> onToggleClicked());
        updateButton();
    }

    void start() {
        TtsPlayer.addStateChangedListener(stateChangedListener);
        updateButton();
    }

    void stop() {
        TtsPlayer.removeStateChangedListener(stateChangedListener);
    }

    void playPendingNotifications() {
        final String[] turnNotifications =
                Framework.nativeGenerateNotifications(Config.TTS.getAnnounceStreets());
        if (turnNotifications != null && turnNotifications.length > 0) {
            TtsPlayer.INSTANCE.playTurnNotifications(turnNotifications);
        }
    }

    void stopSpeaking() {
        TtsPlayer.INSTANCE.stop();
    }

    private void onToggleClicked() {
        switch (TtsPlayer.getState()) {
            case READY_ON -> {
                TtsPlayer.setEnabled(false);
                TtsPlayer.INSTANCE.stop();
            }
            case READY_OFF -> TtsPlayer.setEnabled(true);
            case NEEDS_LANGUAGE -> {
                Toast
                        .makeText(context, R.string.navigation_voice_needs_language, Toast.LENGTH_LONG)
                        .show();
                openSystemTtsSettings();
            }
            case UNAVAILABLE -> Toast
                    .makeText(context, R.string.navigation_voice_unavailable, Toast.LENGTH_LONG)
                    .show();
            case INITIALIZING -> {
                // Ignore taps until TTS initialization completes.
            }
        }
    }

    private void openSystemTtsSettings() {
        try {
            final Intent intent =
                    new Intent("com.android.settings.TTS_SETTINGS")
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        } catch (final ActivityNotFoundException ignored) {
            // Toast already informs the user if system TTS settings cannot be opened.
        }
    }

    private void updateButton() {
        switch (TtsPlayer.getState()) {
            case READY_ON -> {
                toggleButton.setImageResource(R.drawable.ic_voice_on);
                toggleButton.setImageTintList(
                        ColorStateList.valueOf(
                                MaterialColors.getColor(toggleButton, androidx.appcompat.R.attr.colorPrimary)));
                toggleButton.setAlpha(ENABLED_ICON_ALPHA);
                toggleButton.setContentDescription(context.getString(R.string.navigation_voice_on));
            }
            case READY_OFF -> {
                toggleButton.setImageResource(R.drawable.ic_voice_off);
                toggleButton.setImageTintList(
                        ColorStateList.valueOf(
                                MaterialColors.getColor(toggleButton, com.google.android.material.R.attr.colorOnSurface)));
                toggleButton.setAlpha(ENABLED_ICON_ALPHA);
                toggleButton.setContentDescription(context.getString(R.string.navigation_voice_off));
            }
            case INITIALIZING -> setInactiveState(R.string.navigation_voice_initializing);
            case NEEDS_LANGUAGE -> setInactiveState(R.string.navigation_voice_needs_language);
            case UNAVAILABLE -> setInactiveState(R.string.navigation_voice_unavailable);
        }
    }

    private void setInactiveState(final int contentDescriptionRes) {
        toggleButton.setImageResource(R.drawable.ic_voice_off);
        toggleButton.setImageTintList(
                ColorStateList.valueOf(
                        MaterialColors.getColor(toggleButton, com.google.android.material.R.attr.colorOnSurface)));
        toggleButton.setAlpha(DISABLED_ICON_ALPHA);
        toggleButton.setContentDescription(context.getString(contentDescriptionRes));
    }
}
