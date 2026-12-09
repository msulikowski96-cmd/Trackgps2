package com.example.data.routes

import java.util.Locale

/** Jeden wiersz bazy adresów po odczytaniu tekstu lub pliku CSV. */
data class ImportedStop(
    val name: String,
    val address: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Nazwa trasy z pliku (kolumna „Trasa”/„Grupa” albo nagłówek sekcji „Trasa 2:”). */
    val group: String? = null,
    val note: String? = null
)

/**
 * Odczyt bazy adresów wklejonej jako tekst albo zapisanej w pliku CSV/TXT (np. z Excela „Zapisz jako CSV”).
 *
 * Obsługiwane postacie:
 * - CSV z nagłówkiem (separator `;`, tabulator albo `,`): kolumny Nazwa, Adres (lub Ulica + Kod + Miasto),
 *   Trasa/Grupa, Lat/Lon (szerokość/długość), Uwagi – w dowolnej kolejności;
 * - zwykła lista: „Nazwa; adres”, „Nazwa – adres”, sam adres albo same współrzędne „52.23, 21.01”;
 * - sekcje tras w tekście: wiersz „Trasa 2:” (albo „# Trasa 2”, „[Trasa 2]”) przypisuje kolejne adresy do tej trasy.
 */
object AddressImport {

    private val NAME_KEYS = listOf("nazwa", "name", "klient", "firma", "odbiorca", "punkt", "sklep")
    private val ADDRESS_KEYS = listOf("adres", "address", "adres pełny", "lokalizacja")
    private val STREET_KEYS = listOf("ulica", "street", "ul", "ul.")
    private val HOUSE_KEYS = listOf("nr", "numer", "nr domu", "number")
    private val POSTCODE_KEYS = listOf("kod", "kod pocztowy", "postcode", "zip")
    private val CITY_KEYS = listOf("miasto", "miejscowość", "miejscowosc", "city", "town")
    private val GROUP_KEYS = listOf("trasa", "grupa", "group", "route", "rejon", "dzień", "dzien")
    private val LAT_KEYS = listOf("lat", "latitude", "szerokość", "szerokosc", "szer", "y")
    private val LON_KEYS = listOf("lon", "lng", "long", "longitude", "długość", "dlugosc", "dł", "dl", "x")
    private val NOTE_KEYS = listOf("uwagi", "notatka", "note", "notes", "opis", "komentarz", "telefon", "tel")

    private val NUMBERING = Regex("^\\s*(\\d+[.)]\\s+|[-•*]\\s+)")
    private val COORDS = Regex("^\\s*(-?\\d{1,2}(?:[.,]\\d+)?)\\s*(?:[;\\s]|,\\s)\\s*(-?\\d{1,3}(?:[.,]\\d+)?)\\s*$")
    private val SECTION = Regex("^(?:#+\\s*|\\[)?\\s*((?:trasa|grupa|rejon|route)\\b[^,;\\t]*?)\\s*[\\]:]?\\s*$", RegexOption.IGNORE_CASE)

    fun parse(text: String): List<ImportedStop> {
        val lines = text.replace("﻿", "").lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()

        val delimiter = detectDelimiter(lines.first())
        if (delimiter != null) {
            val header = splitCsv(lines.first(), delimiter).map { normalizeKey(it) }
            if (looksLikeHeader(header)) return parseTable(header, lines.drop(1), delimiter)
        }
        return parseList(lines)
    }

