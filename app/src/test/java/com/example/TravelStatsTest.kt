package com.example

import com.example.data.model.DaySessionEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import com.example.data.stats.StatsPeriod
import com.example.data.stats.TravelStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TravelStatsTest {

    private val today = LocalDate.of(2026, 11, 20) // piątek

    private fun session(id: Long, date: String, km: Double) =
        DaySessionEntity(id = id, dateString = date, formattedDate = date, startTime = id, totalDistanceMeters = km * 1000)

    private fun trip(sessionId: Long, minutes: Long, km: Double, mode: String) = TripEntity(
        sessionId = sessionId, startTime = 0, endTime = minutes * 60_000, distanceMeters = km * 1000,
        avgSpeedKmh = 0.0, maxSpeedKmh = 0.0, transportMode = mode,
        startLatitude = 0.0, startLongitude = 0.0, endLatitude = 0.0, endLongitude = 0.0
    )

    private fun place(sessionId: Long, name: String, minutes: Long) = PlaceEntity(
        sessionId = sessionId, latitude = 0.0, longitude = 0.0, arrivalTimestamp = 0, departureTimestamp = 0,
        durationMinutes = minutes, placeName = name
    )

    @Test
    fun weekRangeStartsOnMonday() {
        val r = TravelStats.range(StatsPeriod.WEEK, today)
        assertEquals(LocalDate.of(2026, 11, 16), r.start)
        assertEquals(LocalDate.of(2026, 11, 22), r.end)
        assertEquals("Ten tydzień", r.label)
        assertEquals(LocalDate.of(2026, 11, 9), TravelStats.range(StatsPeriod.WEEK, today, -1).start)
    }

    @Test
    fun monthRangeAndLabel() {
        val r = TravelStats.range(StatsPeriod.MONTH, today)
        assertEquals(LocalDate.of(2026, 11, 1), r.start)
        assertEquals(LocalDate.of(2026, 11, 30), r.end)
        assertEquals("Listopad", r.label)
        assertEquals("Grudzień 2025", TravelStats.range(StatsPeriod.MONTH, today, -11).label)
    }

    @Test
    fun weekStatsSumDaysModesAndPlaces() {
        val sessions = listOf(
            session(1, "2026-11-16", 20.0),   // pon
            session(2, "2026-11-18", 30.0),   // śr
            session(3, "2026-11-12", 25.0),   // poprzedni tydzień
        )
        val trips = listOf(
            trip(1, 30, 18.0, "CAR"), trip(1, 20, 2.0, "WALK"),
            trip(2, 40, 30.0, "CAR"), trip(2, 90, 0.0, "STATIONARY"),
            trip(3, 30, 25.0, "CAR"),
        )
        val places = listOf(
            place(1, "Biuro", 480), place(2, "Biuro", 400), place(2, "Sklep", 20), place(3, "Dom", 600)
        )
        val s = TravelStats.compute(StatsPeriod.WEEK, today, 0, sessions, trips, places)
        assertEquals(50.0, s.totalKm, 0.001)
        assertEquals(25.0, s.previousKm, 0.001)
        assertEquals(100, s.changePercent)
        assertEquals(2, s.activeDays)
        assertEquals(7, s.days.size)
        assertEquals("Pn", s.days.first().label)
        assertEquals(30.0, s.bestDay!!.km, 0.001)
        assertEquals(90 * 60_000L, s.movingMillis)
        assertEquals(3, s.tripCount)
        assertEquals("CAR", s.kmByMode.first().first)
        assertEquals(48.0, s.kmByMode.first().second, 0.001)
        assertEquals("Biuro", s.topPlaces.first().name)
        assertEquals(2, s.topPlaces.first().visits)
        assertEquals(2, s.topPlaces.size)
    }

    @Test
    fun emptyPeriodHasNoChange() {
        val s = TravelStats.compute(StatsPeriod.MONTH, today, 0, emptyList(), emptyList(), emptyList())
        assertEquals(0.0, s.totalKm, 0.0)
        assertNull(s.changePercent)
        assertNull(s.bestDay)
        assertEquals(30, s.days.size)
    }
}
