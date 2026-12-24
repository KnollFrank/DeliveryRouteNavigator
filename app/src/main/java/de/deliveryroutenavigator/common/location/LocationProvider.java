package de.deliveryroutenavigator.common.location;

import android.Manifest;
import android.content.Context;
import android.location.Location;

import androidx.annotation.RequiresPermission;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

import java.util.Optional;
import java.util.function.Consumer;

public class LocationProvider {

    private final FusedLocationProviderClient fusedLocationProviderClient;

    public static LocationProvider of(final Context context) {
        return new LocationProvider(LocationServices.getFusedLocationProviderClient(context));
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
