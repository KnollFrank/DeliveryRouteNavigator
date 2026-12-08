package de.deliveryroutenavigator.common.location;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.activity.ComponentActivity;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.ContextCompat;

import java.util.List;
import java.util.Map;

public class LocationPermissionRequester {

    private LocationPermissionRequester() {
    }

    public interface LocationPermissionCallback {

        void onLocationPermissionGranted();

        void onLocationPermissionDenied();
    }

    public static boolean hasLocationPermission(final Context context) {
        return isGranted(Manifest.permission.ACCESS_FINE_LOCATION, context) ||
                isGranted(Manifest.permission.ACCESS_COARSE_LOCATION, context);
    }

    public static void requestLocationPermission(final LocationPermissionCallback locationPermissionCallback,
                                                 final ComponentActivity componentActivity) {
        requestLocationPermissions(
                List.of(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION),
                locationPermissionCallback,
                componentActivity);
    }

    private static void requestLocationPermissions(final List<String> locationPermissions,
                                                   final LocationPermissionCallback locationPermissionCallback,
                                                   final ComponentActivity componentActivity) {
        if (isAnyPermissionGranted(locationPermissions, componentActivity)) {
            locationPermissionCallback.onLocationPermissionGranted();
        } else {
            componentActivity
                    .registerForActivityResult(
                            new ActivityResultContracts.RequestMultiplePermissions(),
                            grantedByPermission -> {
                                if (isAnyPermissionGranted(locationPermissions, grantedByPermission)) {
                                    locationPermissionCallback.onLocationPermissionGranted();
                                } else {
                                    locationPermissionCallback.onLocationPermissionDenied();
                                }
                            })
                    .launch(locationPermissions.toArray(String[]::new));
        }
    }

    private static boolean isAnyPermissionGranted(final List<String> permissions, final Map<String, Boolean> grantedByPermission) {
        return permissions
                .stream()
                .anyMatch(locationPermission -> isGranted(grantedByPermission, locationPermission));
    }

    private static boolean isGranted(final Map<String, Boolean> grantedByPermission, final String permission) {
        return Boolean.TRUE.equals(grantedByPermission.getOrDefault(permission, false));
    }

    private static boolean isAnyPermissionGranted(final List<String> permissions, final Context context) {
        return permissions
                .stream()
                .anyMatch(permission -> isGranted(permission, context));
    }

    private static boolean isGranted(final String permission, final Context context) {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED;
    }
}