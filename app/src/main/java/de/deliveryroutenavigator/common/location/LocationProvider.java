package de.deliveryroutenavigator.common.location;

import android.Manifest;
import android.content.Context;
import android.location.Location;
import android.os.SystemClock;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresPermission;
import androidx.annotation.VisibleForTesting;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.util.Optional;
import java.util.function.Consumer;

public class LocationProvider {

    public static final long MAX_FRESH_LOCATION_AGE_MS = 30_000L;

    private final FusedLocationProviderClient fusedLocationProviderClient;

    public static LocationProvider of(final Context context) {
        return new LocationProvider(LocationServices.getFusedLocationProviderClient(context));
    }

    public static boolean isFresh(@Nullable final Location location) {
        if (location == null) {
            return false;
        }
        return isLocationAgeFresh(
                location.getElapsedRealtimeNanos(),
                location.getTime(),
                SystemClock.elapsedRealtimeNanos(),
                System.currentTimeMillis(),
                MAX_FRESH_LOCATION_AGE_MS);
    }

    @VisibleForTesting
    static boolean isLocationAgeFresh(final long elapsedRealtimeNanos,
                                      final long timeMillis,
                                      final long nowElapsedRealtimeNanos,
                                      final long nowWallClockMillis,
                                      final long maxAgeMs) {
        if (maxAgeMs < 0L) {
            return false;
        }
        if (elapsedRealtimeNanos > 0L && nowElapsedRealtimeNanos >= elapsedRealtimeNanos) {
            final long ageMs = (nowElapsedRealtimeNanos - elapsedRealtimeNanos) / 1_000_000L;
            return ageMs <= maxAgeMs;
        }
        if (timeMillis > 0L && nowWallClockMillis >= timeMillis) {
            final long ageMs = nowWallClockMillis - timeMillis;
            return ageMs <= maxAgeMs;
        }
        return false;
    }

    private LocationProvider(final FusedLocationProviderClient fusedLocationProviderClient) {
        this.fusedLocationProviderClient = fusedLocationProviderClient;
    }

    @RequiresPermission(allOf = {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION})
    public void fetchCurrentLocation(final Consumer<Optional<Location>> withLocationDo) {
        fusedLocationProviderClient
                .getCurrentLocation(
                        Priority.PRIORITY_HIGH_ACCURACY,
                        new CancellationTokenSource().getToken())
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        withLocationDo.accept(Optional.ofNullable(task.getResult()));
                    } else {
                        withLocationDo.accept(Optional.empty());
                    }
                });
    }
}
