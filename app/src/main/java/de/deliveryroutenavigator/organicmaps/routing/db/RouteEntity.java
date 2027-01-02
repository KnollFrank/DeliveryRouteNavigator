package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.util.Objects;

@Entity(tableName = "routes")
public class RouteEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    @ColumnInfo(name = "name")
    public String name;

    @ColumnInfo(name = "created_at")
    public long createdAt;

    @ColumnInfo(name = "updated_at")
    public long updatedAt;

    @ColumnInfo(name = "is_active")
    public boolean isActive;

    @Nullable
    @ColumnInfo(name = "sorted_signature")
    public String sortedSignature;

    @Nullable
    @ColumnInfo(name = "planned_start_minute_of_day")
    public Integer plannedStartMinuteOfDay;

    public RouteEntity(final long id,
                       @NonNull final String name,
                       final long createdAt,
                       final long updatedAt,
                       final boolean isActive,
                       @Nullable final String sortedSignature,
                       @Nullable final Integer plannedStartMinuteOfDay) {
        this.id = id;
        this.name = Objects.requireNonNull(name, "name");
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.isActive = isActive;
        this.sortedSignature = sortedSignature;
        this.plannedStartMinuteOfDay = plannedStartMinuteOfDay;
    }

    @Ignore
    public RouteEntity(final long id,
                       @NonNull final String name,
                       final long createdAt,
                       final long updatedAt,
                       final boolean isActive,
                       @Nullable final String sortedSignature) {
        this(id, name, createdAt, updatedAt, isActive, sortedSignature, null);
    }

    @Ignore
    public RouteEntity(final long id,
                       @NonNull final String name,
                       final long createdAt,
                       final long updatedAt,
                       final boolean isActive) {
        this(id, name, createdAt, updatedAt, isActive, null, null);
    }

    @Ignore
    public RouteEntity(@NonNull final String name,
                       final long createdAt,
                       final long updatedAt,
                       final boolean isActive) {
        this(0L, name, createdAt, updatedAt, isActive, null, null);
    }

    @Ignore
    public RouteEntity(@NonNull final String name,
                       final long createdAt,
                       final long updatedAt,
                       final boolean isActive,
                       @Nullable final String sortedSignature) {
        this(0L, name, createdAt, updatedAt, isActive, sortedSignature, null);
    }

    @Ignore
    public RouteEntity(@NonNull final String name,
                       final long createdAt,
                       final long updatedAt,
                       final boolean isActive,
                       @Nullable final String sortedSignature,
                       @Nullable final Integer plannedStartMinuteOfDay) {
        this(0L, name, createdAt, updatedAt, isActive, sortedSignature, plannedStartMinuteOfDay);
    }
}
