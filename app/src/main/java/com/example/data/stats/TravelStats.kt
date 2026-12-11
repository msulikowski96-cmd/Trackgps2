package com.example.data.stats

import com.example.data.model.DaySessionEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Okres statystyk. */
enum class StatsPeriod { WEEK, MONTH, YEAR }

/** Zakres dat okresu (włącznie) z czytelną nazwą. */
data class PeriodRange(val start: LocalDate, val end: LocalDate, val label: String) {
    fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)
}

/** Kilometry jednego słupka wykresu: dnia (tydzień, miesiąc) albo miesiąca (rok). */
data class DayKm(val date: LocalDate, val label: String, val km: Double)

/** Często odwiedzane miejsce. */
data class TopPlace(val name: String, val visits: Int, val totalMinutes: Long)

/** Najdłuższy przejazd w okresie. */
data class TripRecord(val date: LocalDate?, val km: Double, val millis: Long, val mode: String)

data class PeriodStats(
    val range: PeriodRange,
    val totalKm: Double,
    /** Kilometry w poprzednim okresie tej samej długości (do porównania). */
    val previousKm: Double,
    val activeDays: Int,
    val movingMillis: Long,
    val tripCount: Int,
    /** Słupki wykresu: dni (tydzień, miesiąc) albo miesiące (rok). */
    val days: List<DayKm>,
    /** Kilometry wg środka transportu (CAR, WALK, BICYCLE…), od największego. */
    val kmByMode: List<Pair<String, Double>>,
    val topPlaces: List<TopPlace>,
    /** Dystans, czas i liczba przejazdów wg środka transportu. */
    val modes: List<ModeShare> = emptyList(),
    /** Minuty w ruchu w każdej godzinie doby (0–23). */
    val hourlyMinutes: List<Int> = List(24) { 0 },
    /** Średnio km w poniedziałek … niedzielę (tylko dni, które już minęły). */
    val weekdayAvgKm: List<Double> = List(7) { 0.0 },
    /** Zwykła pora pierwszego i ostatniego ruchu dnia (minuty od północy). */
    val typicalStartMinute: Int? = null,
    val typicalEndMinute: Int? = null,
    val stopMillis: Long = 0,
    val placeVisits: Int = 0,
    val uniquePlaces: Int = 0,
    val maxSpeedKmh: Double = 0.0,
    val longestTrip: TripRecord? = null,
    /** Pieszo + rower. */
    val activeKm: Double = 0.0,
    val activeMillis: Long = 0,
    val period: StatsPeriod = StatsPeriod.WEEK,
) {
    /** Zmiana względem poprzedniego okresu w % (null, gdy poprzednio było 0 km). */
    val changePercent: Int?
        get() = if (previousKm < 0.05) null else (((totalKm - previousKm) / previousKm) * 100).toInt()

    val bestDay: DayKm? get() = days.filter { it.km > 0 }.maxByOrNull { it.km }

    val avgKmPerActiveDay: Double get() = if (activeDays == 0) 0.0 else totalKm / activeDays

    /**
     * Średnia prędkość z dystansu i czasu przejazdów: samochodem, gdy były takie przejazdy
     * (spacer nie zaniża średniej jazdy), w przeciwnym razie wszystkich.
     */
    val avgMovingKmh: Double
        get() {
            val car = modes.firstOrNull { it.mode == "CAR" }
            val km = car?.km ?: modes.sumOf { it.km }
            val ms = car?.millis ?: movingMillis
            return if (ms < 60_000) 0.0 else km / (ms / 3_600_000.0)
        }

    /** Godzina z największym ruchem (null, gdy brak przejazdów). */
    val busiestHour: Int? get() = hourlyMinutes.withIndex().filter { it.value > 0 }.maxByOrNull { it.value }?.index
}

/** Statystyki tygodnia, miesiąca i roku liczone z zapisanych dni, przejazdów i miejsc. */
object TravelStats {

    private val pl = Locale("pl", "PL")
    private val DAY_LABELS = listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd")
    private val MONTH_LABELS = listOf("Sty", "Lut", "Mar", "Kwi", "Maj", "Cze", "Lip", "Sie", "Wrz", "Paź", "Lis", "Gru")