    /** Współrzędne zapisane jako tekst „52.2297, 21.0122” (także z przecinkiem dziesiętnym i średnikiem). */
    fun parseCoordinates(text: String): Pair<Double, Double>? {
        val m = COORDS.matchEntire(text.trim()) ?: return null
        val lat = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].replace(',', '.').toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        // Same liczby całkowite (np. „12 5”) to raczej numer domu, nie współrzędne
        if (!m.groupValues[1].contains('.') && !m.groupValues[1].contains(',')) return null
        return lat to lon
    }

    private fun detectDelimiter(line: String): Char? = when {
        line.contains('\t') -> '\t'
        line.contains(';') -> ';'
        line.contains(',') -> ','
        else -> null
    }

    private fun normalizeKey(raw: String): String =
        raw.trim().trim('"').lowercase(Locale.ROOT).removeSuffix(":").trim()

    private fun looksLikeHeader(header: List<String>): Boolean {
        val known = NAME_KEYS + ADDRESS_KEYS + STREET_KEYS + CITY_KEYS + GROUP_KEYS + LAT_KEYS + LON_KEYS
        val hasAddressLike = header.any { it in ADDRESS_KEYS || it in STREET_KEYS || it in CITY_KEYS } ||
            (header.any { it in LAT_KEYS } && header.any { it in LON_KEYS })
        return hasAddressLike && header.count { it in known } >= 1
    }

    private fun parseTable(header: List<String>, rows: List<String>, delimiter: Char): List<ImportedStop> {
        fun col(keys: List<String>): Int = header.indexOfFirst { it in keys }
        val iName = col(NAME_KEYS)
        val iAddress = col(ADDRESS_KEYS)
        val iStreet = col(STREET_KEYS)
        val iHouse = col(HOUSE_KEYS)
        val iPost = col(POSTCODE_KEYS)
        val iCity = col(CITY_KEYS)
        val iGroup = col(GROUP_KEYS)
        val iLat = col(LAT_KEYS)
        val iLon = col(LON_KEYS)
        val iNote = col(NOTE_KEYS)

        return rows.mapIndexedNotNull { index, row ->
            val cells = splitCsv(row, delimiter)
            fun cell(i: Int): String = if (i in cells.indices) cells[i].trim() else ""

            val address = cell(iAddress).ifBlank {
                val street = listOf(cell(iStreet), cell(iHouse)).filter { it.isNotBlank() }.joinToString(" ")
                val town = listOf(cell(iPost), cell(iCity)).filter { it.isNotBlank() }.joinToString(" ")
                listOf(street, town).filter { it.isNotBlank() }.joinToString(", ")
            }
            val lat = cell(iLat).replace(',', '.').toDoubleOrNull()?.takeIf { it in -90.0..90.0 }
            val lon = cell(iLon).replace(',', '.').toDoubleOrNull()?.takeIf { it in -180.0..180.0 }
            val hasCoords = lat != null && lon != null
            if (address.isBlank() && !hasCoords) return@mapIndexedNotNull null

            val name = cell(iName).ifBlank { shortName(address, index) }
            ImportedStop(
                name = name,
                address = address.ifBlank { String.format(Locale.US, "%.5f, %.5f", lat, lon) },
                latitude = if (hasCoords) lat else null,
                longitude = if (hasCoords) lon else null,
                group = cell(iGroup).ifBlank { null },
                note = cell(iNote).ifBlank { null }
            )
        }
    }

    private fun parseList(lines: List<String>): List<ImportedStop> {
        val result = mutableListOf<ImportedStop>()
        var currentGroup: String? = null
        for (raw in lines) {
            val line = raw.trim()
            if (line.startsWith("//")) continue

            val section = SECTION.matchEntire(line)
            if (section != null) {
                currentGroup = section.groupValues[1].trim().replaceFirstChar { it.titlecase(Locale.getDefault()) }
                continue
            }
            if (line.startsWith("#")) continue

            val clean = line.replaceFirst(NUMBERING, "").trim()
            if (clean.isBlank()) continue
            val index = result.size

            parseCoordinates(clean)?.let { (lat, lon) ->
                result += ImportedStop("Punkt ${index + 1}", clean, lat, lon, currentGroup)
                continue
            }

            val parts = splitNameAndAddress(clean)
            if (parts != null) {
                val (name, rest) = parts
                val coords = parseCoordinates(rest)
                result += if (coords != null) {
                    ImportedStop(name, rest, coords.first, coords.second, currentGroup)
                } else {
                    ImportedStop(name, rest, group = currentGroup)
                }
            } else {
                result += ImportedStop(shortName(clean, index), clean, group = currentGroup)
            }
        }
        return result
    }

    /** „Nazwa; adres”, „Nazwa | adres”, „Nazwa<TAB>adres”, „Nazwa – adres”, „Nazwa: adres”. */
    private fun splitNameAndAddress(line: String): Pair<String, String>? {
        for (sep in listOf("\t", ";", "|", " – ", " — ", " - ", ": ")) {
            val idx = line.indexOf(sep)
            if (idx <= 0) continue
            val name = line.substring(0, idx).trim()
            val rest = line.substring(idx + sep.length).trim().trim(';', '\t', '|').trim()
            // „ul. Długa 5 - 7” to nie jest nazwa + adres
            if (name.isBlank() || rest.isBlank() || rest.first().isDigit() && sep == " - ") continue
            return name to rest.replace('\t', ' ').replace(';', ',')
        }
        return null
    }

    private fun shortName(address: String, index: Int): String {
        val first = address.substringBefore(',').trim()
        return first.ifBlank { "Punkt ${index + 1}" }
    }

    /** Podział wiersza CSV z obsługą pól w cudzysłowach (np. "Kowalski, Jan"). */
    internal fun splitCsv(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { sb.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == delimiter && !quoted -> { out += sb.toString(); sb.clear() }
                else -> sb.append(c)
            }
            i++
        }
        out += sb.toString()
        return out
    }
}
