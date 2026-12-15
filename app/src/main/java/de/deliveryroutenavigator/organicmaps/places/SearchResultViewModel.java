package de.deliveryroutenavigator.organicmaps.places;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import app.organicmaps.sdk.search.SearchResult;
import de.deliveryroutenavigator.organicmaps.places.navigation.FragmentPlacesNavigator;

public class SearchResultViewModel extends ViewModel {

    private final MutableLiveData<SearchResult> selectedSearchResult = new MutableLiveData<>();
    public FragmentPlacesNavigator fragmentPlacesNavigator;

    public static SearchResultViewModel of(final FragmentActivity activity) {
        return new ViewModelProvider(activity).get(SearchResultViewModel.class);
    }

    public void selectSearchResult(final SearchResult searchResult) {
        selectedSearchResult.setValue(searchResult);
    }

    public LiveData<SearchResult> getSelectedSearchResult() {
        return selectedSearchResult;
    }
}