    /** Zakres okresu: [offset] = 0 to bieżący tydzień/miesiąc/rok, -1 poprzedni itd. */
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
        StatsPeriod.YEAR -> {
            val start = today.withDayOfYear(1).plusYears(offset.toLong())
            val end = start.with(TemporalAdjusters.lastDayOfYear())
            PeriodRange(start, end, if (offset == 0) "Ten rok" else "${start.year}")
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
        zone: ZoneId = ZoneId.systemDefault(),
    ): PeriodStats {
        val range = range(period, today, offset)
        val previous = range(period, today, offset - 1)
        val inRange = sessionsIn(range, sessions)
        val ids = inRange.map { it.id }.toSet()
        val dateOf = inRange.associate { it.id to parseDate(it.dateString) }
        val periodTrips = trips.filter { it.sessionId in ids }
        val periodPlaces = places.filter { it.sessionId in ids }

        val kmByDate: Map<LocalDate, Double> = inRange.mapNotNull { s -> parseDate(s.dateString)?.let { it to s } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.sumOf { it.totalDistanceMeters } / 1000.0 }

        val bars = if (period == StatsPeriod.YEAR) {
            (1..12).map { m ->
                val first = range.start.withMonth(m)
                DayKm(first, MONTH_LABELS[m - 1], kmByDate.filterKeys { it.monthValue == m }.values.sum())
            }
        } else {
            generateSequence(range.start) { it.plusDays(1) }
                .takeWhile { !it.isAfter(range.end) }
                .map { d ->
                    val label = if (period == StatsPeriod.WEEK) DAY_LABELS[d.dayOfWeek.value - 1] else d.dayOfMonth.toString()
                    DayKm(d, label, kmByDate[d] ?: 0.0)
                }
                .toList()
        }

        val moving = periodTrips.filter { it.transportMode != "STATIONARY" }
        val modes = moving.groupBy { it.transportMode }
            .map { (mode, list) ->
                ModeShare(mode, list.sumOf { it.distanceMeters } / 1000.0, list.sumOf { (it.endTime - it.startTime).coerceAtLeast(0) }, list.size)
            }
            .filter { it.km >= 0.05 }
            .sortedByDescending { it.km }
        val kmByMode = modes.map { it.mode to it.km }

        val placeGroups = periodPlaces
            .filter { it.durationMinutes > 0 }
            .groupBy { it.placeName.trim().ifBlank { "Bez nazwy" } }
        val topPlaces = placeGroups
            .map { (name, list) -> TopPlace(name, list.size, list.sumOf { it.durationMinutes }) }
            .sortedWith(compareByDescending<TopPlace> { it.visits }.thenByDescending { it.totalMinutes })
            .take(5)

        // Zwykły początek i koniec dnia: z przejazdów, a dla dni bez nich z czasu nagrywania
        val tripsByDate = moving.groupBy { dateOf[it.sessionId] }
        val dayStarts = mutableListOf<Int>()
        val dayEnds = mutableListOf<Int>()
        inRange.filter { it.totalDistanceMeters > 50 }.groupBy { parseDate(it.dateString) }.forEach { (date, daySessions) ->
            val dayTrips = tripsByDate[date].orEmpty()
            val start = dayTrips.minOfOrNull { it.startTime } ?: daySessions.minOf { it.startTime }
            val end = dayTrips.maxOfOrNull { it.endTime } ?: daySessions.mapNotNull { it.endTime }.maxOrNull()
            dayStarts += minuteOfDay(start, zone)
            end?.let { dayEnds += minuteOfDay(it, zone) }
        }

        // Średnia dni tygodnia: od pierwszego zapisanego dnia (wcześniej aplikacji jeszcze nie było)
        val firstRecorded = sessions.mapNotNull { parseDate(it.dateString) }.minOrNull()
        val weekdayFrom = if (firstRecorded != null && firstRecorded.isAfter(range.start)) firstRecorded else range.start
        val pastDays = generateSequence(weekdayFrom) { it.plusDays(1) }
            .takeWhile { !it.isAfter(range.end) && !it.isAfter(today) }
            .toList()
        val weekdayAvg = (1..7).map { dow ->
            val days = pastDays.filter { it.dayOfWeek.value == dow }
            if (days.isEmpty()) 0.0 else days.sumOf { kmByDate[it] ?: 0.0 } / days.size
        }

        val longest = moving.maxByOrNull { it.distanceMeters }?.takeIf { it.distanceMeters > 0 }
        val active = moving.filter { it.transportMode == "WALK" || it.transportMode == "BICYCLE" }

        return PeriodStats(
            range = range,
            totalKm = kmByDate.values.sum(),
            previousKm = sessionsIn(previous, sessions).sumOf { it.totalDistanceMeters } / 1000.0,
            activeDays = kmByDate.count { it.value > 0.05 },
            movingMillis = moving.sumOf { (it.endTime - it.startTime).coerceAtLeast(0) },
            tripCount = moving.size,
            days = bars,
            kmByMode = kmByMode,
            topPlaces = topPlaces,
            modes = modes,
            hourlyMinutes = hourlyMinutes(moving, zone),
            weekdayAvgKm = weekdayAvg,
            typicalStartMinute = dayStarts.takeIf { it.isNotEmpty() }?.average()?.toInt(),
            typicalEndMinute = dayEnds.takeIf { it.isNotEmpty() }?.average()?.toInt(),
            stopMillis = placeGroups.values.flatten().sumOf { it.durationMinutes * 60_000 },
            placeVisits = placeGroups.values.sumOf { it.size },
            uniquePlaces = placeGroups.size,
            maxSpeedKmh = moving.map { it.maxSpeedKmh }.filter { it <= DayActivityCalculator.MAX_PLAUSIBLE_KMH }.maxOrNull() ?: 0.0,
            longestTrip = longest?.let { TripRecord(dateOf[it.sessionId], it.distanceMeters / 1000.0, it.endTime - it.startTime, it.transportMode) },
            activeKm = active.sumOf { it.distanceMeters } / 1000.0,
            activeMillis = active.sumOf { (it.endTime - it.startTime).coerceAtLeast(0) },
            period = period,
        )
    }

