package com.example.androidauto

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CarCrash
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.safety.ActiveCameraAlert
import com.example.data.safety.AlertLevel
import com.example.ui.theme.AppColors
import com.example.ui.theme.Navy850
import com.example.ui.theme.Navy900
import com.example.ui.theme.HazardColors
import com.example.ui.theme.Red600
import com.example.ui.theme.Orange600
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pulpit na mapie w samochodzie: ciemny panel z prędkością, dystansem, czasem i postępem trasy
 * (odpowiednik głównej karty z telefonu) oraz karta ostrzeżenia drogowego nad nim.
 */
class AutoDashboardPainter(private val context: Context) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)

    private data class Metric(val label: String, val value: String, val unit: String? = null, val progress: Float? = null)

    /** Rysuje pulpit przy dolnej krawędzi [area] i zwraca zajęty obszar. */
    fun draw(canvas: Canvas, area: RectF, snap: AutoCarSnapshot, scale: Float, dark: Boolean): RectF {
        val colors = AutoDesign.colors(dark)
        val margin = 10f * scale
        val height = 72f * scale
        val panel = RectF(
            area.left + margin,
            area.bottom - margin - height,
            min(area.right - margin, area.left + margin + MAX_WIDTH * scale),
            area.bottom - margin
        )
        if (panel.width() < 90f * scale) return RectF(panel.left, area.bottom, panel.left, area.bottom)

        drawPanel(canvas, panel, colors, scale)
        drawSpeed(canvas, panel, snap, colors, scale)

        val contentLeft = panel.left + SPEED_WIDTH * scale
        if (snap.live.isTrackingActive) {
            drawMetrics(canvas, RectF(contentLeft, panel.top, panel.right, panel.bottom), snap, colors, scale)
        } else {
            drawIdle(canvas, RectF(contentLeft, panel.top, panel.right, panel.bottom), colors, scale)
        }

        val limit = speedLimit(snap)
        val alert = snap.activeCameraAlert
        val incident = snap.incidentAhead
        if (alert == null && incident == null) {
            if (limit != null) drawLimit(canvas, panel, panel.top, area, limit, scale)
            return panel
        }
        val alertCard = RectF(panel.left, panel.top - 8f * scale - 60f * scale, panel.right, panel.top - 8f * scale)
        if (alertCard.top < area.top) return panel
        if (alert != null) drawAlert(canvas, alertCard, alert, colors, scale) else if (incident != null) drawIncident(canvas, alertCard, incident, colors, scale)
        // Przy fotoradarze limit jest już na znaku w ostrzeżeniu
        if (limit != null && alert?.hazard?.isSpeedCamera != true) drawLimit(canvas, panel, alertCard.top, area, limit, scale)
        return RectF(panel.left, alertCard.top, panel.right, panel.bottom)
    }

    private fun speedLimit(snap: AutoCarSnapshot): Int? =
        if (!snap.live.isTrackingActive) null else snap.trafficEta?.path?.speedLimitAt(snap.live.currentLatitude, snap.live.currentLongitude)

    /** Znak ograniczenia prędkości nad licznikiem. */
    private fun drawLimit(canvas: Canvas, panel: RectF, bottom: Float, area: RectF, limit: Int, scale: Float) {
        val r = 24f * scale
        val x = panel.left + r + 4f * scale
        val y = bottom - r - 8f * scale
        if (y - r < area.top) return
        fill.color = android.graphics.Color.WHITE
        canvas.drawCircle(x, y, r + 2f * scale, fill)
        line.color = HazardColors.speedCamera.toArgb()
        line.strokeWidth = 6f * scale
        canvas.drawCircle(x, y, r - 3f * scale, line)
        numbers((if (limit > 99) 17f else 21f) * scale, Navy900.toArgb(), Paint.Align.CENTER)
        canvas.drawText(limit.toString(), x, y - (text.ascent() + text.descent()) / 2f, text)
    }

    private fun drawPanel(canvas: Canvas, rect: RectF, colors: AppColors, scale: Float) {
        val r = 18f * scale
        fill.color = Navy900.copy(alpha = 0.18f).toArgb()
        canvas.drawRoundRect(RectF(rect.left, rect.top + 3f * scale, rect.right, rect.bottom + 3f * scale), r, r, fill)
        fill.color = colors.hero.toArgb()
        canvas.drawRoundRect(rect, r, r, fill)
        line.color = colors.heroLine.toArgb()
        line.strokeWidth = 1f * scale
        canvas.drawRoundRect(rect, r, r, line)
    }

    private fun drawSpeed(canvas: Canvas, panel: RectF, snap: AutoCarSnapshot, colors: AppColors, scale: Float) {
        val alert = snap.activeCameraAlert
        val tooFast = (alert != null && alert.hazard.isSpeedCamera && alert.isSpeeding) ||
            com.example.data.traffic.RoadPath.isTooFast(snap.live.currentSpeedKmh, speedLimit(snap))
        val cx = panel.left + SPEED_WIDTH * scale / 2f
        numbers(44f * scale, (if (tooFast) colors.heroDanger else colors.heroContent).toArgb(), Paint.Align.CENTER)
        canvas.drawText(snap.live.currentSpeedKmh.roundToInt().toString(), cx, panel.top + 43f * scale, text)
        label(12f * scale, colors.heroContentMuted.toArgb(), Paint.Align.CENTER)
        canvas.drawText("km/h", cx, panel.bottom - 11f * scale, text)
    }

    private fun drawMetrics(canvas: Canvas, rect: RectF, snap: AutoCarSnapshot, colors: AppColors, scale: Float) {
        val paused = snap.live.isPaused
        val metrics = buildList {
            add(Metric("Dystans", String.format(Locale.getDefault(), "%.1f", snap.live.totalDistanceMeters / 1000.0), "km"))
            add(Metric(if (paused) "Pauza" else "W trasie", formatClock(snap.live.trackingDurationMillis)))
            routeProgress(snap)?.let { (done, total) ->
                add(Metric("Punkty", "$done/$total", progress = if (total == 0) 0f else done / total.toFloat()))
            }
            // Sama jazda przez pozostałe punkty, z ruchem na żywo
            snap.trafficEta?.minutesToEnd()?.let { add(Metric("Do końca", formatClock(it * 60_000L), "h")) }
        }
        val count = min(metrics.size, (rect.width() / (MIN_COLUMN * scale)).toInt())
        if (count <= 0) return
        val columnWidth = rect.width() / count
        metrics.take(count).forEachIndexed { i, metric ->
            val left = rect.left + i * columnWidth
            fill.color = colors.heroLine.toArgb()
            canvas.drawRect(left, rect.top + 14f * scale, left + scale, rect.bottom - 14f * scale, fill)

            var x = left + 14f * scale
            val labelY = rect.top + 25f * scale
            val isStatus = i == 1
            val statusColor = if (paused) colors.heroWarning else colors.heroAccent
            if (isStatus) {
                fill.color = statusColor.toArgb()
                canvas.drawCircle(x + 4f * scale, labelY - 4f * scale, 4f * scale, fill)
                x += 13f * scale
            }
            label(11f * scale, (if (isStatus) statusColor else colors.heroContentMuted).toArgb())
            canvas.drawText(metric.label, x, labelY, text)

            numbers(26f * scale, colors.heroContent.toArgb())
            val valueX = left + 14f * scale
            val valueY = rect.top + (if (metric.progress != null) 50f else 53f) * scale
            canvas.drawText(metric.value, valueX, valueY, text)
            if (metric.unit != null) {
                val valueWidth = text.measureText(metric.value)
                label(12f * scale, colors.heroContentMuted.toArgb())
                canvas.drawText(metric.unit, valueX + valueWidth + 4f * scale, valueY, text)
            }
            metric.progress?.let { p ->
                val bar = RectF(valueX, rect.bottom - 15f * scale, left + columnWidth - 16f * scale, rect.bottom - 11f * scale)
                fill.color = colors.heroLine.toArgb()
                canvas.drawRoundRect(bar, bar.height(), bar.height(), fill)
                if (p > 0f) {
                    fill.color = colors.heroSuccess.toArgb()
                    canvas.drawRoundRect(RectF(bar.left, bar.top, bar.left + bar.width() * p, bar.bottom), bar.height(), bar.height(), fill)
                }
            }
        }
    }

    private fun drawIdle(canvas: Canvas, rect: RectF, colors: AppColors, scale: Float) {
        if (rect.width() < 120f * scale) return
        fill.color = colors.heroLine.toArgb()
        canvas.drawRect(rect.left, rect.top + 14f * scale, rect.left + scale, rect.bottom - 14f * scale, fill)
        val x = rect.left + 14f * scale
        val width = rect.right - 14f * scale - x
        label(16f * scale, colors.heroContent.toArgb())
        canvas.drawText(ellipsize("Dzień nie rozpoczęty", width), x, rect.top + 33f * scale, text)
        label(12.5f * scale, colors.heroContentMuted.toArgb())
        canvas.drawText(ellipsize("Naciśnij Start, aby zapisywać trasę", width), x, rect.top + 53f * scale, text)
    }

    private fun drawAlert(canvas: Canvas, rect: RectF, alert: ActiveCameraAlert, colors: AppColors, scale: Float) {
        val hazard = alert.hazard
        val hint = when {
            hazard.isSpeedCamera && alert.isSpeeding -> "Zwolnij do ${alert.speedLimit} km/h"
            hazard.isSpeedCamera -> "Limit ${alert.speedLimit} km/h"
            else -> hazard.description
        }
        val background = when (alert.alertLevel) {
            AlertLevel.CRITICAL -> Red600
            AlertLevel.WARNING -> Orange600
            AlertLevel.INFO -> Navy850
        }
        // Znak: ograniczenie prędkości albo ikona zdarzenia
        val signR = 21f * scale
        val signX = drawWarning(canvas, rect, background, hazard.displayLabel, hint, formatDistance(alert.distanceMeters), colors, scale)
        if (hazard.isSpeedCamera) {
            line.color = HazardColors.speedCamera.toArgb()
            line.strokeWidth = 5f * scale
            canvas.drawCircle(signX, rect.centerY(), signR - 4f * scale, line)
            numbers(18f * scale, Navy900.toArgb(), Paint.Align.CENTER)
            canvas.drawText(alert.speedLimit.toString(), signX, rect.centerY() - (text.ascent() + text.descent()) / 2f, text)
        } else {
            fill.color = HazardColors.forType(hazard.type).toArgb()
            AutoDesign.drawIcon(canvas, hazardIcon(hazard.type), signX, rect.centerY(), 26f * scale, fill)
        }
    }

    private fun drawIncident(canvas: Canvas, rect: RectF, ahead: com.example.data.traffic.IncidentAhead, colors: AppColors, scale: Float) {
        val kind = ahead.incident.kind
        val distance = if (ahead.meters < 25) "teraz" else formatDistance(ahead.meters)
        val signX = drawWarning(canvas, rect, if (kind.major) Red600 else Navy850, kind.label, ahead.incident.details, distance, colors, scale)
        fill.color = HazardColors.forIncident(kind).toArgb()
        AutoDesign.drawIcon(canvas, com.example.ui.components.incidentIcon(kind), signX, rect.centerY(), 26f * scale, fill)
    }

    /** Tło, białe kółko na znak, dwa wiersze i odległość; zwraca środek kółka. */
    private fun drawWarning(
        canvas: Canvas, rect: RectF, background: androidx.compose.ui.graphics.Color, title: String, hint: String, distance: String,
        colors: AppColors, scale: Float
    ): Float {
        val r = 16f * scale
        fill.color = background.toArgb()
        canvas.drawRoundRect(rect, r, r, fill)
        val signR = 21f * scale
        val signX = rect.left + 12f * scale + signR
        fill.color = android.graphics.Color.WHITE
        canvas.drawCircle(signX, rect.centerY(), signR, fill)

        // Odległość po prawej
        val white = android.graphics.Color.WHITE
        numbers(26f * scale, white, Paint.Align.RIGHT)
        canvas.drawText(distance, rect.right - 16f * scale, rect.centerY() - (text.ascent() + text.descent()) / 2f, text)
        val distanceWidth = text.measureText(distance)

        val x = signX + signR + 12f * scale
        val width = rect.right - 16f * scale - distanceWidth - 10f * scale - x
        if (width < 40f * scale) return signX
        label(15f * scale, white)
        canvas.drawText(ellipsize(title, width), x, rect.centerY() - 3f * scale, text)
        label(12f * scale, colors.heroContent.copy(alpha = 0.88f).toArgb())
        canvas.drawText(ellipsize(hint, width), x, rect.centerY() + 16f * scale, text)
        return signX
    }

    private fun numbers(size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT) {
        text.typeface = AutoDesign.numbers(context)
        style(size, color, align)
    }

    private fun label(size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT) {
        text.typeface = AutoDesign.text(context)
        style(size, color, align)
    }

    private fun style(size: Float, color: Int, align: Paint.Align) {
        text.textSize = size
        text.color = color
        text.textAlign = align
    }

    private fun ellipsize(value: String, width: Float): String =
        TextUtils.ellipsize(value, text, width.coerceAtLeast(0f), TextUtils.TruncateAt.END).toString()

    companion object {
        private const val MAX_WIDTH = 540f
        private const val SPEED_WIDTH = 100f
        private const val MIN_COLUMN = 108f

        /** Zaliczone / wszystkie punkty trasy na dziś albo null, gdy trasy nie wybrano. */
        fun routeProgress(snap: AutoCarSnapshot): Pair<Int, Int>? {
            val groupId = snap.plan.activeGroupId ?: return null
            val ids = snap.allStops.filter { it.groupId == groupId }.map { it.id }.toSet()
            if (ids.isEmpty()) return null
            return snap.todayVisits.count { !it.missed && it.stopId in ids } to ids.size
        }

        fun formatClock(millis: Long): String {
            val minutes = (millis / 60_000L).coerceAtLeast(0L)
            return String.format(Locale.US, "%d:%02d", minutes / 60, minutes % 60)
        }

        /** Odległość zaokrąglona do 10 m, żeby napis nie migał podczas jazdy. */
        fun formatDistance(meters: Double): String =
            if (meters < 1000.0) "${(meters / 10.0).roundToInt() * 10} m"
            else String.format(Locale.getDefault(), "%.1f km", meters / 1000.0)

        fun hazardIcon(type: String): ImageVector = when (type) {
            "POLICE_CHECK", "POLICE" -> Icons.Default.LocalPolice
            "ACCIDENT" -> Icons.Default.CarCrash
            "TRAFFIC_JAM" -> Icons.Default.Traffic
            else -> Icons.Default.ReportProblem
        }
    }
}
