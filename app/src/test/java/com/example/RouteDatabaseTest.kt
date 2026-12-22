package com.example

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.model.DaySessionEntity
import com.example.data.routes.ImportedStop
import com.example.data.routes.RouteRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RouteDatabaseTest {

    private val app: Application = ApplicationProvider.getApplicationContext()

    /** Baza z wersji 2 (sprzed bazy adresów) musi przejść na aktualną wersję (3, potem 4: garaż i ostrzeżenia) bez utraty historii. */
    @Test fun migrationFrom2ToLatestKeepsHistory() = runBlocking {
        val name = "migration_test.db"
        app.deleteDatabase(name)
        val file = app.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE IF NOT EXISTS `day_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dateString` TEXT NOT NULL, `formattedDate` TEXT NOT NULL, `startTime` INTEGER NOT NULL, `endTime` INTEGER, `totalDistanceMeters` REAL NOT NULL, `isActive` INTEGER NOT NULL, `tripCount` INTEGER NOT NULL, `placeCount` INTEGER NOT NULL, `startOdometerKm` REAL, `endOdometerKm` REAL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `location_points` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `timestamp` INTEGER NOT NULL, `accuracy` REAL NOT NULL, `speed` REAL NOT NULL, `bearing` REAL NOT NULL, `altitude` REAL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_location_points_sessionId` ON `location_points` (`sessionId`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `trips` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `startTime` INTEGER NOT NULL, `endTime` INTEGER NOT NULL, `distanceMeters` REAL NOT NULL, `avgSpeedKmh` REAL NOT NULL, `maxSpeedKmh` REAL NOT NULL, `transportMode` TEXT NOT NULL, `startLatitude` REAL NOT NULL, `startLongitude` REAL NOT NULL, `endLatitude` REAL NOT NULL, `endLongitude` REAL NOT NULL)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_trips_sessionId` ON `trips` (`sessionId`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `places` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `arrivalTimestamp` INTEGER NOT NULL, `departureTimestamp` INTEGER NOT NULL, `durationMinutes` INTEGER NOT NULL, `placeName` TEXT NOT NULL, `addressDetails` TEXT)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_sessionId` ON `places` (`sessionId`)")
            db.execSQL("INSERT INTO day_sessions (dateString, formattedDate, startTime, totalDistanceMeters, isActive, tripCount, placeCount) VALUES ('2026-12-01', '1 grudnia 2026', 1000, 12345.0, 0, 3, 2)")
            db.version = 2
        }

        val room = Room.databaseBuilder(app, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6)
            .allowMainThreadQueries()
            .build()
        try {
            val session = room.trackingDao().getSessionById(1)
            assertNotNull(session)
            assertEquals(12345.0, session!!.totalDistanceMeters, 0.0)
            assertTrue(room.routeDao().getGroups().isEmpty())
            // Tabele z wersji 4 (garaż) istnieją i są puste.
            assertTrue(room.garageAndHazardDao().getAllVehicles().first().isEmpty())
        } finally {
            room.close()
        }
    }

    @Test fun importGroupsAndRecordVisitOnce() = runBlocking {
        val repo = RouteRepository(app)
        val dao = AppDatabase.getDatabase(app).trackingDao()
        val sessionId = dao.insertSession(
            DaySessionEntity(dateString = "2026-12-09", formattedDate = "9 grudnia 2026", startTime = 1L, isActive = true)
        )
        val result = repo.importStops(
            listOf(
                ImportedStop("A", "Długa 5, Kraków", 50.06, 19.94, group = "Trasa testowa X"),
                ImportedStop("B", "Rynek 1, Wieliczka", 49.98, 20.06),
            ),
            defaultGroupId = null,
            newGroupName = "Nowa testowa Y"
        )
        assertEquals(2, result.groupIds.size)
        val fallback = result.fallbackGroupId!!
        val stopB = repo.dao.getStops(fallback).single()
        assertEquals("B", stopB.name)

        assertTrue(repo.recordVisit(stopB, sessionId, 49.98, 20.06, 4.0, automatic = true))
        assertFalse("Drugi przejazd nie zapisuje punktu ponownie", repo.recordVisit(stopB, sessionId, 49.98, 20.06, 3.0, automatic = true))
        val places = dao.getPlacesForSessionSync(sessionId)
        assertEquals(1, places.size)
        assertEquals("B", places[0].placeName)
        assertTrue(places[0].addressDetails!!.startsWith("[${RouteRepository.VISIT_CATEGORY}]"))
        assertEquals(listOf(stopB.id), repo.dao.getVisitedStopIds(sessionId))

        repo.deleteGroup(fallback)
        assertTrue(repo.dao.getVisitedStopIds(sessionId).isEmpty())
    }

    @Test fun editVisitArrivalTimeUpdatesVisitAndPlace() = runBlocking {
        val repo = RouteRepository(app)
        val dao = AppDatabase.getDatabase(app).trackingDao()
        val sessionId = dao.insertSession(
            DaySessionEntity(dateString = "2026-12-10", formattedDate = "10 grudnia 2026", startTime = 1_765_350_000_000L, isActive = true)
        )
        val result = repo.importStops(
            listOf(
                ImportedStop("Klient 1", "ul. Polna 1, Warszawa", 52.23, 21.01, group = "Trasa edycji"),
                ImportedStop("Klient 2", "ul. Leśna 2, Warszawa", 52.24, 21.02, group = "Trasa edycji")
            ),
            defaultGroupId = null,
            newGroupName = null
        )
        val groupId = result.groupIds.single()
        val stops = repo.dao.getStops(groupId)
        val stop1 = stops[0]
        val stop2 = stops[1]

        val initialTime = 1_765_360_000_000L
        val editedTime = RouteRepository.mergeHourMinuteIntoDay(initialTime, 14, 35)
        assertTrue(repo.recordVisit(stop1, sessionId, 52.23, 21.01, 5.0, automatic = true, timestamp = initialTime))
        assertTrue(repo.updateVisitArrivalTime(stop1, sessionId, editedTime))

        val updatedVisit1 = repo.dao.getVisit(stop1.id, sessionId)
        assertNotNull(updatedVisit1)
        assertEquals(editedTime, updatedVisit1!!.timestamp)
        assertFalse(updatedVisit1.automatic)

        val customTime2 = RouteRepository.mergeHourMinuteIntoDay(initialTime, 9, 15)
        assertTrue(repo.updateVisitArrivalTime(stop2, sessionId, customTime2))
        val createdVisit2 = repo.dao.getVisit(stop2.id, sessionId)
        assertNotNull(createdVisit2)
        assertEquals(customTime2, createdVisit2!!.timestamp)
        assertFalse(createdVisit2.automatic)

        val places = dao.getPlacesForSessionSync(sessionId)
        assertEquals(2, places.size)
        val place1 = places.first { it.placeName == stop1.name }
        val place2 = places.first { it.placeName == stop2.name }
        assertEquals(editedTime, place1.arrivalTimestamp)
        assertEquals(editedTime, place1.departureTimestamp)
        assertEquals(customTime2, place2.arrivalTimestamp)
        assertEquals(customTime2, place2.departureTimestamp)
    }
}