    /** Minuty w ruchu w każdej godzinie doby; przejazd przez kilka godzin dzielimy między nie. */
    fun hourlyMinutes(trips: List<TripEntity>, zone: ZoneId = ZoneId.systemDefault()): List<Int> {
        val millis = LongArray(24)
        trips.forEach { t ->
            var cursor = t.startTime
            val end = minOf(t.endTime, t.startTime + 24 * 3_600_000L)
            while (cursor < end) {
                val zdt = Instant.ofEpochMilli(cursor).atZone(zone)
                val nextHour = zdt.truncatedTo(ChronoUnit.HOURS).plusHours(1).toInstant().toEpochMilli()
                val sliceEnd = minOf(end, nextHour)
                millis[zdt.hour] += sliceEnd - cursor
                cursor = sliceEnd
            }
        }
        return millis.map { (it / 60_000).toInt() }
    }

    internal fun minuteOfDay(millis: Long, zone: ZoneId): Int =
        Instant.ofEpochMilli(millis).atZone(zone).let { it.hour * 60 + it.minute }

    private fun monthShort(d: LocalDate) = d.month.getDisplayName(TextStyle.SHORT, pl).trimEnd('.')

    internal fun parseDate(s: String): LocalDate? = try {
        LocalDate.parse(s)
    } catch (_: Exception) {
        null
    }
}

/** Rekordy ze wszystkich zapisanych dni. */
data class TravelRecords(
    val totalKm: Double,
    val activeDays: Int,
    val tripCount: Int,
    val firstDay: LocalDate?,
    val longestDay: DayKm?,
    val longestTrip: TripRecord?,
    val topSpeedKmh: Double,
    val topSpeedDate: LocalDate?,
    /** Najdłuższa seria kolejnych dni z jazdą i jej ostatni dzień. */
    val longestStreak: Int,
    val longestStreakEnd: LocalDate?,
    /** Bieżąca seria: kolejne dni z jazdą kończące się dziś albo wczoraj. */
    val currentStreak: Int,
    val favouritePlace: TopPlace?,
)

object TravelRecordsCalculator {

    fun compute(
        sessions: List<DaySessionEntity>,
        trips: List<TripEntity>,
        places: List<PlaceEntity>,
        today: LocalDate,
    ): TravelRecords {
        val dateOf = sessions.associate { it.id to TravelStats.parseDate(it.dateString) }
        val kmByDate = sessions.mapNotNull { s -> TravelStats.parseDate(s.dateString)?.let { it to s.totalDistanceMeters / 1000.0 } }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.sum() }
        val activeDates = kmByDate.filterValues { it > 0.05 }.keys.sorted()

        var longest = 0
        var longestEnd: LocalDate? = null
        var run = 0
        var prev: LocalDate? = null
        activeDates.forEach { d ->
            run = if (prev != null && prev!!.plusDays(1) == d) run + 1 else 1
            if (run >= longest) {
                longest = run
                longestEnd = d
            }
            prev = d
        }
        val activeSet = activeDates.toSet()
        var current = 0
        var cursor = if (today in activeSet) today else today.minusDays(1)
        while (cursor in activeSet) {
            current++
            cursor = cursor.minusDays(1)
        }

        val moving = trips.filter { it.transportMode != "STATIONARY" }
        val longestTrip = moving.maxByOrNull { it.distanceMeters }?.takeIf { it.distanceMeters > 0 }
        val fastest = moving.filter { it.maxSpeedKmh <= DayActivityCalculator.MAX_PLAUSIBLE_KMH }.maxByOrNull { it.maxSpeedKmh }
        val favourite = places.filter { it.durationMinutes > 0 }
            .groupBy { it.placeName.trim().ifBlank { "Bez nazwy" } }
            .map { (name, list) -> TopPlace(name, list.size, list.sumOf { it.durationMinutes }) }
            .sortedWith(compareByDescending<TopPlace> { it.visits }.thenByDescending { it.totalMinutes })
            .firstOrNull()

        return TravelRecords(
            totalKm = kmByDate.values.sum(),
            activeDays = activeDates.size,
            tripCount = moving.size,
            firstDay = kmByDate.keys.minOrNull(),
            longestDay = kmByDate.maxByOrNull { it.value }?.takeIf { it.value > 0.05 }?.let { DayKm(it.key, "", it.value) },
            longestTrip = longestTrip?.let {
                TripRecord(dateOf[it.sessionId], it.distanceMeters / 1000.0, it.endTime - it.startTime, it.transportMode)
            },
            topSpeedKmh = fastest?.maxSpeedKmh ?: 0.0,
            topSpeedDate = fastest?.let { dateOf[it.sessionId] },
            longestStreak = longest,
            longestStreakEnd = longestEnd,
            currentStreak = current,
            favouritePlace = favourite,
        )
    }
}
