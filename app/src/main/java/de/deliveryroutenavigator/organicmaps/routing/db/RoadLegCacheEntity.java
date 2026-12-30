package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.Index;

import java.util.Objects;

@Entity(
        tableName = "road_leg_cache",
        primaryKeys = {"from_lat_e6", "from_lon_e6", "to_lat_e6", "to_lon_e6", "router_type"},
        indices = {@Index("last_used_at")})
public class RoadLegCacheEntity {

    @ColumnInfo(name = "from_lat_e6")
    public long fromLatE6;

    @ColumnInfo(name = "from_lon_e6")
    public long fromLonE6;

    @ColumnInfo(name = "to_lat_e6")
    public long toLatE6;

    @ColumnInfo(name = "to_lon_e6")
    public long toLonE6;

    @NonNull
    @ColumnInfo(name = "router_type")
    public String routerType;

    @ColumnInfo(name = "distance_meters")
    public double distanceMeters;

    @ColumnInfo(name = "duration_seconds")
    public double durationSeconds;

    @Nullable
    @ColumnInfo(name = "polyline_blob", typeAffinity = ColumnInfo.BLOB)
    public byte[] polylineBlob;

    @ColumnInfo(name = "last_used_at")
    public long lastUsedAt;

    public RoadLegCacheEntity(final long fromLatE6,
                              final long fromLonE6,
                              final long toLatE6,
                              final long toLonE6,
                              @NonNull final String routerType,
                              final double distanceMeters,
                              final double durationSeconds,
                              @Nullable final byte[] polylineBlob,
                              final long lastUsedAt) {
        this.fromLatE6 = fromLatE6;
        this.fromLonE6 = fromLonE6;
        this.toLatE6 = toLatE6;
        this.toLonE6 = toLonE6;
        this.routerType = Objects.requireNonNull(routerType, "routerType");
        this.distanceMeters = distanceMeters;
        this.durationSeconds = durationSeconds;
        this.polylineBlob = polylineBlob;
        this.lastUsedAt = lastUsedAt;
    }

    @Ignore
    public RoadLegCacheEntity(@NonNull final RoadLegKey key,
                              final double distanceMeters,
                              final double durationSeconds,
                              @Nullable final byte[] polylineBlob,
                              final long lastUsedAt) {
        this(
                key.fromLatE6(),
                key.fromLonE6(),
                key.toLatE6(),
                key.toLonE6(),
                key.routerType(),
                distanceMeters,
                durationSeconds,
                polylineBlob,
                lastUsedAt);
    }

    @NonNull
    public RoadLegKey toKey() {
        return new RoadLegKey(fromLatE6, fromLonE6, toLatE6, toLonE6, routerType);
    }
}
