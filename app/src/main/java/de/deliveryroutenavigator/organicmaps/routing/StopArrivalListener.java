package de.deliveryroutenavigator.organicmaps.routing;

@FunctionalInterface
public interface StopArrivalListener {

    void onStopArrived(StopArrivalEvent stopArrivalEvent);
}
