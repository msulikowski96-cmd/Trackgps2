package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.DaySessionEntity
import com.example.data.model.FuelRefillEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.RoadHazardEntity
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.StopVisitEntity
import com.example.data.model.TripEntity
import com.example.data.model.VehicleEntity

@Database(
    entities = [
        DaySessionEntity::class,
        LocationPointEntity::class,
        TripEntity::class,
        PlaceEntity::class,
        RouteGroupEntity::class,
        RouteStopEntity::class,
        StopVisitEntity::class,
        VehicleEntity::class,
        FuelRefillEntity::class,
        ServiceEntryEntity::class,
        RoadHazardEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun trackingDao(): TrackingDao

    abstract fun routeDao(): RouteDao

    abstract fun garageAndHazardDao(): GarageAndHazardDao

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

        /** Garaż pojazdów, rejestr tankowań, serwis oraz fotoradary i ostrzeżenia drogowe. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `vehicles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `licensePlate` TEXT NOT NULL, `odometerKm` REAL NOT NULL, `fuelType` TEXT NOT NULL, `inspectionExpiryMillis` INTEGER, `insuranceExpiryMillis` INTEGER, `nextOilChangeKm` REAL, `isDefault` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `fuel_refills` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `dateMillis` INTEGER NOT NULL, `liters` REAL NOT NULL, `pricePerLiter` REAL NOT NULL, `totalCost` REAL NOT NULL, `odometerKm` REAL NOT NULL, `isFullTank` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_fuel_refills_vehicleId` ON `fuel_refills` (`vehicleId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `service_entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `vehicleId` INTEGER NOT NULL, `dateMillis` INTEGER NOT NULL, `title` TEXT NOT NULL, `cost` REAL NOT NULL, `odometerKm` REAL, `category` TEXT NOT NULL, `notes` TEXT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_service_entries_vehicleId` ON `service_entries` (`vehicleId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `road_hazards` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `type` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `speedLimit` INTEGER, `description` TEXT NOT NULL, `timestampMillis` INTEGER NOT NULL, `isUserReported` INTEGER NOT NULL)")
            }
        }

        /** Oznaczanie punktów trasy jako „dziś go nie było”. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `stop_visits` ADD COLUMN `missed` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Przerwy w ciągu dnia: ponowny START kontynuuje ten sam dzień. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `day_sessions` ADD COLUMN `breakMillis` INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "day_tracker_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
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
