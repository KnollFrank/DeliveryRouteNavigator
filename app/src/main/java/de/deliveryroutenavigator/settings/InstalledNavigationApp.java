package de.deliveryroutenavigator.settings;

import androidx.annotation.NonNull;

import java.util.Objects;

public record InstalledNavigationApp(
        @NonNull String packageName,
        @NonNull String label) {

    public InstalledNavigationApp {
        Objects.requireNonNull(packageName, "packageName");
        Objects.requireNonNull(label, "label");
    }
}
