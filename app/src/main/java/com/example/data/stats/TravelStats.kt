package com.example.data.stats

import com.example.data.model.DaySessionEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Okres statystyk. */
enum class StatsPeriod { WEEK, MONTH }

/** Zakres dat okresu (włącznie) z czytelną nazwą. */
data class PeriodRange(val start: LocalDate, val end: LocalDate, val label: String) {
    fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)
}

/** Kilometry jednego dnia (słupek wykresu). */
data class DayKm(val date: LocalDate, val label: String, val km: Double)

/** Często odwiedzane miejsce. */
data class TopPlace(val name: String, val visits: Int, val totalMinutes: Long)

data class PeriodStats(
    val range: PeriodRange,
    val totalKm: Double,
    /** Kilometry w poprzednim okresie tej samej długości (do porównania). */
    val previousKm: Double,
    val activeDays: Int,
    val movingMillis: Long,
    val tripCount: Int,
    val days: List<DayKm>,
    /** Kilometry wg środka transportu (CAR, WALK, BICYCLE…), od największego. */
    val kmByMode: List<Pair<String, Double>>,
    val topPlaces: List<TopPlace>,
) {
    /** Zmiana względem poprzedniego okresu w % (null, gdy poprzednio było 0 km). */
    val changePercent: Int?
        get() = if (previousKm < 0.05) null else (((totalKm - previousKm) / previousKm) * 100).toInt()

    val bestDay: DayKm? get() = days.filter { it.km > 0 }.maxByOrNull { it.km }
}

/** Statystyki tygodnia i miesiąca liczone z zapisanych dni, przejazdów i miejsc. */
object TravelStats {

    private val pl = Locale("pl", "PL")
    private val DAY_LABELS = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")

    /** Zakres okresu: [offset] = 0 to bieżący tydzień/miesiąc, -1 poprzedni itd. */
    fun range(period: StatsPeriod, today: LocalDate, offset: Int = 0): PeriodRange = when (period) {
        StatsPeriod.WEEK -> {
            val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(offset.toLong())
            val end = start.plusDays(6)
            val label = when (offset) {
                0 -> "Ten tydzień"
                -1 -> "Poprzedni tydzień"
                else -> "${start.dayOfMonth} ${monthShort(start)} – ${end.dayOfMonth} ${monthShort(end)}"
            }
            PeriodRange(start, end, label)
        }
        StatsPeriod.MONTH -> {
            val start = today.withDayOfMonth(1).plusMonths(offset.toLong())
            val end = start.with(TemporalAdjusters.lastDayOfMonth())
            val name = start.month.getDisplayName(TextStyle.FULL_STANDALONE, pl).replaceFirstChar { it.uppercase(pl) }
            PeriodRange(start, end, if (start.year == today.year) name else "$name ${start.year}")
        }
    }

    /** Dni z danego okresu (do pobrania ich przejazdów i miejsc). */
    fun sessionsIn(range: PeriodRange, sessions: List<DaySessionEntity>): List<DaySessionEntity> =
        sessions.filter { s -> parseDate(s.dateString)?.let { range.contains(it) } == true }

    fun compute(
        period: StatsPeriod,
        today: LocalDate,
        offset: Int,
        sessions: List<DaySessionEntity>,
        trips: List<TripEntity>,
        places: List<PlaceEntity>,
    ): PeriodStats {
        val range = range(period, today, offset)
        val previous = range(period, today, offset - 1)
        val inRange = sessionsIn(range, sessions)
        val ids = inRange.map { it.id }.toSet()
        val periodTrips = trips.filter { it.sessionId in ids }
        val periodPlaces = places.filter { it.sessionId in ids }

        val kmByDate = inRange.groupBy { parseDate(it.dateString) }
            .mapValues { (_, list) -> list.sumOf { it.totalDistanceMeters } / 1000.0 }
        val days = generateSequence(range.start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(range.end) }
            .map { d ->
                val label = if (period == StatsPeriod.WEEK) {
                    DAY_LABELS[d.dayOfWeek.value - 1]
                } else {
                    d.dayOfMonth.toString()
                }
                DayKm(d, label, kmByDate[d] ?: 0.0)
            }
            .toList()

        val moving = periodTrips.filter { it.transportMode != "STATIONARY" }
        val kmByMode = moving.groupBy { it.transportMode }
            .mapValues { (_, list) -> list.sumOf { it.distanceMeters } / 1000.0 }
            .filterValues { it >= 0.05 }
            .toList()
            .sortedByDescending { it.second }

        val topPlaces = periodPlaces
            .groupBy { it.placeName.trim().ifBlank { "Bez nazwy" } }
            .map { (name, list) -> TopPlace(name, list.size, list.sumOf { it.durationMinutes }) }
            .sortedWith(compareByDescending<TopPlace> { it.visits }.thenByDescending { it.totalMinutes })
            .take(3)

        return PeriodStats(
            range = range,
            totalKm = days.sumOf { it.km },
            previousKm = sessionsIn(previous, sessions).sumOf { it.totalDistanceMeters } / 1000.0,
            activeDays = days.count { it.km > 0.05 },
            movingMillis = moving.sumOf { (it.endTime - it.startTime).coerceAtLeast(0) },
            tripCount = moving.size,
            days = days,
            kmByMode = kmByMode,
            topPlaces = topPlaces,
        )
    }

    private fun monthShort(d: LocalDate) = d.month.getDisplayName(TextStyle.SHORT, pl).trimEnd('.')

    private fun parseDate(s: String): LocalDate? = try {
        LocalDate.parse(s)
    } catch (_: Exception) {
        null
    }
}
