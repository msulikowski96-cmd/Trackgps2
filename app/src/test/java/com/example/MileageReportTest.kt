package com.example

import com.example.data.export.MileageReportBuilder
import com.example.data.model.DaySessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MileageReportTest {

    private fun session(
        id: Long,
        date: String,
        meters: Double = 0.0,
        start: Double? = null,
        end: Double? = null,
        places: Int = 0,
        startTime: Long = id
    ) = DaySessionEntity(
        id = id,
        dateString = date,
        formattedDate = date,
        startTime = startTime,
        totalDistanceMeters = meters,
        placeCount = places,
        startOdometerKm = start,
        endOdometerKm = end
    )

    @Test
    fun availableMonthsAreNewestFirstAndDistinct() {
        val sessions = listOf(
            session(1, "2026-09-07"), session(2, "2026-10-02"),
            session(3, "2026-10-15"), session(4, "2025-12-31")
        )
        assertEquals(listOf("2026-10", "2026-09", "2025-12"), MileageReportBuilder.availableMonths(sessions))
    }

    @Test
    fun sessionsWithMalformedDateAreIgnored() {
        val sessions = listOf(session(1, "bad"), session(2, "٢٠٢٦-١٠-٠٢"), session(3, "2026-10-02"))
        assertEquals(listOf("2026-10"), MileageReportBuilder.availableMonths(sessions))
        assertEquals(1, MileageReportBuilder.build(sessions, "2026-10").daysCount)
    }

    @Test
    fun buildFiltersMonthAndSortsByDate() {
        val sessions = listOf(
            session(1, "2026-10-15", meters = 10_000.0),
            session(2, "2026-09-30", meters = 99_000.0),
            session(3, "2026-10-02", meters = 5_000.0)
        )
        val report = MileageReportBuilder.build(sessions, "2026-10")
        assertEquals(listOf("2026-10-02", "2026-10-15"), report.rows.map { it.dateString })
        assertEquals(15.0, report.totalGpsKm, 0.001)
    }

    @Test
    fun sameDaySessionsAreOrderedByStartTime() {
        val sessions = listOf(
            session(1, "2026-10-02", places = 2, startTime = 500),
            session(2, "2026-10-02", places = 1, startTime = 100)
        )
        assertEquals(listOf(1, 2), MileageReportBuilder.build(sessions, "2026-10").rows.map { it.placeCount })
    }

    @Test
    fun odometerKmUsedWhenBothReadingsPresentOtherwiseGps() {
        val sessions = listOf(
            session(1, "2026-10-01", meters = 40_000.0, start = 1000.0, end = 1050.0),
            session(2, "2026-10-02", meters = 30_000.0, start = 1050.0, end = null),
            session(3, "2026-10-03", meters = 20_000.0, start = 2000.0, end = 1990.0)
        )
        val r = MileageReportBuilder.build(sessions, "2026-10")
        assertEquals(50.0, r.rows[0].effectiveKm, 0.001)
        assertEquals(30.0, r.rows[1].effectiveKm, 0.001)
        assertNull(r.rows[2].odometerKm)
        assertEquals(1, r.daysWithOdometer)
        assertEquals(50.0, r.totalOdometerKm, 0.001)
        assertEquals(100.0, r.totalEffectiveKm, 0.001)
        assertEquals(90.0, r.totalGpsKm, 0.001)
    }

    @Test
    fun monthLabelIsPolish() {
        assertEquals("październik 2026", MileageReportBuilder.monthLabel("2026-10"))
        assertEquals("luty 2026", MileageReportBuilder.monthLabel("2026-02"))
        assertEquals("2026-99", MileageReportBuilder.monthLabel("2026-99"))
    }

    @Test
    fun dayOfWeekIsCorrect() {
        assertEquals("poniedziałek", MileageReportBuilder.dayOfWeekName("2026-10-12"))
        assertEquals("niedziela", MileageReportBuilder.dayOfWeekName("2026-10-11"))
        assertEquals("czwartek", MileageReportBuilder.dayOfWeekName("2024-02-29"))
        assertEquals("", MileageReportBuilder.dayOfWeekName("nie-data"))
        assertEquals("", MileageReportBuilder.dayOfWeekName("2026-13-01"))
    }

    @Test
    fun formatKmUsesDecimalComma() {
        assertEquals("12,3", MileageReportBuilder.formatKm(12.34))
        assertEquals("0,0", MileageReportBuilder.formatKm(0.0))
        assertEquals("", MileageReportBuilder.formatKm(null))
        assertEquals("145200,5", MileageReportBuilder.formatKm(145200.5))
    }

    @Test
    fun csvHasBomHeaderRowsAndTotals() {
        val sessions = listOf(
            session(1, "2026-10-12", meters = 42_300.0, start = 1000.0, end = 1045.5, places = 3),
            session(2, "2026-10-13", meters = 10_000.0)
        )
        val csv = MileageReportBuilder.toCsv(MileageReportBuilder.build(sessions, "2026-10"))
        assertTrue(csv.startsWith("﻿"))
        val lines = csv.removePrefix("﻿").split("\r\n")
        assertEquals("Raport przebiegu;październik 2026", lines[0])
        assertEquals("", lines[1])
        assertEquals(
            "Data;Dzień tygodnia;Licznik początek [km];Licznik koniec [km];" +
                "Przebieg z licznika [km];Dystans GPS [km];Liczba punktów;Cel wyjazdu",
            lines[2]
        )
        assertEquals("2026-10-12;poniedziałek;1000,0;1045,5;45,5;42,3;3;", lines[3])
        assertEquals("2026-10-13;wtorek;;;;10,0;0;", lines[4])
        assertEquals("RAZEM;2 dni;;;45,5;52,3;;", lines[5])
        assertEquals("", lines[6])
    }

    @Test
    fun emptyMonthGivesEmptyTotals() {
        val report = MileageReportBuilder.build(listOf(session(1, "2026-09-01")), "2026-10")
        assertEquals(0, report.daysCount)
        assertEquals(0.0, report.totalGpsKm, 0.0)
        assertTrue(MileageReportBuilder.toCsv(report).contains("RAZEM;0 dni"))
    }

    @Test
    fun fileNameContainsMonth() {
        assertEquals("przebieg_2026-10.csv", MileageReportBuilder.fileName("2026-10"))
    }
}
