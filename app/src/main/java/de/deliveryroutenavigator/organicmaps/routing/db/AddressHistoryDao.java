package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public interface AddressHistoryDao {

    @NonNull
    @Query("SELECT * FROM address_history ORDER BY last_used_at DESC LIMIT :limit")
    LiveData<List<AddressHistoryEntity>> observeRecent(int limit);

    @NonNull
    @Query("SELECT * FROM address_history ORDER BY last_used_at DESC LIMIT :limit")
    List<AddressHistoryEntity> getRecent(int limit);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsert(@NonNull AddressHistoryEntity entry);

    @Query("DELETE FROM address_history WHERE dedup_key = :dedupKey")
    void deleteByKey(@NonNull String dedupKey);

    @Query("DELETE FROM address_history WHERE dedup_key NOT IN ("
            + "SELECT dedup_key FROM address_history ORDER BY last_used_at DESC LIMIT :maxEntries)")
    void trimToMaxEntries(int maxEntries);

    @Transaction
    default void recordAndTrim(@NonNull final AddressHistoryEntity entry, final int maxEntries) {
        upsert(entry);
        if (maxEntries > 0) {
            trimToMaxEntries(maxEntries);
        }
    }
}
