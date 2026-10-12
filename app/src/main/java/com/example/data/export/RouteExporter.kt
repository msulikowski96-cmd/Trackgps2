package com.example.data.export

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.DaySessionEntity
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import com.example.data.model.TripEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object RouteExporter {

    private val isoDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun generateGpx(
        session: DaySessionEntity,
        points: List<LocationPointEntity>,
        places: List<PlaceEntity>
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"Dziennik Tras Android\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        sb.append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        sb.append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")

        sb.append("  <metadata>\n")
        sb.append("    <name>Trasa - ${escapeXml(session.formattedDate)}</name>\n")
        sb.append("    <time>${isoDateFormat.format(Date(session.startTime))}</time>\n")
        sb.append("  </metadata>\n")

        // Waypoints for places / POIs
        for (place in places) {
            sb.append("  <wpt lat=\"${place.latitude}\" lon=\"${place.longitude}\">\n")
            sb.append("    <name>${escapeXml(place.placeName)}</name>\n")
            if (!place.addressDetails.isNullOrBlank()) {
                sb.append("    <desc>${escapeXml(place.addressDetails)}</desc>\n")
            }
            sb.append("    <time>${isoDateFormat.format(Date(place.arrivalTimestamp))}</time>\n")
            sb.append("  </wpt>\n")
        }

        // Track & Track points
        sb.append("  <trk>\n")
        sb.append("    <name>${escapeXml(session.formattedDate)}</name>\n")
        sb.append("    <trkseg>\n")

        for (pt in points) {
            sb.append("      <trkpt lat=\"${pt.latitude}\" lon=\"${pt.longitude}\">\n")
            if (pt.altitude != null) {
                sb.append("        <ele>${String.format(Locale.US, "%.1f", pt.altitude)}</ele>\n")
            }
            sb.append("        <time>${isoDateFormat.format(Date(pt.timestamp))}</time>\n")
            if (pt.speed > 0) {
                sb.append("        <speed>${String.format(Locale.US, "%.2f", pt.speed)}</speed>\n")
            }
            sb.append("      </trkpt>\n")
        }

        sb.append("    </trkseg>\n")
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")

        return sb.toString()
    }

    fun generateKml(
        session: DaySessionEntity,
        points: List<LocationPointEntity>,
        places: List<PlaceEntity>
    ): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
        sb.append("  <Document>\n")
        sb.append("    <name>Trasa - ${escapeXml(session.formattedDate)}</name>\n")
        sb.append("    <description>Zarejestrowano przez Dziennik Tras</description>\n")

        // Placemarks for places
        for (place in places) {
            sb.append("    <Placemark>\n")
            sb.append("      <name>${escapeXml(place.placeName)}</name>\n")
            if (!place.addressDetails.isNullOrBlank()) {
                sb.append("      <description>${escapeXml(place.addressDetails)}</description>\n")
            }
            sb.append("      <Point>\n")
            sb.append("        <coordinates>${place.longitude},${place.latitude},0</coordinates>\n")
            sb.append("      </Point>\n")
            sb.append("    </Placemark>\n")
        }

        // Path LineString
        if (points.isNotEmpty()) {
            sb.append("    <Placemark>\n")
            sb.append("      <name>Ścieżka trasy</name>\n")
            sb.append("      <Style>\n")
            sb.append("        <LineStyle>\n")
            sb.append("          <color>ffeb6325</color>\n") // Blue (AABBGGRR)
            sb.append("          <width>5</width>\n")
            sb.append("        </LineStyle>\n")
            sb.append("      </Style>\n")
            sb.append("      <LineString>\n")
            sb.append("        <extrude>1</extrude>\n")
            sb.append("        <tessellate>1</tessellate>\n")
            sb.append("        <coordinates>\n")

            val coords = points.joinToString(" ") { pt ->
                "${pt.longitude},${pt.latitude},${pt.altitude ?: 0.0}"
            }
            sb.append("          $coords\n")
            sb.append("        </coordinates>\n")
            sb.append("      </LineString>\n")
            sb.append("    </Placemark>\n")
        }

        sb.append("  </Document>\n")
        sb.append("</kml>\n")
        return sb.toString()
    }

    fun generateSummaryText(
        session: DaySessionEntity,
        points: List<LocationPointEntity>,
        trips: List<TripEntity>,
        places: List<PlaceEntity>
    ): String {
        val durationMillis = if (session.endTime != null) {
            session.endTime - session.startTime
        } else {
            System.currentTimeMillis() - session.startTime
        }
        val hours = durationMillis / (1000 * 60 * 60)
        val minutes = (durationMillis / (1000 * 60)) % 60
        val durationFormatted = when {
            hours > 0 && minutes > 0 -> "$hours h $minutes min"
            hours > 0 -> "$hours h"
            else -> "$minutes min"
        }

        val maxSpeed = points.maxOfOrNull { it.speed * 3.6 } ?: 0.0
        val avgSpeed = if (durationMillis > 0) {
            (session.totalDistanceMeters / (durationMillis / 1000.0)) * 3.6
        } else 0.0

        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

        val sb = StringBuilder()
        sb.append("🗺️ *Dziennik Tras – ${session.formattedDate}*\n\n")
        sb.append("📏 Dystans: ${String.format(Locale.getDefault(), "%.2f km", session.totalDistanceMeters / 1000.0)}\n")
        if (session.startOdometerKm != null || session.endOdometerKm != null) {
            val startStr = session.startOdometerKm?.let { String.format(Locale.getDefault(), "%.1f km", it) } ?: "brak"
            val endStr = session.endOdometerKm?.let { String.format(Locale.getDefault(), "%.1f km", it) } ?: "brak"
            sb.append("🔢 Licznik: $startStr ➔ $endStr\n")
            session.odometerDistanceKm?.let {
                sb.append("🚙 Dystans z licznika: ${String.format(Locale.getDefault(), "%.1f km", it)}\n")
            }
        }
        sb.append("⏱️ Czas trwania: $durationFormatted\n")
        sb.append("⚡ Prędkość maks: ${String.format(Locale.getDefault(), "%.1f km/h", maxSpeed)}\n")
        sb.append("🚀 Średnia prędkość: ${String.format(Locale.getDefault(), "%.1f km/h", avgSpeed)}\n")
        sb.append("🚗 Liczba odcinków: ${trips.size}\n")
        sb.append("📍 Odwiedzone punkty: ${places.size}\n")

        if (places.isNotEmpty()) {
            sb.append("\n📌 *Odwiedzone miejsca:*\n")
            places.forEachIndexed { index, place ->
                val timeStr = timeFormat.format(Date(place.arrivalTimestamp))
                val desc = if (!place.addressDetails.isNullOrBlank()) " (${place.addressDetails})" else ""
                sb.append("${index + 1}. $timeStr – ${place.placeName}$desc\n")
            }
        }

        sb.append("\n_Zarejestrowano w aplikacji Dziennik Tras_ 🚀")
        return sb.toString()
    }

    fun shareExportFile(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String
    ) {
        val exportDir = File(context.cacheDir, "exports")
        if (!exportDir.exists()) {
            exportDir.mkdirs()
        }
        val file = File(exportDir, fileName)
        file.writeText(content, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(intent, "Udostępnij trasę ($fileName)")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    fun shareTextSummary(context: Context, summaryText: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, summaryText)
            putExtra(Intent.EXTRA_SUBJECT, "Raport trasy GPS")
        }
        val chooser = Intent.createChooser(intent, "Udostępnij raport trasy")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun escapeXml(input: String): String {
        return input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
