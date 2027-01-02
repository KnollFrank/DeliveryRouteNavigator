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
                RouteStopEntity.class,
                RoadLegCacheEntity.class,
                RoadLegCacheMetaEntity.class,
                AddressHistoryEntity.class
        },
        version = 7,
        exportSchema = true)
@TypeConverters(RouteConverters.class)
public abstract class RouteDatabase extends RoomDatabase {

    private static final String DATABASE_NAME = "delivery_routes.db";

    static final Migration MIGRATION_1_2 =
            new Migration(1, 2) {

                @Override
                public void migrate(@NonNull final SupportSQLiteDatabase db) {
                    db.execSQL("ALTER TABLE route_stops ADD COLUMN stop_role TEXT NOT NULL DEFAULT 'STOP'");
                    db.execSQL("UPDATE route_stops SET stop_role = 'START' WHERE position = 0");
                }
            };

    static final Migration MIGRATION_2_3 =
            new Migration(2, 3) {

                @Override
                public void migrate(@NonNull final SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `road_leg_cache` ("
                                       + "`from_lat_e6` INTEGER NOT NULL, "
                                       + "`from_lon_e6` INTEGER NOT NULL, "
                                       + "`to_lat_e6` INTEGER NOT NULL, "
                                       + "`to_lon_e6` INTEGER NOT NULL, "
                                       + "`router_type` TEXT NOT NULL, "
                                       + "`distance_meters` REAL NOT NULL, "
                                       + "`duration_seconds` REAL NOT NULL, "
                                       + "`polyline_blob` BLOB, "
                                       + "`last_used_at` INTEGER NOT NULL, "
                                       + "PRIMARY KEY(`from_lat_e6`, `from_lon_e6`, `to_lat_e6`, `to_lon_e6`, `router_type`))");
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_road_leg_cache_last_used_at` "
                                       + "ON `road_leg_cache` (`last_used_at`)");
                    db.execSQL("CREATE TABLE IF NOT EXISTS `road_leg_cache_meta` ("
                                       + "`id` INTEGER NOT NULL, "
                                       + "`mwm_fingerprint` TEXT NOT NULL, "
                                       + "`updated_at` INTEGER NOT NULL, "
                                       + "PRIMARY KEY(`id`))");
                }
            };

    static final Migration MIGRATION_3_4 =
            new Migration(3, 4) {

                @Override
                public void migrate(@NonNull final SupportSQLiteDatabase db) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `address_history` ("
                                       + "`dedup_key` TEXT NOT NULL, "
                                       + "`title` TEXT NOT NULL, "
                                       + "`subtitle` TEXT NOT NULL, "
                                       + "`address` TEXT NOT NULL, "
                                       + "`lat` REAL NOT NULL, "
                                       + "`lon` REAL NOT NULL, "
                                       + "`last_used_at` INTEGER NOT NULL, "
                                       + "PRIMARY KEY(`dedup_key`))");
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_address_history_last_used_at` "
                                       + "ON `address_history` (`last_used_at`)");
                    db.execSQL("INSERT OR REPLACE INTO `address_history` ("
                                       + "`dedup_key`, `title`, `subtitle`, `address`, `lat`, `lon`, `last_used_at`) "
                                       + "SELECT "
                                       + "REPLACE(REPLACE(REPLACE(LOWER(TRIM(s.title)), 'Ä', 'ä'), 'Ö', 'ö'), 'Ü', 'ü') "
                                       + "|| '|' || "
                                       + "REPLACE(REPLACE(REPLACE(LOWER(TRIM(s.address)), 'Ä', 'ä'), 'Ö', 'ö'), 'Ü', 'ü') AS dedup_key, "
                                       + "TRIM(s.title), "
                                       + "TRIM(s.subtitle), "
                                       + "TRIM(s.address), "
                                       + "s.lat, "
                                       + "s.lon, "
                                       + "MAX(r.updated_at) "
                                       + "FROM `route_stops` s "
                                       + "INNER JOIN `routes` r ON r.id = s.route_id "
                                       + "WHERE s.is_my_position = 0 "
                                       + "AND (TRIM(s.title) != '' OR TRIM(s.address) != '') "
                                       + "GROUP BY dedup_key");
                }
            };

    static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE route_stops ADD COLUMN stop_order TEXT NOT NULL DEFAULT 'AUTO'");
        }
    };

    static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE routes ADD COLUMN sorted_signature TEXT");
        }
    };

    static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override
        public void migrate(@NonNull final SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE routes ADD COLUMN planned_start_minute_of_day INTEGER");
            db.execSQL("ALTER TABLE route_stops ADD COLUMN earliest_arrival_minute_of_day INTEGER");
            db.execSQL("ALTER TABLE route_stops ADD COLUMN latest_arrival_minute_of_day INTEGER");
            db.execSQL("ALTER TABLE route_stops ADD COLUMN service_duration_seconds INTEGER");
        }
    };

    @NonNull
    public abstract RouteDao routeDao();

    @NonNull
    public abstract RoadLegCacheDao roadLegCacheDao();

    @NonNull
    public abstract AddressHistoryDao addressHistoryDao();

    @NonNull
    public static RouteDatabase create(@NonNull final Context context) {
        Objects.requireNonNull(context, "context");
        return Room
                .databaseBuilder(
                        context.getApplicationContext(),
                        RouteDatabase.class,
                        DATABASE_NAME)
                .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7)
                .build();
    }
}
