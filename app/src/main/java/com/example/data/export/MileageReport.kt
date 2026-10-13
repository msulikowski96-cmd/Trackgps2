package com.example.data.export

import com.example.data.model.DaySessionEntity
import java.util.Calendar
import java.util.Locale

/** Jeden wiersz raportu – jeden zapisany dzień (sesja). */
data class MileageRow(
    val dateString: String,
    val dayOfWeek: String,
    val odometerStartKm: Double?,
    val odometerEndKm: Double?,
    /** Przebieg z licznika pojazdu (koniec - początek); null, gdy brak obu odczytów. */
    val odometerKm: Double?,
    val gpsKm: Double,
    val placeCount: Int
) {
    /** Przebieg do rozliczenia: licznik, a gdy go brak – dystans zmierzony przez GPS. */
    val effectiveKm: Double get() = odometerKm ?: gpsKm
}

/** Raport przebiegu za jeden miesiąc kalendarzowy. */
data class MileageReport(
    /** Miesiąc w formacie `yyyy-MM`. */
    val yearMonth: String,
    val rows: List<MileageRow>
) {
    val daysCount: Int get() = rows.size
    val totalGpsKm: Double get() = rows.sumOf { it.gpsKm }
    /** Suma przebiegu z licznika tylko z dni, w których są oba odczyty. */
    val totalOdometerKm: Double get() = rows.sumOf { it.odometerKm ?: 0.0 }
    val daysWithOdometer: Int get() = rows.count { it.odometerKm != null }
    /** Łączny przebieg do rozliczenia (licznik, a tam gdzie go brak – GPS). */
    val totalEffectiveKm: Double get() = rows.sumOf { it.effectiveKm }
}

object MileageReportBuilder {

    private val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}""")

    private val POLISH_DAYS = arrayOf(
        "niedziela", "poniedziałek", "wtorek", "środa", "czwartek", "piątek", "sobota"
    )

    private val POLISH_MONTHS = arrayOf(
        "styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec",
        "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień"
    )

    /** Miesiąc (`yyyy-MM`) danej sesji albo null, gdy `dateString` ma nieoczekiwany format. */
    fun yearMonthOf(session: DaySessionEntity): String? =
        if (DATE_REGEX.containsMatchIn(session.dateString)) session.dateString.substring(0, 7) else null

    /** Miesiące, w których są zapisane dni – od najnowszego do najstarszego. */
    fun availableMonths(sessions: List<DaySessionEntity>): List<String> =
        sessions.mapNotNull { yearMonthOf(it) }.distinct().sortedDescending()

    fun build(sessions: List<DaySessionEntity>, yearMonth: String): MileageReport {
        val rows = sessions
            .filter { yearMonthOf(it) == yearMonth }
            .sortedWith(compareBy<DaySessionEntity> { it.dateString }.thenBy { it.startTime })
            .map { s ->
                MileageRow(
                    dateString = s.dateString.substring(0, 10),
                    dayOfWeek = dayOfWeekName(s.dateString),
                    odometerStartKm = s.startOdometerKm,
                    odometerEndKm = s.endOdometerKm,
                    odometerKm = s.odometerDistanceKm,
                    gpsKm = s.totalDistanceMeters / 1000.0,
                    placeCount = s.placeCount
                )
            }
        return MileageReport(yearMonth, rows)
    }

    /** Np. `2026-10` -> „październik 2026”. */
    fun monthLabel(yearMonth: String): String {
        val parts = yearMonth.split("-")
        val year = parts.getOrNull(0) ?: return yearMonth
        val month = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return yearMonth
        return "${POLISH_MONTHS[month - 1]} $year"
    }

    /** Dzień tygodnia dla `yyyy-MM-dd` (bez java.time – aplikacja ma minSdk 24). */
    fun dayOfWeekName(dateString: String): String {
        if (!DATE_REGEX.containsMatchIn(dateString)) return ""
        val year = dateString.substring(0, 4).toInt()
        val month = dateString.substring(5, 7).toInt()
        val day = dateString.substring(8, 10).toInt()
        if (month !in 1..12 || day !in 1..31) return ""
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day)
        }
        return POLISH_DAYS[cal.get(Calendar.DAY_OF_WEEK) - 1]
    }

    /** Liczba z przecinkiem dziesiętnym, tak jak oczekuje polski Excel. */
    fun formatKm(value: Double?): String =
        if (value == null) "" else String.format(Locale.US, "%.1f", value).replace('.', ',')

    /**
     * Raport jako CSV: separator `;`, przecinek dziesiętny, kodowanie UTF-8 z BOM (polskie znaki
     * w Excelu) i zakończenia linii CRLF. Kolumna „Cel wyjazdu” jest pusta do uzupełnienia.
     */
    fun toCsv(report: MileageReport): String {
        val sb = StringBuilder()
        sb.append('﻿')
        sb.append(line("Raport przebiegu", monthLabel(report.yearMonth)))
        sb.append(line())
        sb.append(
            line(
                "Data", "Dzień tygodnia", "Licznik początek [km]", "Licznik koniec [km]",
                "Przebieg z licznika [km]", "Dystans GPS [km]", "Liczba punktów", "Cel wyjazdu"
            )
        )
        for (r in report.rows) {
            sb.append(
                line(
                    r.dateString, r.dayOfWeek,
                    formatKm(r.odometerStartKm), formatKm(r.odometerEndKm),
                    formatKm(r.odometerKm), formatKm(r.gpsKm),
                    r.placeCount.toString(), ""
                )
            )
        }
        sb.append(
            line(
                "RAZEM", "${report.daysCount} dni", "", "",
                formatKm(report.totalOdometerKm), formatKm(report.totalGpsKm), "", ""
            )
        )
        return sb.toString()
    }

    fun fileName(yearMonth: String): String = "przebieg_$yearMonth.csv"

    private fun line(vararg fields: String): String =
        fields.joinToString(";") { csvField(it) } + "\r\n"

    private fun csvField(value: String): String =
        if (value.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value
}
