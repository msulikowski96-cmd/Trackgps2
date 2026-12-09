package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.StopVisitEntity
import com.example.data.model.TripEntity

@Database(
    entities = [
        DaySessionEntity::class,
        LocationPointEntity::class,
        TripEntity::class,
        PlaceEntity::class,
        RouteGroupEntity::class,
        RouteStopEntity::class,
        StopVisitEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun trackingDao(): TrackingDao

    abstract fun routeDao(): RouteDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_sessions ADD COLUMN startOdometerKm REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE day_sessions ADD COLUMN endOdometerKm REAL DEFAULT NULL")
            }
        }

        /** Baza adresów: trasy, punkty tras i ich odwiedziny. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `route_groups` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `route_stops` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `groupId` INTEGER NOT NULL, `name` TEXT NOT NULL, `address` TEXT NOT NULL, `latitude` REAL, `longitude` REAL, `orderIndex` INTEGER NOT NULL, `note` TEXT, `geocodeFailed` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_route_stops_groupId` ON `route_stops` (`groupId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `stop_visits` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `stopId` INTEGER NOT NULL, `groupId` INTEGER NOT NULL, `sessionId` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `distanceMeters` REAL NOT NULL, `automatic` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stop_visits_sessionId` ON `stop_visits` (`sessionId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_stop_visits_stopId_sessionId` ON `stop_visits` (`stopId`, `sessionId`)")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "day_tracker_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    // Kasujemy dane tylko przy cofnięciu wersji aplikacji. Każda nowa wersja bazy
                    // musi mieć migrację - inaczej użytkownik straciłby historię tras.
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
