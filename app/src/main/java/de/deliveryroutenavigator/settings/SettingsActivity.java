package de.deliveryroutenavigator.settings;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;
import java.util.Objects;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.OrganicMaps;
import app.organicmaps.sdk.downloader.MapManager;
import de.deliveryroutenavigator.DeliveryRouteNavigatorApplication;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivitySettingsBinding;
import de.deliveryroutenavigator.organicmaps.OrganicMapsInitializer;
import de.deliveryroutenavigator.overlay.NavigationOverlayPermissionHelper;
import de.deliveryroutenavigator.overlay.NavigationOverlayService;

public class SettingsActivity extends AppCompatActivity {

    private static final int OPTION_INTERNAL = 0;

    private ActivitySettingsBinding binding;
    private SettingsPreferences settingsPreferences;
    private boolean engineReady;
    private boolean updatingOverlaySwitch;

    public static void start(@NonNull final Context context) {
        context.startActivity(new Intent(context, SettingsActivity.class));
    }

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        settingsPreferences = SettingsPreferences.of(this);

        applyInsets();
        setupToolbar();

        binding.itemNavigationApp.setOnClickListener(view -> showNavigationAppDialog());
        binding.itemNavigationOverlay.setOnClickListener(view -> onNavigationOverlayRowClicked());
        binding.switchNavigationOverlay.setOnCheckedChangeListener(
                (buttonView, isChecked) -> onNavigationOverlaySwitchChanged(isChecked));
        binding.itemDownloadServer.setOnClickListener(view -> showDownloadServerDialog());
        binding.itemDownloadServer.setEnabled(false);
        updateNavigationAppSummary();
        updateNavigationOverlayState();

        final OrganicMaps organicMaps = DeliveryRouteNavigatorApplication.getInstance(this).getOrganicMaps();
        if (Map.isEngineCreated()) {
            onEngineReady();
        } else {
            OrganicMapsInitializer.initializeOrganicMapsAndThen(this, organicMaps, ignored -> onEngineReady());
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNavigationAppSummary();
        updateNavigationOverlayState();
        if (engineReady) {
            updateDownloadServerSummary();
        }
    }

