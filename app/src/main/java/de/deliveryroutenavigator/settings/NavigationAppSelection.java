package de.deliveryroutenavigator.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

public record NavigationAppSelection(
        @NonNull Type type,
        @Nullable String packageName,
        @Nullable String label) {

    private static final String LEGACY_GOOGLE_MAPS_KEY = "google_maps";
    private static final String LEGACY_OTHER_KEY = "other";
    public static final String GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps";
    public static final String GOOGLE_MAPS_DISPLAY_NAME = "Google Maps";

    public enum Type {
        DELIVERY_ROUTE_NAVIGATOR("delivery_route_navigator"),
        EXTERNAL("external");

        private final String storageKey;

        Type(@NonNull final String storageKey) {
            this.storageKey = storageKey;
        }

        @NonNull
        public String storageKey() {
            return storageKey;
        }

        @NonNull
        public static Type fromStorageKey(@Nullable final String storageKey) {
            if (storageKey == null) {
                return DELIVERY_ROUTE_NAVIGATOR;
            }
            if (EXTERNAL.storageKey.equals(storageKey)
                    || LEGACY_OTHER_KEY.equals(storageKey)
                    || LEGACY_GOOGLE_MAPS_KEY.equals(storageKey)) {
                return EXTERNAL;
            }
            return DELIVERY_ROUTE_NAVIGATOR;
        }
    }

    public NavigationAppSelection {
        Objects.requireNonNull(type, "type");
        if (type == Type.DELIVERY_ROUTE_NAVIGATOR) {
            packageName = null;
            label = null;
        } else {
            packageName = trimToNull(packageName);
            label = trimToNull(label);
            if (packageName == null) {
                throw new IllegalArgumentException("packageName must not be null or blank for EXTERNAL");
            }
        }
    }

    @NonNull
    public static NavigationAppSelection internal() {
        return new NavigationAppSelection(Type.DELIVERY_ROUTE_NAVIGATOR, null, null);
    }

    @NonNull
    public static NavigationAppSelection external(@NonNull final String packageName, @Nullable final String label) {
        return new NavigationAppSelection(Type.EXTERNAL, packageName, label);
    }

    @NonNull
    public static NavigationAppSelection fromStorage(@Nullable final String typeKey,
                                                     @Nullable final String packageName,
                                                     @Nullable final String label) {
        if (LEGACY_GOOGLE_MAPS_KEY.equals(typeKey)) {
            final String cleanPackage = trimToNull(packageName);
            final String cleanLabel = trimToNull(label);
            return external(
                    cleanPackage != null ? cleanPackage : GOOGLE_MAPS_PACKAGE,
                    cleanLabel != null ? cleanLabel : GOOGLE_MAPS_DISPLAY_NAME);
        }
        final Type type = Type.fromStorageKey(typeKey);
        if (type == Type.DELIVERY_ROUTE_NAVIGATOR) {
            return internal();
        }
        final String cleanPackage = trimToNull(packageName);
        if (cleanPackage == null) {
            return internal();
        }
        return external(cleanPackage, label);
    }

    public boolean isInternal() {
        return type == Type.DELIVERY_ROUTE_NAVIGATOR;
    }

    public boolean isExternal() {
        return !isInternal();
    }

    @Nullable
    public String targetPackageName() {
        return packageName;
    }

    @Nullable
    private static String trimToNull(@Nullable final String value) {
        if (value == null) {
            return null;
        }
        final String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
