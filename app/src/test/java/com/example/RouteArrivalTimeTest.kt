package com.example

import com.example.data.routes.RouteRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class RouteArrivalTimeTest {

    @Test
    fun mergeHourMinuteIntoDay_preservesCalendarDayAndZerosSubMinutes() {
        val tz = TimeZone.getTimeZone("Europe/Warsaw")
        val base = Calendar.getInstance(tz).apply {
            set(2026, Calendar.DECEMBER, 17, 11, 42, 37)
            set(Calendar.MILLISECOND, 654)
        }.timeInMillis

        val merged = RouteRepository.mergeHourMinuteIntoDay(base, 8, 5, tz)

        val result = Calendar.getInstance(tz).apply { timeInMillis = merged }
        assertEquals(2026, result.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, result.get(Calendar.MONTH))
        assertEquals(17, result.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, result.get(Calendar.HOUR_OF_DAY))
        assertEquals(5, result.get(Calendar.MINUTE))
        assertEquals(0, result.get(Calendar.SECOND))
        assertEquals(0, result.get(Calendar.MILLISECOND))
    }

    @Test
    fun mergeHourMinuteIntoDay_clampsOutOfRangeValues() {
        val tz = TimeZone.getTimeZone("UTC")
        val base = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JANUARY, 2, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val merged = RouteRepository.mergeHourMinuteIntoDay(base, 29, -4, tz)
        val result = Calendar.getInstance(tz).apply { timeInMillis = merged }
        assertEquals(2, result.get(Calendar.DAY_OF_MONTH))
        assertEquals(23, result.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, result.get(Calendar.MINUTE))
    }
}
