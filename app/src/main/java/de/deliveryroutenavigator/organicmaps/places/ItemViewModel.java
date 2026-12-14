package de.deliveryroutenavigator.organicmaps.places;

import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

public class ItemViewModel extends ViewModel {

    private final MutableLiveData<PhotonPlace> selectedItem = new MutableLiveData<>();

    public static ItemViewModel of(final FragmentActivity activity) {
        return new ViewModelProvider(activity).get(ItemViewModel.class);
    }

    public void selectItem(final PhotonPlace item) {
        selectedItem.setValue(item);
    }

    public LiveData<PhotonPlace> getSelectedItem() {
        return selectedItem;
    }
}