package com.example

import com.example.data.model.RoadHazardEntity
import com.example.data.safety.AlertLevel
import com.example.data.safety.SpeedCameraDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GarageAndSafetyTest {

    @Test
    fun `verify speed camera database has built in Polish cameras`() {
        val cameras = SpeedCameraDatabase.BUILT_IN_CAMERAS
        assertTrue("Database should have multiple cameras", cameras.size >= 25)
        assertTrue("Should include Tunel S2 Ursynów", cameras.any { it.description.contains("Ursynów") })
    }

    @Test
    fun `verify distance calculation between two known GPS coordinates`() {
        // Warszawa PKiN (52.2319, 21.0067) do Dworca Centralnego (52.2289, 21.0032) ~ 400m
        val dist = SpeedCameraDatabase.calculateDistanceMeters(52.2319, 21.0067, 52.2289, 21.0032)
        assertTrue("Distance should be approx 300-500 meters", dist in 300.0..500.0)
    }

    @Test
    fun `verify radar proximity alert triggers correctly for upcoming speed camera`() {
        val testCamera = RoadHazardEntity(
            id = 999,
            type = "SPEED_CAMERA",
            latitude = 52.2300,
            longitude = 21.0100,
            speedLimit = 50,
            description = "Testowy fotoradar",
            timestampMillis = 0
        )

        // Kierowca 300 m od fotoradaru jadący z prędkością 65 km/h (przekracza limit 50)
        val alert = SpeedCameraDatabase.findNearestHazard(
            currentLat = 52.2275,
            currentLon = 21.0100,
            currentBearing = 0f, // jadąc na północ w stronę kamery
            currentSpeedKmh = 65.0,
            allHazards = listOf(testCamera),
            maxDistanceMeters = 1000.0
        )

        assertNotNull(alert)
        assertEquals(50, alert?.speedLimit)
        assertTrue(alert?.isSpeeding == true)
        assertTrue("Distance should be under 500m", (alert?.distanceMeters ?: 0.0) < 500.0)
    }

    @Test
    fun `verify isAhead detects objects in front of heading and ignores objects behind`() {
        // Kierowca jedzie na północ (bearing 0)
        val northHazardBearing = 10f // lekko po prawej z przodu
        val southHazardBearing = 170f // z tyłu

        assertTrue(SpeedCameraDatabase.isAhead(0f, northHazardBearing, 75f))
        assertFalse(SpeedCameraDatabase.isAhead(0f, southHazardBearing, 75f))
    }
}
