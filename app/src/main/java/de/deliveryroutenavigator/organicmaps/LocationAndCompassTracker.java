package de.deliveryroutenavigator.organicmaps;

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
                    forwardOnCompassUpdatedToMap(north);
                }

                private static void forwardOnCompassUpdatedToMap(final double north) {
                    if (Map.isEngineCreated()) {
                        Map.onCompassUpdated(north, false);
                    }
                }
            };
    private boolean renderingInitialized = false;
    private boolean initialLocationTrackingStarted = false;

    public LocationAndCompassTracker(final LocationHelper locationHelper,
                                     final SensorHelper sensorHelper,
                                     final Lifecycle lifecycle) {
        this.locationHelper = locationHelper;
        this.sensorHelper = sensorHelper;
        this.lifecycle = lifecycle;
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

    private void startIfReady() {
        sensorHelper.addListener(sensorListener);
        locationHelper.resumeLocationInForeground();
        if (!initialLocationTrackingStarted) {
            initialLocationTrackingStarted = true;
            if (LocationState.getMode() == LocationState.NOT_FOLLOW_NO_POSITION) {
                LocationState.nativeSwitchToNextMode();
            }
        }
    }
}
