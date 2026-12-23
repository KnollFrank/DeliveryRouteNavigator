package de.deliveryroutenavigator.organicmaps;

import android.annotation.SuppressLint;

import androidx.annotation.NonNull;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;

import app.organicmaps.sdk.Map;
import app.organicmaps.sdk.MapRenderingListener;
import app.organicmaps.sdk.location.LocationHelper;
import app.organicmaps.sdk.location.LocationState;
import app.organicmaps.sdk.location.SensorHelper;
import app.organicmaps.sdk.location.SensorListener;

public class LocationAndCompassTracker implements DefaultLifecycleObserver, MapRenderingListener {

    private final LocationHelper locationHelper;
    private final SensorHelper sensorHelper;
    private final Lifecycle lifecycle;
    private final SensorListener sensorListener =
            new SensorListener() {

                @Override
                public void onCompassUpdated(final double north) {
                    if (!Map.isEngineCreated()) {
                        return;
                    }
                    Map.onCompassUpdated(north, false);
                    compassUpdated = true;
                    if (waitingForCompassForInitialZoom) {
                        trySwitchToNextModeForInitialZoom(LocationState.getMode());
                    }
                }
            };
    private boolean renderingInitialized = false;
    private boolean initialLocationTrackingStarted = false;
    private boolean initialZoomPending;
    private boolean compassUpdated = false;
    private boolean waitingForCompassForInitialZoom = false;

    public LocationAndCompassTracker(final LocationHelper locationHelper,
                                     final SensorHelper sensorHelper,
                                     final Lifecycle lifecycle,
                                     final boolean zoomToCurrentLocationOnStart) {
        this.locationHelper = locationHelper;
        this.sensorHelper = sensorHelper;
        this.lifecycle = lifecycle;
        this.initialZoomPending = zoomToCurrentLocationOnStart;
    }

    @Override
    public void onRenderingInitializationFinished() {
        renderingInitialized = true;
        if (lifecycle.getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            startIfReady();
        }
    }

    @Override
    public void onResume(@NonNull final LifecycleOwner owner) {
        if (renderingInitialized) {
            startIfReady();
        }
    }

    @Override
    public void onPause(@NonNull final LifecycleOwner owner) {
        locationHelper.stop();
        sensorHelper.removeListener(sensorListener);
    }

    public void onMyPositionModeChanged(final int newMode) {
        trySwitchToNextModeForInitialZoom(newMode);
    }

    public void enableInitialZoomToCurrentLocation() {
        initialZoomPending = true;
        if (renderingInitialized && Map.isEngineCreated()) {
            trySwitchToNextModeForInitialZoom(LocationState.getMode());
        }
    }

    @SuppressLint("MissingPermission")
    private void startIfReady() {
        sensorHelper.addListener(sensorListener);
        locationHelper.resumeLocationInForeground();
        final int mode = LocationState.getMode();
        if (!initialLocationTrackingStarted) {
            initialLocationTrackingStarted = true;
            if (mode == LocationState.NOT_FOLLOW_NO_POSITION) {
                LocationState.nativeSwitchToNextMode();
                locationHelper.restartWithNewMode();
                return;
            }
        }
        trySwitchToNextModeForInitialZoom(mode);
    }

    private void trySwitchToNextModeForInitialZoom(final int mode) {
        if (!initialZoomPending || !renderingInitialized || !Map.isEngineCreated()) {
            return;
        }
        if (mode == LocationState.PENDING_POSITION || mode == LocationState.NOT_FOLLOW_NO_POSITION) {
            waitingForCompassForInitialZoom = false;
            return;
        }
        if (mode == LocationState.FOLLOW && !compassUpdated) {
            waitingForCompassForInitialZoom = true;
            return;
        }
        initialZoomPending = false;
        waitingForCompassForInitialZoom = false;
        LocationState.nativeSwitchToNextMode();
    }
}
