package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

import java.util.Objects;

@Entity(tableName = "road_leg_cache_meta")
public class RoadLegCacheMetaEntity {

    public static final int SINGLETON_ID = 1;

    @PrimaryKey
    public int id;

    @NonNull
    @ColumnInfo(name = "mwm_fingerprint")
    public String mwmFingerprint;

    @ColumnInfo(name = "updated_at")
    public long updatedAt;

    public RoadLegCacheMetaEntity(final int id,
                                  @NonNull final String mwmFingerprint,
                                  final long updatedAt) {
        this.id = id;
        this.mwmFingerprint = Objects.requireNonNull(mwmFingerprint, "mwmFingerprint");
        this.updatedAt = updatedAt;
    }
}
