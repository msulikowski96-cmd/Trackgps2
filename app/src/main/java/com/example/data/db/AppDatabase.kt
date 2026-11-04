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
import com.example.data.model.TripEntity

@Database(
    entities = [
        DaySessionEntity::class,
        LocationPointEntity::class,
        TripEntity::class,
        PlaceEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun trackingDao(): TrackingDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_sessions ADD COLUMN startOdometerKm REAL DEFAULT NULL")
                db.execSQL("ALTER TABLE day_sessions ADD COLUMN endOdometerKm REAL DEFAULT NULL")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "day_tracker_database"
                )
                    .addMigrations(MIGRATION_1_2)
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
