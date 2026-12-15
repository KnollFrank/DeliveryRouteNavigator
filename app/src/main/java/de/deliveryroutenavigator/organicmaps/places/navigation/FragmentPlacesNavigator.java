package de.deliveryroutenavigator.organicmaps.places.navigation;

import androidx.annotation.IdRes;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.fragment.app.FragmentManager;

import de.deliveryroutenavigator.R;
import de.deliveryroutenavigator.organicmaps.places.SearchPlacesFragment;

public class FragmentPlacesNavigator implements PlacesNavigator {

    private final FragmentManager fragmentManager;
    private final @IdRes int containerId;

    public static FragmentPlacesNavigator of(final FragmentActivity activity, @IdRes final int containerId) {
        return new FragmentPlacesNavigator(activity.getSupportFragmentManager(), containerId);
    }

    public static FragmentPlacesNavigator of(final Fragment fragment, @IdRes final int containerId) {
        return new FragmentPlacesNavigator(fragment.getParentFragmentManager(), containerId);
    }

    public static FragmentPlacesNavigator of(final Fragment fragment) {
        return of(fragment, R.id.search_fragment_container);
    }

    private FragmentPlacesNavigator(final FragmentManager fragmentManager, @IdRes final int containerId) {
        this.fragmentManager = fragmentManager;
        this.containerId = containerId;
    }

    @Override
    public void openSearchPlaces() {
        this
                .fragmentManager
                .beginTransaction()
                .replace(containerId, new SearchPlacesFragment())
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
