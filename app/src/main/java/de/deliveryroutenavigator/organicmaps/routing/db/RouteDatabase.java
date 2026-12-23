package de.deliveryroutenavigator.organicmaps.routing.db;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;

import java.util.Objects;

@Database(
        entities = {
                RouteEntity.class,
                RouteStopEntity.class
        },
        version = 1,
        exportSchema = true)
@TypeConverters(RouteConverters.class)
public abstract class RouteDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "delivery_routes.db";

    @NonNull
    public abstract RouteDao routeDao();

    @NonNull
    public static RouteDatabase create(@NonNull final Context context) {
        Objects.requireNonNull(context, "context");
        return Room
                .databaseBuilder(
                        context.getApplicationContext(),
                        RouteDatabase.class,
                        DATABASE_NAME)
                .build();
    }
}
