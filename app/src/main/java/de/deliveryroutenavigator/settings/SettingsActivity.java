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
import java.util.Objects;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.databinding.ActivitySettingsBinding;

public class SettingsActivity extends AppCompatActivity {

    private static final int OPTION_INTERNAL = 0;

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
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
