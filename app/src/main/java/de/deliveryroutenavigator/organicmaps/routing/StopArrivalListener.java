package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

@FunctionalInterface
public interface StopArrivalListener {

    void onStopArrived(@NonNull StopArrivalEvent event);
}
