package de.deliveryroutenavigator.organicmaps.routing.db;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.TypeConverters;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import java.util.Objects;

@Database(
        entities = {
                RouteEntity.class,
                RouteStopEntity.class
        },
        version = 2,
        exportSchema = true)
@TypeConverters(RouteConverters.class)
public abstract class RouteDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "delivery_routes.db";

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE route_stops ADD COLUMN stop_role TEXT NOT NULL DEFAULT 'STOP'");
            db.execSQL("UPDATE route_stops SET stop_role = 'START' WHERE position = 0");
        }
    };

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
                .addMigrations(MIGRATION_1_2)
                .build();
    }
}
