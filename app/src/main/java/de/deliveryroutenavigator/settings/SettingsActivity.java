package de.deliveryroutenavigator.settings;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;
import java.util.Objects;

import de.deliveryroutenavigator.BuildConfig;
import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivitySettingsBinding;
import de.deliveryroutenavigator.legal.LegalActivity;
import de.deliveryroutenavigator.legal.LegalLinks;
import de.deliveryroutenavigator.organicmaps.routing.StopDurationDialogHelper;
import de.deliveryroutenavigator.overlay.NavigationOverlayPermissionHelper;
import de.deliveryroutenavigator.overlay.NavigationOverlayService;
import de.deliveryroutenavigator.update.AppUpdateController;

public class SettingsActivity extends AppCompatActivity {

    private static final int OPTION_INTERNAL = 0;

    private ActivitySettingsBinding binding;
    private SettingsPreferences settingsPreferences;
    private AppUpdateController appUpdateController;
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
        appUpdateController = new AppUpdateController(this);

        applyInsets();
        setupToolbar();

        binding.itemNavigationApp.setOnClickListener(view -> showNavigationAppDialog());
        binding.itemNavigationOverlay.setOnClickListener(view -> onNavigationOverlayRowClicked());
        binding.switchNavigationOverlay.setOnCheckedChangeListener(
                (buttonView, isChecked) -> onNavigationOverlaySwitchChanged(isChecked));
        binding.itemDefaultStopDuration.setOnClickListener(view -> showDefaultStopDurationDialog());
        binding.tvAppUpdateSummary.setText(
                getString(R.string.settings_app_update_summary, BuildConfig.VERSION_NAME));
        binding.itemAppUpdate.setOnClickListener(view -> appUpdateController.checkManually());
        binding.itemCoffee.setOnClickListener(
                view -> LegalLinks.openUrl(this, LegalLinks.PAYPAL_COFFEE_URL));
        binding.itemLegal.setOnClickListener(view -> LegalActivity.start(this));

        updateNavigationAppSummary();
        updateNavigationOverlayState();
        updateDefaultStopDurationSummary();
    }

    @Override
    protected void onDestroy() {
        if (appUpdateController != null) {
            appUpdateController.destroy();
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNavigationAppSummary();
        updateNavigationOverlayState();
        updateDefaultStopDurationSummary();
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

    private void updateDefaultStopDurationSummary() {
        final int durationSeconds = settingsPreferences.getDefaultStopServiceDurationSeconds();
        binding.tvDefaultStopDurationSummary.setText(
                getString(
                        R.string.settings_default_stop_duration_summary,
                        StopDurationDialogHelper.formatDuration(this, durationSeconds)));
    }

    private void showDefaultStopDurationDialog() {
        StopDurationDialogHelper.showDefaultDurationPicker(
                this,
                settingsPreferences.getDefaultStopServiceDurationSeconds(),
                selectedSeconds -> {
                    settingsPreferences.setDefaultStopServiceDurationSeconds(selectedSeconds);
                    updateDefaultStopDurationSummary();
                });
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
}
