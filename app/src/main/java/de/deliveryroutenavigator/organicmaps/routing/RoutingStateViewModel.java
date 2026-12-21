package de.deliveryroutenavigator.organicmaps.routing;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

public class RoutingStateViewModel extends ViewModel {

    private final MutableLiveData<Boolean> routeReadyForNavigation = new MutableLiveData<>(false);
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
}