    private void onEngineReady() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        engineReady = true;
        binding.itemDownloadServer.setEnabled(true);
        updateDownloadServerSummary();
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot, (view, insets) -> {
            final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.appBar.setPadding(0, systemBars.top, 0, 0);
            view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
            return insets.inset(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
        });
        ViewCompat.requestApplyInsets(binding.settingsRoot);
    }

    private void setupToolbar() {
        binding.toolbar.setNavigationIcon(R.drawable.ic_arrow_back);
        binding.toolbar.setNavigationOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
    }

    private void updateNavigationAppSummary() {
        final NavigationAppSelection selection = settingsPreferences.getSingleStopNavigationApp();
        binding.tvNavigationAppSummary.setText(
                InstalledNavigationAppsResolver.resolveDisplayLabel(this, selection));
    }

    private void updateNavigationOverlayState() {
        final boolean overlayEnabled = settingsPreferences.isExternalNavigationOverlayEnabled();
        final boolean externalSelected = settingsPreferences.getSingleStopNavigationApp().isExternal();
        final boolean permissionGranted = NavigationOverlayPermissionHelper.canDrawOverlays(this);

        updatingOverlaySwitch = true;
        binding.switchNavigationOverlay.setChecked(overlayEnabled);
        updatingOverlaySwitch = false;

        if (!overlayEnabled) {
            binding.tvNavigationOverlaySummary.setText(R.string.settings_navigation_overlay_disabled);
        } else if (!permissionGranted) {
            binding.tvNavigationOverlaySummary.setText(R.string.settings_navigation_overlay_permission_required);
        } else if (!externalSelected) {
            binding.tvNavigationOverlaySummary.setText(R.string.settings_navigation_overlay_internal_hint);
        } else {
            binding.tvNavigationOverlaySummary.setText(R.string.settings_navigation_overlay_enabled);
        }
    }

    private void onNavigationOverlayRowClicked() {
        final boolean overlayEnabled = settingsPreferences.isExternalNavigationOverlayEnabled();
        if (overlayEnabled && !NavigationOverlayPermissionHelper.canDrawOverlays(this)) {
            startActivity(NavigationOverlayPermissionHelper.createOverlayPermissionSettingsIntent(this));
            return;
        }
        binding.switchNavigationOverlay.toggle();
    }

    private void onNavigationOverlaySwitchChanged(final boolean isChecked) {
        if (updatingOverlaySwitch) {
            return;
        }
        settingsPreferences.setExternalNavigationOverlayEnabled(isChecked);
        if (isChecked) {
            if (!NavigationOverlayPermissionHelper.canDrawOverlays(this)) {
                startActivity(NavigationOverlayPermissionHelper.createOverlayPermissionSettingsIntent(this));
            }
        } else {
            NavigationOverlayService.stop(this);
        }
        updateNavigationOverlayState();
    }

    private void updateDownloadServerSummary() {
        final String currentServer = MapManager.getDownloadServer();
        binding.tvDownloadServerSummary.setText(
                currentServer != null ? currentServer : getString(R.string.settings_download_server_default));
    }

    private void showNavigationAppDialog() {
        final NavigationAppSelection currentSelection = settingsPreferences.getSingleStopNavigationApp();
        final List<InstalledNavigationApp> installedApps =
                InstalledNavigationAppsResolver.getInstalledNavigationApps(this);

        final CharSequence[] options = new CharSequence[installedApps.size() + 1];
        options[OPTION_INTERNAL] = getString(R.string.settings_navigation_app_internal);

        int checkedItem = currentSelection.isInternal() ? OPTION_INTERNAL : -1;
        for (int i = 0; i < installedApps.size(); i++) {
            final InstalledNavigationApp app = installedApps.get(i);
            options[i + 1] = app.label();
            if (currentSelection.isExternal()
                    && Objects.equals(app.packageName(), currentSelection.packageName())) {
                checkedItem = i + 1;
            }
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_navigation_app)
                .setSingleChoiceItems(options, checkedItem, (dialog, which) -> {
                    if (which == OPTION_INTERNAL) {
                        settingsPreferences.setSingleStopNavigationApp(NavigationAppSelection.internal());
                    } else {
                        final InstalledNavigationApp selectedApp = installedApps.get(which - 1);
                        settingsPreferences.setSingleStopNavigationApp(
                                NavigationAppSelection.external(selectedApp.packageName(), selectedApp.label()));
                    }
                    updateNavigationAppSummary();
                    updateNavigationOverlayState();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showDownloadServerDialog() {
        if (!engineReady) {
            return;
        }

        final String currentServer = MapManager.getDownloadServer();
        final TextInputLayout inputLayout = new TextInputLayout(this);
        inputLayout.setHint(getString(R.string.settings_download_server_hint));

        final TextInputEditText editText = new TextInputEditText(inputLayout.getContext());
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        editText.setSingleLine(true);
        editText.setText(currentServer != null ? currentServer : OrganicMapsInitializer.DEFAULT_LOCAL_DOWNLOAD_SERVER);
        inputLayout.addView(editText);

        final int horizontalPadding = Math.round(24 * getResources().getDisplayMetrics().density);
        final int topPadding = Math.round(12 * getResources().getDisplayMetrics().density);
        final FrameLayout container = new FrameLayout(this);
        container.setPadding(horizontalPadding, topPadding, horizontalPadding, 0);
        container.addView(inputLayout);

        final AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_download_server)
                .setView(container)
                .setPositiveButton(R.string.settings_download_server_save, null)
                .setNeutralButton(R.string.settings_download_server_reset, null)
                .setNegativeButton(R.string.cancel, null)
                .create();

        dialog.setOnShowListener(ignored -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                final String url = editText.getText() != null ? editText.getText().toString().trim() : "";
                if (url.isEmpty()) {
                    resetDownloadServer(dialog);
                    return;
                }
                try {
                    if (MapManager.setDownloadServer(url)) {
                        settingsPreferences.markDownloadServerInitialized();
                        updateDownloadServerSummary();
                        dialog.dismiss();
                    } else {
                        inputLayout.setError(getString(R.string.settings_download_server_invalid));
                    }
                } catch (final IllegalStateException exception) {
                    Toast.makeText(this, R.string.settings_download_server_active_download, Toast.LENGTH_LONG).show();
                }
            });

            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> resetDownloadServer(dialog));
        });

        dialog.show();
    }

    private void resetDownloadServer(@NonNull final AlertDialog dialog) {
        try {
            MapManager.resetDownloadServer();
            settingsPreferences.markDownloadServerInitialized();
            updateDownloadServerSummary();
            dialog.dismiss();
        } catch (final IllegalStateException exception) {
            Toast.makeText(this, R.string.settings_download_server_active_download, Toast.LENGTH_LONG).show();
        }
    }
}
