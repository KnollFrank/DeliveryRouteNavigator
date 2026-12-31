package de.deliveryroutenavigator.organicmaps.routing;

import androidx.annotation.NonNull;

public interface MapZoomHost {

    void zoomToStop(@NonNull Stop stop);

    void zoomToRoute(@NonNull Route route);
}
