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

    private val utc = java.time.ZoneId.of("UTC")

    /** Czas w ms (UTC) dla dnia i godziny. */
    private fun at(date: String, hour: Int, minute: Int = 0): Long =
        LocalDate.parse(date).atTime(hour, minute).atZone(utc).toInstant().toEpochMilli()

    private fun timedTrip(sessionId: Long, start: Long, end: Long, km: Double, mode: String = "CAR", maxKmh: Double = 0.0) = TripEntity(
        sessionId = sessionId, startTime = start, endTime = end, distanceMeters = km * 1000,
        avgSpeedKmh = 0.0, maxSpeedKmh = maxKmh, transportMode = mode,
        startLatitude = 0.0, startLongitude = 0.0, endLatitude = 0.0, endLongitude = 0.0
    )

    @Test
    fun yearHasMonthlyBarsAndLabel() {
        val sessions = listOf(session(1, "2026-02-10", 40.0), session(2, "2026-02-11", 10.0), session(3, "2026-11-02", 5.0))
        val s = TravelStats.compute(StatsPeriod.YEAR, today, 0, sessions, emptyList(), emptyList(), utc)
        assertEquals("Ten rok", s.range.label)
        assertEquals(12, s.days.size)
        assertEquals("Lut", s.days[1].label)
        assertEquals(50.0, s.days[1].km, 0.001)
        assertEquals(3, s.activeDays)
        assertEquals(55.0 / 3, s.avgKmPerActiveDay, 0.001)
        assertEquals("2025", TravelStats.range(StatsPeriod.YEAR, today, -1).label)
    }

    @Test
    fun hourlyMinutesSplitAcrossHours() {
        // 7:40 – 9:10 → 20 min o 7, 60 min o 8, 10 min o 9
        val m = TravelStats.hourlyMinutes(listOf(timedTrip(1, at("2026-11-16", 7, 40), at("2026-11-16", 9, 10), 50.0)), utc)
        assertEquals(20, m[7])
        assertEquals(60, m[8])
        assertEquals(10, m[9])
        assertEquals(90, m.sum())
    }

    @Test
    fun weekStatsSpeedStopsTypicalTimesAndLongestTrip() {
        val sessions = listOf(session(1, "2026-11-16", 60.0), session(2, "2026-11-17", 20.0))
        val trips = listOf(
            timedTrip(1, at("2026-11-16", 7, 0), at("2026-11-16", 8, 0), 60.0, maxKmh = 120.0),
            timedTrip(2, at("2026-11-17", 8, 0), at("2026-11-17", 8, 30), 18.0, maxKmh = 400.0), // błąd GPS
            timedTrip(2, at("2026-11-17", 16, 0), at("2026-11-17", 16, 30), 2.0, mode = "WALK"),
        )
        val places = listOf(place(1, "Biuro", 480), place(2, "Biuro", 60), place(2, "Notatka", 0))
        val s = TravelStats.compute(StatsPeriod.WEEK, today, 0, sessions, trips, places, utc)
        assertEquals(78.0 / 1.5, s.avgMovingKmh, 0.001) // autem 78 km w 1,5 h
        assertEquals(120.0, s.maxSpeedKmh, 0.001)
        assertEquals(540 * 60_000L, s.stopMillis)
        assertEquals(2, s.placeVisits)
        assertEquals(1, s.uniquePlaces)
        assertEquals(7 * 60 + 30, s.typicalStartMinute) // średnio z 7:00 i 8:00
        assertEquals(12 * 60 + 15, s.typicalEndMinute)  // średnio z 8:00 i 16:30
        assertEquals(60.0, s.longestTrip!!.km, 0.001)
        assertEquals(LocalDate.of(2026, 11, 16), s.longestTrip!!.date)
        assertEquals(2.0, s.activeKm, 0.001)
        assertEquals(7, s.busiestHour)
        assertEquals(60.0, s.weekdayAvgKm[0], 0.001) // poniedziałek
    }

    @Test
    fun weekdayAverageIgnoresFutureDays() {
        // Listopad 2026, dziś piątek 20.: poniedziałki 2, 9, 16 (23. jeszcze nie minął)
        val sessions = listOf(session(1, "2026-11-02", 30.0), session(2, "2026-11-16", 60.0))
        val s = TravelStats.compute(StatsPeriod.MONTH, today, 0, sessions, emptyList(), emptyList(), utc)
        assertEquals(30.0, s.weekdayAvgKm[0], 0.001)
        // Dane od 9 listopada: liczą się tylko poniedziałki 9 i 16
        val later = listOf(session(1, "2026-11-09", 30.0), session(2, "2026-11-16", 60.0))
        assertEquals(45.0, TravelStats.compute(StatsPeriod.MONTH, today, 0, later, emptyList(), emptyList(), utc).weekdayAvgKm[0], 0.001)
    }

    @Test
    fun recordsStreaksAndBests() {
        val sessions = listOf(
            session(1, "2026-11-01", 10.0), session(2, "2026-11-02", 15.0), session(3, "2026-11-03", 5.0),
            session(4, "2026-11-18", 100.0), session(5, "2026-11-19", 8.0), session(6, "2026-11-20", 0.0),
        )
        val trips = listOf(
            timedTrip(4, 0, 3_600_000, 95.0, maxKmh = 140.0),
            timedTrip(2, 0, 600_000, 3.0, maxKmh = 300.0),
        )
        val r = com.example.data.stats.TravelRecordsCalculator.compute(
            sessions, trips, listOf(place(1, "Dom", 30), place(4, "Dom", 30), place(4, "Sklep", 90)), today
        )
        assertEquals(138.0, r.totalKm, 0.001)
        assertEquals(5, r.activeDays)
        assertEquals(3, r.longestStreak)
        assertEquals(LocalDate.of(2026, 11, 3), r.longestStreakEnd)
        assertEquals(2, r.currentStreak) // 18. i 19.; dziś (20.) bez jazdy
        assertEquals(100.0, r.longestDay!!.km, 0.001)
        assertEquals(95.0, r.longestTrip!!.km, 0.001)
        assertEquals(140.0, r.topSpeedKmh, 0.001)
        assertEquals("Dom", r.favouritePlace!!.name)
        assertEquals(LocalDate.of(2026, 11, 1), r.firstDay)
    }

    @Test
    fun dayActivityTimelineFactsAndSpeedBands() {
        val d = "2026-11-16"
        val trips = listOf(
            timedTrip(1, at(d, 7, 0), at(d, 7, 30), 20.0),
            timedTrip(1, at(d, 12, 0), at(d, 12, 20), 1.5, mode = "WALK"),
            timedTrip(1, at(d, 9, 0), at(d, 9, 5), 0.0, mode = "STATIONARY"),
        )
        val places = listOf(
            PlaceEntity(sessionId = 1, latitude = 0.0, longitude = 0.0, arrivalTimestamp = at(d, 7, 30),
                departureTimestamp = at(d, 12, 0), durationMinutes = 270, placeName = "Biuro")
        )
        // Punkty co 10 s: 5 min po 50 km/h, 3 min po 100 km/h
        val start = at(d, 7, 0)
        val points = (0 until 48).map { i ->
            com.example.data.model.LocationPointEntity(
                sessionId = 1, latitude = 0.0, longitude = 0.0, timestamp = start + i * 10_000L, accuracy = 5f,
                speed = if (i < 30) (50 / 3.6).toFloat() else (100 / 3.6).toFloat()
            )
        }
        val a = com.example.data.stats.DayActivityCalculator.compute(trips, places, points, sessionStart = at(d, 6, 50), sessionEnd = at(d, 13, 0))
        assertEquals(at(d, 6, 50), a.dayStart)
        assertEquals(at(d, 13, 0), a.dayEnd)
        assertEquals(3, a.segments.size) // postój „STATIONARY” pominięty
        assertEquals(at(d, 7, 0), a.firstMove)
        assertEquals(at(d, 12, 20), a.lastMove)
        assertEquals(20.0, a.longestTrip!!.distanceMeters / 1000, 0.001)
        assertEquals("Biuro", a.longestStop!!.placeName)
        assertEquals(1.5, a.activeKm, 0.001)
        assertEquals(40.0, a.avgMovingKmh, 0.001) // autem 20 km w 30 min
        val bands = a.speedBands
        assertEquals(4, bands.size)
        assertEquals(300_000L, bands[1].millis) // 30–60
        assertEquals(170_000L, bands[3].millis) // ponad 90 (ostatni punkt nie ma następnego)
    }
}
