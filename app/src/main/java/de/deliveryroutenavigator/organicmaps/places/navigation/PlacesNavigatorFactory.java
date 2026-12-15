package de.deliveryroutenavigator.organicmaps.places.navigation;

import androidx.annotation.IdRes;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;

import de.deliveryroutenavigator.R;

public class PlacesNavigatorFactory {

    private static final @IdRes int SEARCH_FRAGMENT_CONTAINER = R.id.search_fragment_container;

    private PlacesNavigatorFactory() {
    }

    public static PlacesNavigator createPlacesNavigator(final FragmentActivity activity) {
        return new FragmentPlacesNavigator(activity.getSupportFragmentManager(), SEARCH_FRAGMENT_CONTAINER);
    }

    public static PlacesNavigator createPlacesNavigator(final Fragment fragment) {
        return new FragmentPlacesNavigator(fragment.getParentFragmentManager(), SEARCH_FRAGMENT_CONTAINER);
    }
}
