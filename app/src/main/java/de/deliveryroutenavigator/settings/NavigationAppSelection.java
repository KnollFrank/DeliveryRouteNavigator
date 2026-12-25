package de.deliveryroutenavigator.settings;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Objects;

public record NavigationAppSelection(
        @NonNull Type type,
        @Nullable String packageName,
        @Nullable String label) {

    public static final String GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps";

    public enum Type {
        DELIVERY_ROUTE_NAVIGATOR("delivery_route_navigator"),
        GOOGLE_MAPS("google_maps"),
        OTHER("other");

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
            if (storageKey != null) {
                for (final Type type : values()) {
                    if (type.storageKey.equals(storageKey)) {
                        return type;
                    }
                }
            }
            return DELIVERY_ROUTE_NAVIGATOR;
        }
    }

    public NavigationAppSelection {
        Objects.requireNonNull(type, "type");
        if (type == Type.DELIVERY_ROUTE_NAVIGATOR) {
            packageName = null;
            label = null;
        } else if (type == Type.GOOGLE_MAPS) {
            packageName = GOOGLE_MAPS_PACKAGE;
            label = null;
        } else {
            packageName = trimToNull(packageName);
            label = trimToNull(label);
            if (packageName == null) {
                throw new IllegalArgumentException("packageName must not be null or blank for OTHER");
            }
        }
    }

    @NonNull
    public static NavigationAppSelection internal() {
        return new NavigationAppSelection(Type.DELIVERY_ROUTE_NAVIGATOR, null, null);
    }

    @NonNull
    public static NavigationAppSelection googleMaps() {
        return new NavigationAppSelection(Type.GOOGLE_MAPS, GOOGLE_MAPS_PACKAGE, null);
    }

    @NonNull
    public static NavigationAppSelection other(@NonNull final String packageName, @Nullable final String label) {
        return new NavigationAppSelection(Type.OTHER, packageName, label);
    }

    @NonNull
    public static NavigationAppSelection fromStorage(@Nullable final String typeKey,
                                                     @Nullable final String packageName,
                                                     @Nullable final String label) {
        final Type type = Type.fromStorageKey(typeKey);
        return switch (type) {
            case DELIVERY_ROUTE_NAVIGATOR -> internal();
            case GOOGLE_MAPS -> googleMaps();
            case OTHER -> {
                final String cleanPackage = trimToNull(packageName);
                if (cleanPackage == null) {
                    yield internal();
                }
                if (GOOGLE_MAPS_PACKAGE.equals(cleanPackage)) {
                    yield googleMaps();
                }
                yield other(cleanPackage, label);
            }
        };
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
