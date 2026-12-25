package de.deliveryroutenavigator.settings;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivitySettingsBinding;

public class SettingsActivity extends AppCompatActivity {

    private static final int OPTION_INTERNAL = 0;
    private static final int OPTION_GOOGLE_MAPS = 1;
    private static final int OPTION_OTHER = 2;

    private ActivitySettingsBinding binding;
    private SettingsPreferences settingsPreferences;

    public static void start(@NonNull final Context context) {
        context.startActivity(new Intent(context, SettingsActivity.class));
    }

    @Override
    protected void onCreate(@Nullable final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        settingsPreferences = SettingsPreferences.of(this);

        applyInsets();
        setupToolbar();

        binding.itemNavigationApp.setOnClickListener(view -> showNavigationAppDialog());
        updateNavigationAppSummary();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNavigationAppSummary();
    }

    private void applyInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsRoot, (view, insets) -> {
            final Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.appBar.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            binding.settingsRoot.setPadding(0, 0, 0, systemBars.bottom);
            return insets;
        });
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

    private void showNavigationAppDialog() {
        final NavigationAppSelection currentSelection = settingsPreferences.getSingleStopNavigationApp();
        final String otherLabel =
                currentSelection.type() == NavigationAppSelection.Type.OTHER
                        ? getString(
                                R.string.settings_navigation_app_other_selected,
                                InstalledNavigationAppsResolver.resolveDisplayLabel(this, currentSelection))
                        : getString(R.string.settings_navigation_app_other);

        final CharSequence[] options = new CharSequence[]{
                getString(R.string.settings_navigation_app_internal),
                getString(R.string.settings_navigation_app_google_maps),
                otherLabel
        };

        final int checkedItem = switch (currentSelection.type()) {
            case DELIVERY_ROUTE_NAVIGATOR -> OPTION_INTERNAL;
            case GOOGLE_MAPS -> OPTION_GOOGLE_MAPS;
            case OTHER -> OPTION_OTHER;
        };

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_navigation_app)
                .setSingleChoiceItems(options, checkedItem, (dialog, which) -> {
                    dialog.dismiss();
                    switch (which) {
                        case OPTION_INTERNAL -> {
                            settingsPreferences.setSingleStopNavigationApp(NavigationAppSelection.internal());
                            updateNavigationAppSummary();
                        }
                        case OPTION_GOOGLE_MAPS -> {
                            settingsPreferences.setSingleStopNavigationApp(NavigationAppSelection.googleMaps());
                            updateNavigationAppSummary();
                        }
                        case OPTION_OTHER -> showOtherNavigationAppsDialog(currentSelection);
                        default -> {
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showOtherNavigationAppsDialog(@NonNull final NavigationAppSelection currentSelection) {
        final List<InstalledNavigationApp> installedApps =
                InstalledNavigationAppsResolver.getOtherNavigationApps(this);
        if (installedApps.isEmpty()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.settings_navigation_app_other_title)
                    .setMessage(R.string.settings_navigation_app_other_empty)
                    .setPositiveButton(R.string.ok, null)
                    .show();
            return;
        }

        final CharSequence[] labels = new CharSequence[installedApps.size()];
        int checkedItem = -1;
        for (int i = 0; i < installedApps.size(); i++) {
            final InstalledNavigationApp app = installedApps.get(i);
            labels[i] = app.label();
            if (currentSelection.type() == NavigationAppSelection.Type.OTHER
                    && app.packageName().equals(currentSelection.packageName())) {
                checkedItem = i;
            }
        }

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_navigation_app_other_title)
                .setSingleChoiceItems(labels, checkedItem, (dialog, which) -> {
                    final InstalledNavigationApp selectedApp = installedApps.get(which);
                    settingsPreferences.setSingleStopNavigationApp(
                            NavigationAppSelection.other(selectedApp.packageName(), selectedApp.label()));
                    updateNavigationAppSummary();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
