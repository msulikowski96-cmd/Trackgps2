package com.example

import com.example.data.model.LocationPointEntity
import com.example.data.stats.DrivingScoreCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingScoreTest {

    /** Jazda na wschód wzdłuż równoleżnika: co sekundę punkt z podaną prędkością (km/h). */
    private fun drive(speedsKmh: List<Double>, accuracy: Float = 5f, startMs: Long = 1_700_000_000_000L): List<LocationPointEntity> {
        val metersPerDegLon = 111_320.0 * Math.cos(Math.toRadians(52.0))
        var lon = 21.0
        return speedsKmh.mapIndexed { i, kmh ->
            val ms = kmh / 3.6
            if (i > 0) lon += ms / metersPerDegLon
            LocationPointEntity(sessionId = 1, latitude = 52.0, longitude = lon, timestamp = startMs + i * 1000L,
                accuracy = accuracy, speed = ms.toFloat())
        }
    }

    @Test
    fun smoothDrivingScoresHigh() {
        val speeds = List(60) { 50.0 } + List(240) { 50.0 + (it % 10) * 0.5 }
        val s = DrivingScoreCalculator.calculate(drive(speeds))!!
        assertEquals(0, s.harshBrakings)
        assertEquals(0, s.harshAccelerations)
        assertTrue("score ${s.score}", s.score >= 95)
        assertEquals("Wzorowo", s.label)
    }

    @Test
    fun harshBrakingsAreCountedOncePerEvent() {
        val brake = listOf(60.0, 45.0, 30.0, 15.0, 5.0) // ok. 4 m/s² przez kilka sekund = 1 zdarzenie
        val speeds = List(80) { 60.0 } + brake + List(5) { 5.0 } + List(20) { 5.0 + it * 2.75 } + List(80) { 60.0 } + brake
        val s = DrivingScoreCalculator.calculate(drive(speeds))!!
        assertEquals(2, s.harshBrakings)
        assertTrue(s.score < 95)
        assertTrue(s.tip.contains("hamowania"))
    }

    @Test
    fun veryHighSpeedLowersScore() {
        val s = DrivingScoreCalculator.calculate(drive(List(300) { 160.0 }))!!
        assertEquals(300 - 1, s.highSpeedSeconds.toInt())
        assertTrue("score ${s.score}", s.score <= 70)
        assertTrue(s.tip.contains("140"))
        assertEquals(160.0, s.maxSpeedKmh, 0.5)
    }

    @Test
    fun inaccuratePointsAndShortDaysAreIgnored() {
        assertNull(DrivingScoreCalculator.calculate(drive(List(300) { 50.0 }, accuracy = 80f)))
        assertNull(DrivingScoreCalculator.calculate(drive(List(30) { 50.0 }))) // ok. 0,4 km
    }

    @Test
    fun gpsJumpsAreNotHarshEvents() {
        val speeds = List(100) { 50.0 }.toMutableList()
        speeds[50] = 200.0 // pojedynczy odskok: przyspieszenie ~40 m/s² – nierealne
        val s = DrivingScoreCalculator.calculate(drive(speeds))!!
        assertEquals(0, s.harshAccelerations)
        assertEquals(0, s.harshBrakings)
    }

    @Test
    fun combineWeightsByKilometers() {
        val a = DrivingScoreCalculator.calculate(drive(List(300) { 50.0 }))!!
        val b = DrivingScoreCalculator.calculate(drive(List(300) { 160.0 }))!!
        val c = DrivingScoreCalculator.combine(listOf(a, b))!!
        assertEquals(a.drivenKm + b.drivenKm, c.drivenKm, 0.001)
        assertTrue(c.score in b.score..a.score)
    }
}
