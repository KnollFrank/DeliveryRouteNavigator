package de.deliveryroutenavigator.organicmaps.routing.db;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.util.Objects;

import de.deliveryroutenavigator.organicmaps.routing.DeliveryStatus;

@Entity(
        tableName = "route_stops",
        foreignKeys = @ForeignKey(
                entity = RouteEntity.class,
                parentColumns = "id",
                childColumns = "route_id",
                onDelete = ForeignKey.CASCADE),
        indices = {
                @Index("route_id"),
                @Index(value = {"route_id", "position"}, unique = true)
        })
public class RouteStopEntity {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @ColumnInfo(name = "route_id")
    public long routeId;

    @ColumnInfo(name = "position")
    public int position;

    @ColumnInfo(name = "is_my_position")
    public boolean isMyPosition;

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

    @NonNull
    @ColumnInfo(name = "delivery_status")
    public DeliveryStatus deliveryStatus;

    public RouteStopEntity(final long id,
                           final long routeId,
                           final int position,
                           final boolean isMyPosition,
                           @NonNull final String title,
                           @NonNull final String subtitle,
                           @NonNull final String address,
                           final double lat,
                           final double lon,
                           @NonNull final DeliveryStatus deliveryStatus) {
        this.id = id;
        this.routeId = routeId;
        this.position = position;
        this.isMyPosition = isMyPosition;
        this.title = Objects.requireNonNull(title, "title");
        this.subtitle = Objects.requireNonNull(subtitle, "subtitle");
        this.address = Objects.requireNonNull(address, "address");
        this.lat = lat;
        this.lon = lon;
        this.deliveryStatus = Objects.requireNonNull(deliveryStatus, "deliveryStatus");
    }

    @Ignore
    public RouteStopEntity(final long routeId,
                           final int position,
                           final boolean isMyPosition,
                           @NonNull final String title,
                           @NonNull final String subtitle,
                           @NonNull final String address,
                           final double lat,
                           final double lon,
                           @NonNull final DeliveryStatus deliveryStatus) {
        this(0L, routeId, position, isMyPosition, title, subtitle, address, lat, lon, deliveryStatus);
    }
}
