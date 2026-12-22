package de.deliveryroutenavigator.organicmaps.routing;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class RoutingStateViewModel extends ViewModel {

    private final MutableLiveData<Boolean> routeReadyForNavigation = new MutableLiveData<>(false);
    private final MutableLiveData<Route> currentRoute = new MutableLiveData<>(new Route(List.of()));
    private final Set<Integer> notifiedPassedStopIndices = new HashSet<>();
    private boolean simulating;

    public static RoutingStateViewModel of(final FragmentActivity activity) {
        return new ViewModelProvider(activity).get(RoutingStateViewModel.class);
    }

    public void setRouteReadyForNavigation(final boolean ready) {
        final Boolean current = routeReadyForNavigation.getValue();
        if (current == null || current != ready) {
            routeReadyForNavigation.setValue(ready);
        }
    }

    public LiveData<Boolean> isRouteReadyForNavigation() {
        return routeReadyForNavigation;
    }

    public boolean isSimulating() {
        return simulating;
    }

    public void setSimulating(final boolean simulating) {
        this.simulating = simulating;
    }

    public boolean markStopNotified(final int stopIndex) {
        return notifiedPassedStopIndices.add(stopIndex);
    }

    public void clearNotifiedStops() {
        notifiedPassedStopIndices.clear();
    }

    public void setCurrentRoute(final Route route) {
        this.currentRoute.setValue(route);
    }

    public Route getCurrentRoute() {
        return currentRoute.getValue();
    }

    public LiveData<Route> getCurrentRouteLiveData() {
        return currentRoute;
    }
}
