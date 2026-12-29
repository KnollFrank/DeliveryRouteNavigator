package de.deliveryroutenavigator.organicmaps.places.navigation;

import androidx.annotation.IdRes;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import de.deliveryroutenavigator.organicmaps.places.detail.StopDetailFragment;
import de.deliveryroutenavigator.organicmaps.places.search.SearchPlacesFragment;

class FragmentPlacesNavigator implements PlacesNavigator {

    private final FragmentManager fragmentManager;
    private final @IdRes int containerId;

    public FragmentPlacesNavigator(final FragmentManager fragmentManager,
                                   final @IdRes int containerId) {
        this.fragmentManager = fragmentManager;
        this.containerId = containerId;
    }

    @Override
    public void openSearchPlaces(final String requestKey) {
        openSearchPlaces(requestKey, false, null);
    }

    @Override
    public void openSearchPlaces(final String requestKey, final boolean allowCurrentLocation) {
        openSearchPlaces(requestKey, allowCurrentLocation, null);
    }

    @Override
    public void openSearchPlaces(
            final String requestKey,
            final boolean allowCurrentLocation,
            @Nullable final String initialQuery) {
        if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed()) {
            return;
        }
        fragmentManager
                .beginTransaction()
                .replace(
                        containerId,
                        SearchPlacesFragment.newInstance(requestKey, allowCurrentLocation, initialQuery))
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void openStopDetail(final int stopIndex) {
        if (fragmentManager.isStateSaved() || fragmentManager.isDestroyed()) {
            return;
        }
        final Fragment currentFragment = fragmentManager.findFragmentById(containerId);
        if (currentFragment instanceof final StopDetailFragment stopDetailFragment) {
            if (!stopDetailFragment.isShowingStop(stopIndex)) {
                stopDetailFragment.selectStop(stopIndex);
            }
            return;
        }
        fragmentManager
                .beginTransaction()
                .replace(containerId, StopDetailFragment.newInstance(stopIndex))
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void goBack() {
        if (fragmentManager.getBackStackEntryCount() > 0) {
            fragmentManager.popBackStack();
        }
    }
}
