package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import app.organicmaps.sdk.bookmarks.data.MapObject;
import de.deliveryroutenavigator.organicmaps.places.search.AddressHistoryEntry;
import de.deliveryroutenavigator.organicmaps.places.search.AddressHistoryMatcher;

public class AddressHistoryRepository {

    public static final int MAX_HISTORY_ENTRIES = 200;

    private final AddressHistoryDao addressHistoryDao;
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private final MediatorLiveData<List<AddressHistoryEntry>> recentHistoryLiveData = new MediatorLiveData<>();

    public AddressHistoryRepository(@NonNull final RouteDatabase database) {
        Objects.requireNonNull(database, "database");
        this.addressHistoryDao = database.addressHistoryDao();
        recentHistoryLiveData.addSource(
                addressHistoryDao.observeRecent(MAX_HISTORY_ENTRIES),
                entities -> {
                    final List<AddressHistoryEntry> entries = new ArrayList<>();
                    if (entities != null) {
                        for (final AddressHistoryEntity entity : entities) {
                            entries.add(toEntry(entity));
                        }
                    }
                    recentHistoryLiveData.setValue(List.copyOf(entries));
                });
    }

    @NonNull
    public LiveData<List<AddressHistoryEntry>> observeRecentHistory() {
        return recentHistoryLiveData;
    }

    public void recordPlace(@NonNull final MapObject mapObject) {
        Objects.requireNonNull(mapObject, "mapObject");
        if (mapObject.isMyPosition()) {
            return;
        }
        final String title = trimToEmpty(mapObject.getTitle());
        final String subtitle = trimToEmpty(mapObject.getSubtitle());
        final String address = trimToEmpty(mapObject.getAddress());
        if (title.isEmpty() && address.isEmpty()) {
            return;
        }
        final String dedupKey = AddressHistoryMatcher.createDedupKey(title, address);
        final AddressHistoryEntity entity = new AddressHistoryEntity(
                dedupKey,
                title,
                subtitle,
                address,
                mapObject.getLat(),
                mapObject.getLon(),
                System.currentTimeMillis());
        dbExecutor.execute(() -> addressHistoryDao.recordAndTrim(entity, MAX_HISTORY_ENTRIES));
    }

    public void deleteEntry(@NonNull final String dedupKey) {
        Objects.requireNonNull(dedupKey, "dedupKey");
        dbExecutor.execute(() -> addressHistoryDao.deleteByKey(dedupKey));
    }

    @NonNull
    private static AddressHistoryEntry toEntry(@NonNull final AddressHistoryEntity entity) {
        return new AddressHistoryEntry(
                entity.dedupKey,
                entity.title,
                entity.subtitle,
                entity.address,
                entity.lat,
                entity.lon,
                entity.lastUsedAt);
    }

    @NonNull
    private static String trimToEmpty(final String value) {
        return value == null ? "" : value.trim();
    }
}
