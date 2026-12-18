package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.db.AppDatabase
import com.example.data.export.FullBackupManager
import com.example.data.model.DaySessionEntity
import com.example.data.model.FuelRefillEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.RouteGroupEntity
import com.example.data.model.RouteStopEntity
import com.example.data.model.ServiceEntryEntity
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.data.model.VehicleEntity
import com.example.data.parking.ParkedCar
import com.example.data.parking.ParkingStore
import com.example.data.routes.RoutePlanStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FullBackupManagerTest {

    @Test
    fun exportAndImportJsonRoundTripRestoresAndDeduplicates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getDatabase(context)
        withContext(Dispatchers.IO) { db.clearAllTables() }
        val manager = FullBackupManager(context)

        val groupId = db.routeDao().insertGroup(RouteGroupEntity(name = "Dostawy Centrum", createdAt = 1_700_000_000_000L))
        db.routeDao().insertStops(
            listOf(
                RouteStopEntity(
                    groupId = groupId,
                    name = "Sklep A",
                    address = "Marszałkowska 1, Warszawa",
                    latitude = 52.23,
                    longitude = 21.01,
                    orderIndex = 0
                )
            )
        )
        val sessionId = db.trackingDao().insertSession(
            DaySessionEntity(
                dateString = "2026-10-12",
                formattedDate = "12 października 2026",
                startTime = 1_791_800_000_000L,
                endTime = 1_791_803_600_000L,
                totalDistanceMeters = 12_500.0,
                isActive = false,
                tripCount = 1,
                placeCount = 1
            )
        )
        db.trackingDao().insertTrip(
            TripEntity(
                sessionId = sessionId,
                startTime = 1_791_800_000_000L,
                endTime = 1_791_801_800_000L,
                distanceMeters = 12_500.0,
                avgSpeedKmh = 45.0,
                maxSpeedKmh = 68.0,
                transportMode = TransportMode.CAR.name,
                startLatitude = 52.22,
                startLongitude = 21.00,
                endLatitude = 52.25,
                endLongitude = 21.05
            )
        )
        db.trackingDao().insertPlace(
            PlaceEntity(
                sessionId = sessionId,
                latitude = 52.25,
                longitude = 21.05,
                arrivalTimestamp = 1_791_801_800_000L,
                departureTimestamp = 1_791_803_600_000L,
                durationMinutes = 30L,
                placeName = "Magazyn"
            )
        )
        db.trackingDao().insertPoints(
            listOf(
                LocationPointEntity(sessionId = sessionId, latitude = 52.22, longitude = 21.00, timestamp = 1_791_800_000_000L, accuracy = 5f),
                LocationPointEntity(sessionId = sessionId, latitude = 52.25, longitude = 21.05, timestamp = 1_791_801_800_000L, accuracy = 5f)
            )
        )
        val vehId = db.garageAndHazardDao().insertVehicle(
            VehicleEntity(name = "Bus IVECO", licensePlate = "WA12345", odometerKm = 182_000.0, isDefault = true)
        )
        db.garageAndHazardDao().insertRefill(
            FuelRefillEntity(vehicleId = vehId, dateMillis = 1_791_800_500_000L, liters = 55.0, pricePerLiter = 6.49, totalCost = 356.95, odometerKm = 182_000.0)
        )
        db.garageAndHazardDao().insertServiceEntry(
            ServiceEntryEntity(vehicleId = vehId, dateMillis = 1_791_800_600_000L, title = "Wymiana oleju", cost = 480.0, odometerKm = 181_500.0)
        )
        ParkingStore.save(context, ParkedCar(52.23, 21.01, 1_791_803_600_000L, "Parking A", false))
        RoutePlanStore.setRadius(context, 30)

        val exportedJson = manager.exportFullBackupJson()
        assertTrue(exportedJson.contains("gps4_full_backup"))
        assertTrue(exportedJson.contains("Dostawy Centrum"))
        assertTrue(exportedJson.contains("Bus IVECO"))

        // Wyczyść bazę i zaimportuj z pliku JSON
        withContext(Dispatchers.IO) { db.clearAllTables() }
        ParkingStore.clear(context)
        val backupFile = File(context.cacheDir, "test_backup.json").apply {
            writeText(exportedJson, Charsets.UTF_8)
        }
        val importResult = manager.importFromUri(Uri.fromFile(backupFile)).getOrThrow()
        assertEquals("JSON", importResult.sourceFormat)
        assertEquals(1, importResult.routeGroupsAdded)
        assertEquals(1, importResult.routeStopsAdded)
        assertEquals(1, importResult.daySessionsAdded)
        assertEquals(1, importResult.vehiclesAdded)

        // Ponowny import tego samego pliku nie duplikuje rekordów
        val secondImport = manager.importFromUri(Uri.fromFile(backupFile)).getOrThrow()
        assertEquals(0, secondImport.routeGroupsAdded)
        assertEquals(0, secondImport.daySessionsAdded)
        assertEquals(0, secondImport.vehiclesAdded)

        val restoredCar = ParkingStore.load(context)
        assertNotNull(restoredCar)
        assertEquals("Parking A", restoredCar?.address)
    }

    @Test
    fun importLegacyGpxCreatesSessionWithPointsAndPlace() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.getDatabase(context)
        withContext(Dispatchers.IO) { db.clearAllTables() }
        val manager = FullBackupManager(context)

        val gpx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1">
              <wpt lat="52.2297" lon="21.0122">
                <name>Start Warszawa</name>
                <time>2026-08-10T08:00:00Z</time>
              </wpt>
              <trk>
                <trkseg>
                  <trkpt lat="52.2297" lon="21.0122">
                    <time>2026-08-10T08:00:00Z</time>
                  </trkpt>
                  <trkpt lat="52.2400" lon="21.0200">
                    <time>2026-08-10T08:10:00Z</time>
                  </trkpt>
                </trkseg>
              </trk>
            </gpx>
        """.trimIndent()

        val gpxFile = File(context.cacheDir, "legacy_track.gpx").apply {
            writeText(gpx, Charsets.UTF_8)
        }
        val res = manager.importFromUri(Uri.fromFile(gpxFile)).getOrThrow()
        assertEquals("GPX", res.sourceFormat)
        assertEquals(1, res.daySessionsAdded)

        val sessions = db.trackingDao().getAllSessions().first()
        assertEquals(1, sessions.size)
        val pts = db.trackingDao().getPointsForSessionSync(sessions.first().id)
        assertEquals(2, pts.size)
        val places = db.trackingDao().getPlacesForSessionSync(sessions.first().id)
        assertEquals(1, places.size)
        assertEquals("Start Warszawa", places.first().placeName)
    }
}
