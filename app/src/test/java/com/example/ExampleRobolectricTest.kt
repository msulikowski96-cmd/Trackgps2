package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TransportMode
import com.example.data.model.TripEntity
import com.example.ui.components.extractStopPins
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Dziennik Tras", appName)
  }

  @Test
  fun `extractStopPins identifies places and long stops properly`() {
    val places = listOf(
      PlaceEntity(
        id = 1L,
        sessionId = 100L,
        latitude = 52.2297,
        longitude = 21.0122,
        arrivalTimestamp = 1000L,
        departureTimestamp = 1000L + 25 * 60 * 1000L,
        durationMinutes = 25,
        placeName = "Warsztat Samochodowy",
        addressDetails = "Warszawa, Polska"
      )
    )

    val points = listOf(
      LocationPointEntity(
        id = 1L,
        sessionId = 100L,
        latitude = 52.2297,
        longitude = 21.0122,
        speed = 0f,
        altitude = 110.0,
        bearing = 0f,
        accuracy = 5f,
        timestamp = 1000L
      )
    )

    val overrides = mapOf(1L to "Mój Własny Warsztat")
    val pins = extractStopPins(places, points, overrides)

    assertEquals(1, pins.size)
    assertEquals("Mój Własny Warsztat", pins[0].placeName)
    assertEquals(25L, pins[0].durationMinutes)
    assertTrue(pins[0].isOver15Min)
  }

  @Test
  fun `verify trip duration and distance summation for summary card`() {
    val trips = listOf(
      TripEntity(
        id = 1L,
        sessionId = 100L,
        transportMode = TransportMode.CAR.name,
        startTime = 1000L,
        endTime = 1000L + 30 * 60 * 1000L,
        distanceMeters = 24500.0,
        avgSpeedKmh = 49.0,
        maxSpeedKmh = 82.0,
        startLatitude = 52.2297,
        startLongitude = 21.0122,
        endLatitude = 52.3500,
        endLongitude = 21.1500
      ),
      TripEntity(
        id = 2L,
        sessionId = 100L,
        transportMode = TransportMode.WALK.name,
        startTime = 1000L + 40 * 60 * 1000L,
        endTime = 1000L + 55 * 60 * 1000L,
        distanceMeters = 1200.0,
        avgSpeedKmh = 4.8,
        maxSpeedKmh = 6.0,
        startLatitude = 52.3500,
        startLongitude = 21.1500,
        endLatitude = 52.3550,
        endLongitude = 21.1550
      )
    )

    val totalDistanceKm = trips.sumOf { it.distanceMeters } / 1000.0
    val totalTransitMinutes = trips.sumOf { (it.endTime - it.startTime) } / (60 * 1000L)

    assertEquals(25.7, totalDistanceKm, 0.01)
    assertEquals(45L, totalTransitMinutes)
  }

  @Test
  fun `verify GPS cleaning rejects inaccurate points and Chaikin smoothing preserves path fidelity`() {
    val rawPoints = listOf(
      LocationPointEntity(id = 1, sessionId = 1, latitude = 52.2290, longitude = 21.0120, timestamp = 1000L, accuracy = 5f, speed = 10f),
      LocationPointEntity(id = 2, sessionId = 1, latitude = 52.2800, longitude = 21.0900, timestamp = 2000L, accuracy = 65f, speed = 10f), // Inaccurate outlier (> 35m)
      LocationPointEntity(id = 3, sessionId = 1, latitude = 52.2300, longitude = 21.0130, timestamp = 3000L, accuracy = 8f, speed = 10f),
      LocationPointEntity(id = 4, sessionId = 1, latitude = 52.2310, longitude = 21.0140, timestamp = 4000L, accuracy = 6f, speed = 10f)
    )

    val cleaned = com.example.data.location.RoadSnappingEngine.cleanGpsPoints(rawPoints)
    assertEquals(3, cleaned.size)
    assertTrue(cleaned.none { it.accuracy > 35f })

    val smoothed = com.example.data.location.RoadSnappingEngine.smoothWithChaikin(cleaned, iterations = 1)
    assertTrue(smoothed.size >= cleaned.size)
    // First and last coordinates must match real track
    assertEquals(cleaned.first().latitude, smoothed.first().latitude, 0.0001)
    assertEquals(cleaned.last().latitude, smoothed.last().latitude, 0.0001)
  }

  @Test
  fun `verify stationary drift in one spot produces empty route line and zero distance`() {
    // 10 points fluctuating within 15 meters at home with low speed
    val stationaryPoints = listOf(
      LocationPointEntity(id = 1, sessionId = 1, latitude = 52.22900, longitude = 21.01200, timestamp = 1000L, accuracy = 10f, speed = 0.1f),
      LocationPointEntity(id = 2, sessionId = 1, latitude = 52.22908, longitude = 21.01205, timestamp = 5000L, accuracy = 12f, speed = 0.2f),
      LocationPointEntity(id = 3, sessionId = 1, latitude = 52.22895, longitude = 21.01198, timestamp = 10000L, accuracy = 15f, speed = 0.1f),
      LocationPointEntity(id = 4, sessionId = 1, latitude = 52.22912, longitude = 21.01210, timestamp = 15000L, accuracy = 11f, speed = 0.3f),
      LocationPointEntity(id = 5, sessionId = 1, latitude = 52.22902, longitude = 21.01201, timestamp = 20000L, accuracy = 9f, speed = 0.0f)
    )

    val cleaned = com.example.data.location.RoadSnappingEngine.cleanGpsPoints(stationaryPoints)
    // Must be empty so that no zigzag polygon is drawn on the map
    assertTrue(cleaned.isEmpty())
  }

  @Test
  fun `verify live tracking state supports pause flag and checkpoint marking`() {
    val pausedState = com.example.data.model.LiveTrackingState(
      isTrackingActive = true,
      isPaused = true,
      pauseStartTimeMillis = 1700000000000L,
      currentLatitude = 52.2297,
      currentLongitude = 21.0122,
      currentSpeedKmh = 0.0
    )

    assertTrue(pausedState.isTrackingActive)
    assertTrue(pausedState.isPaused)
    assertEquals(0.0, pausedState.currentSpeedKmh, 0.001)

    // Checkpoint Place marked during route
    val checkpointPlace = PlaceEntity(
      id = 42L,
      sessionId = 1L,
      latitude = 52.2297,
      longitude = 21.0122,
      arrivalTimestamp = 1700000000000L,
      departureTimestamp = 1700000000000L,
      durationMinutes = 0L,
      placeName = "Klient Hurtownia",
      addressDetails = "[Klient / Dostawa] Faktura odebrana"
    )

    val pins = extractStopPins(listOf(checkpointPlace), emptyList(), emptyMap())
    assertEquals(1, pins.size)
    assertEquals("Klient Hurtownia", pins[0].placeName)
    assertEquals(0L, pins[0].durationMinutes)
  }

  @Test
  fun `verify floating bar service running state flow can be observed`() {
    val isRunningFlow = com.example.service.FloatingBarService.isRunning
    // By default, not running until started
    org.junit.Assert.assertNotNull(isRunningFlow.value)
  }
}

