package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.Objects;

@Entity(
        tableName = "address_history",
        indices = {@Index("last_used_at")})
public class AddressHistoryEntity {

    @PrimaryKey
    @NonNull
    @ColumnInfo(name = "dedup_key")
    public String dedupKey;

    @NonNull
    @ColumnInfo(name = "title")
    public String title;

    @NonNull
    @ColumnInfo(name = "subtitle")
    public String subtitle;

    @NonNull
    @ColumnInfo(name = "address")
    public String address;

    @ColumnInfo(name = "lat")
    public double lat;

    @ColumnInfo(name = "lon")
    public double lon;

    @ColumnInfo(name = "last_used_at")
    public long lastUsedAt;

    public AddressHistoryEntity(@NonNull final String dedupKey,
                                @NonNull final String title,
                                @NonNull final String subtitle,
                                @NonNull final String address,
                                final double lat,
                                final double lon,
                                final long lastUsedAt) {
        this.dedupKey = Objects.requireNonNull(dedupKey, "dedupKey");
        this.title = Objects.requireNonNull(title, "title");
        this.subtitle = Objects.requireNonNull(subtitle, "subtitle");
        this.address = Objects.requireNonNull(address, "address");
        this.lat = lat;
        this.lon = lon;
        this.lastUsedAt = lastUsedAt;
    }
}
