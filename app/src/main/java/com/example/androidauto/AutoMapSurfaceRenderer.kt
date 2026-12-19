package com.example.androidauto

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import android.view.Surface
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.compose.ui.graphics.Color as ComposeColor
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.location.MapProvider
import com.example.data.location.ReverseGeocoder
import androidx.compose.ui.graphics.toArgb
import com.example.data.safety.AlertLevel
import com.example.ui.theme.Amber300
import com.example.ui.theme.Graphite800
import com.example.ui.theme.Graphite900
import com.example.ui.theme.Graphite950
import com.example.ui.theme.HazardColors
import com.example.ui.theme.MapColors
import com.example.ui.theme.Paper
import com.example.ui.theme.Paper300
import com.example.ui.theme.Plum600
import com.example.ui.theme.Red600
import com.example.ui.theme.Signal600
import com.example.ui.theme.Stone400
import com.example.ui.theme.Stone500
import com.example.ui.theme.Stone600
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh

/**
 * Renderuje prawdziwą mapę drogową (OpenStreetMap / MapTiler) na powierzchni ekranu Android Auto
 * wraz ze śladem GPS, punktami trasy na dziś, fotoradarami, zaparkowanym autem,
 * pozycją kierowcy oraz prędkościomierzem i statystykami.
 */
class AutoMapSurfaceRenderer(
    private val carContext: CarContext,
    private val bridge: AutoCarDataBridge
) : SurfaceCallback {

    private var surface: Surface? = null
    private var width: Int = 0
    private var height: Int = 0
    private var densityDpi: Int = 160
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null

    private var zoomLevel: Float = 16.0f
    private var panLatOffset: Double = 0.0
    private var panLonOffset: Double = 0.0
    private var isPanning: Boolean = false

    private val renderScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Pamięć podręczna pobranych kafelków mapy. */
    private val tileCache = object : LruCache<String, Bitmap>(128) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }
    private val pendingTiles: MutableSet<String> = Collections.synchronizedSet(HashSet<String>())

    private val listener: () -> Unit = { redraw() }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        pathEffect = DashPathEffect(floatArrayOf(24f, 14f), 0f)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val attributionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textSize = 10f
    }

    /** Tryb nocny: odwraca i tonuje kafelki w elegancki, ciemny grafit / chłodny błękit. */
    private val nightColorFilter by lazy {
        val matrix = ColorMatrix(
            floatArrayOf(
                -0.72f,  0f,     0f,     0f, 205f,
                 0f,    -0.72f,  0f,     0f, 205f,
                 0f,     0f,    -0.68f,  0f, 220f,
                 0f,     0f,     0f,     1f, 0f
            )
        )
        ColorMatrixColorFilter(matrix)
    }

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        surface = surfaceContainer.surface
        width = surfaceContainer.width
        height = surfaceContainer.height
        densityDpi = surfaceContainer.dpi.coerceAtLeast(120)
        bridge.addChangeListener(listener)
        redraw()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        this.visibleArea = visibleArea
        redraw()
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        this.stableArea = stableArea
        redraw()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        bridge.removeChangeListener(listener)
        surface = null
    }

    fun destroy() {
        renderScope.cancel()
        tileCache.evictAll()
        pendingTiles.clear()
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        val intZoom = floor(zoomLevel.toDouble()).toInt().coerceIn(10, 18)
        val scaleFactor = 2.0.pow(zoomLevel.toDouble() - intZoom)

        val curLat = snapLat() + panLatOffset
        val curLon = snapLon() + panLonOffset
        val curWorldX = lonToWorldPixelX(curLon, intZoom.toDouble())
        val curWorldY = latToWorldPixelY(curLat, intZoom.toDouble())

        val newWorldX = curWorldX + (distanceX / scaleFactor)
        val newWorldY = curWorldY + (distanceY / scaleFactor)

        val newLon = worldPixelXToLon(newWorldX, intZoom.toDouble())
        val newLat = worldPixelYToLat(newWorldY, intZoom.toDouble())

        panLonOffset = newLon - snapLon()
        panLatOffset = newLat - snapLat()
        isPanning = true
        redraw()
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        if (scaleFactor > 0f) {
            val delta = ln(scaleFactor.toDouble()) / ln(2.0)
            zoomLevel = (zoomLevel + delta.toFloat()).coerceIn(11.0f, 18.5f)
            redraw()
        }
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        onScroll(-velocityX * 0.04f, -velocityY * 0.04f)
    }

    fun zoomIn() {
        zoomLevel = (zoomLevel + 0.8f).coerceAtMost(18.5f)
        redraw()
    }

    fun zoomOut() {
        zoomLevel = (zoomLevel - 0.8f).coerceAtLeast(11.0f)
        redraw()
    }

    fun recenter() {
        panLatOffset = 0.0
        panLonOffset = 0.0
        isPanning = false
        redraw()
    }

    fun setPanMode(enabled: Boolean) {
        isPanning = enabled
        if (!enabled) {
            panLatOffset = 0.0
            panLonOffset = 0.0
        }
        redraw()
    }

    fun redraw() {
        val targetSurface = surface ?: return
        if (!targetSurface.isValid || width <= 0 || height <= 0) return

        val canvas: Canvas = try {
            targetSurface.lockHardwareCanvas()
        } catch (_: Exception) {
            try {
                targetSurface.lockCanvas(null)
            } catch (_: Exception) {
                return
            }
        }

        try {
            drawMap(canvas)
        } finally {
            try {
                targetSurface.unlockCanvasAndPost(canvas)
            } catch (_: Exception) {
            }
        }
    }

    private fun snapLat(): Double {
        val snap = bridge.snapshot.value
        return snap.live.currentLatitude
            ?: snap.recentPoints.lastOrNull()?.latitude
            ?: snap.navTarget?.latitude
            ?: snap.allStops.firstOrNull { it.groupId == snap.plan.activeGroupId && it.hasPosition }?.latitude
            ?: 52.2297
    }

    private fun snapLon(): Double {
        val snap = bridge.snapshot.value
        return snap.live.currentLongitude
            ?: snap.recentPoints.lastOrNull()?.longitude
            ?: snap.navTarget?.longitude
            ?: snap.allStops.firstOrNull { it.groupId == snap.plan.activeGroupId && it.hasPosition }?.longitude
            ?: 21.0122
    }

    private fun drawMap(canvas: Canvas) {
        val snap = bridge.snapshot.value
        val dark = carContext.isDarkMode
        val scale = (densityDpi / 160f).coerceIn(0.85f, 2.5f)

        val bgColor = if (dark) Graphite950.toArgb() else Paper.toArgb()
        val hudBg = if (dark) Graphite900.copy(alpha = 0.86f).toArgb() else ComposeColor.White.copy(alpha = 0.9f).toArgb()
        val hudText = if (dark) Paper.toArgb() else Graphite900.toArgb()
        val mutedText = if (dark) Stone400.toArgb() else Stone500.toArgb()

        bgPaint.color = bgColor
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val safeRect = visibleArea ?: Rect(0, 0, width, height)
        val centerPxX = width / 2.0
        val centerPxY = height / 2.0

        val driverLat = snapLat()
        val driverLon = snapLon()

        val mapCenterLat = driverLat + panLatOffset
        val mapCenterLon = driverLon + panLonOffset

        val intZoom = floor(zoomLevel.toDouble()).toInt().coerceIn(10, 18)
        val scaleFactor = 2.0.pow(zoomLevel.toDouble() - intZoom).toFloat()

        val centerWorldX = lonToWorldPixelX(mapCenterLon, intZoom.toDouble())
        val centerWorldY = latToWorldPixelY(mapCenterLat, intZoom.toDouble())

        // 1. Rysowanie prawdziwych kafelków mapy (OpenStreetMap / MapTiler)
        val minTileX = floor((centerWorldX - (centerPxX / scaleFactor)) / 256.0).toInt()
        val maxTileX = floor((centerWorldX + (centerPxX / scaleFactor)) / 256.0).toInt()
        val minTileY = floor((centerWorldY - (centerPxY / scaleFactor)) / 256.0).toInt()
        val maxTileY = floor((centerWorldY + (centerPxY / scaleFactor)) / 256.0).toInt()

        val maxTileIndex = (1 shl intZoom) - 1

        for (tileX in minTileX..maxTileX) {
            val normTileX = ((tileX % (maxTileIndex + 1)) + (maxTileIndex + 1)) % (maxTileIndex + 1)
            for (tileY in minTileY..maxTileY) {
                if (tileY in 0..maxTileIndex) {
                    val tileLeft = ((tileX * 256.0 - centerWorldX) * scaleFactor + centerPxX).toFloat()
                    val tileTop = ((tileY * 256.0 - centerWorldY) * scaleFactor + centerPxY).toFloat()
                    val tileSize = 256f * scaleFactor
                    val destRect = RectF(tileLeft, tileTop, tileLeft + tileSize, tileTop + tileSize)

                    val tileUrl = MapProvider.tileUrl(
                        style = MapProvider.Style.STREETS,
                        zoom = intZoom,
                        x = normTileX,
                        y = tileY
                    )

                    val cachedBitmap = tileCache.get(tileUrl)
                    if (cachedBitmap != null && !cachedBitmap.isRecycled) {
                        tilePaint.colorFilter = if (dark) nightColorFilter else null
                        canvas.drawBitmap(cachedBitmap, null, destRect, tilePaint)
                    } else {
                        requestTile(tileUrl)
                    }
                }
            }
        }

        fun toScreen(lat: Double, lon: Double): Pair<Float, Float> {
            val wx = lonToWorldPixelX(lon, intZoom.toDouble())
            val wy = latToWorldPixelY(lat, intZoom.toDouble())
            val sx = ((wx - centerWorldX) * scaleFactor + centerPxX).toFloat()
            val sy = ((wy - centerWorldY) * scaleFactor + centerPxY).toFloat()
            return sx to sy
        }

        // 2. Ślad GPS bieżącego dnia (niebieska linia na drogach)
        val points = snap.recentPoints
        if (points.size >= 2) {
            val trackPath = Path()
            points.forEachIndexed { idx, pt ->
                val (sx, sy) = toScreen(pt.latitude, pt.longitude)
                if (idx == 0) trackPath.moveTo(sx, sy) else trackPath.lineTo(sx, sy)
            }
            trackPaint.color = MapColors.route.toArgb()
            trackPaint.strokeWidth = 6f * scale
            canvas.drawPath(trackPath, trackPaint)
        }

        // 3. Linia prowadzenia do aktywnego celu (przerywana pomarańczowa)
        val target = snap.navTarget
        if (target != null) {
            val (dx, dy) = toScreen(driverLat, driverLon)
            val (tx, ty) = toScreen(target.latitude, target.longitude)
            guidePaint.color = MapColors.activeTarget.toArgb()
            guidePaint.strokeWidth = 5f * scale
            canvas.drawLine(dx, dy, tx, ty, guidePaint)

            fillPaint.color = MapColors.activeTarget.toArgb()
            canvas.drawCircle(tx, ty, 13f * scale, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = 2.5f * scale
            canvas.drawCircle(tx, ty, 13f * scale, strokePaint)
        }

        // 4. Punkty trasy na dziś (zielone zaliczone, pomarańczowy aktywny, niebieskie oczekujące)
        val activeGroupId = snap.plan.activeGroupId
        if (activeGroupId != null) {
            val visitedIds = snap.todayVisits.filter { !it.missed }.map { it.stopId }.toSet()
            val missedIds = snap.todayVisits.filter { it.missed }.map { it.stopId }.toSet()
            val stops = snap.allStops.filter { it.groupId == activeGroupId && it.hasPosition }
            stops.forEachIndexed { index, stop ->
                val (sx, sy) = toScreen(stop.latitude!!, stop.longitude!!)
                if (sx in -60f..(width + 60f) && sy in -60f..(height + 60f)) {
                    val isVisited = stop.id in visitedIds
                    val isMissed = stop.id in missedIds
                    val isTarget = target?.stopId == stop.id
                    fillPaint.color = when {
                        isVisited -> MapColors.routeStopVisited.toArgb()
                        isMissed -> Red600.toArgb()
                        isTarget -> MapColors.activeTarget.toArgb()
                        else -> MapColors.toTarget.toArgb()
                    }
                    val radius = (if (isTarget) 16f else 13f) * scale
                    canvas.drawCircle(sx, sy, radius, fillPaint)
                    strokePaint.color = Color.WHITE
                    strokePaint.strokeWidth = 2f * scale
                    canvas.drawCircle(sx, sy, radius, strokePaint)
                    textPaint.color = Color.WHITE
                    textPaint.textSize = 11.5f * scale
                    val label = when {
                        isVisited -> "✓"
                        isMissed -> "✕"
                        else -> "${index + 1}"
                    }
                    canvas.drawText(label, sx, sy + (4f * scale), textPaint)
                }
            }
        }

        // 5. Zaparkowane auto ("P" w fioletowym kółku)
        snap.parkedCar?.let { parked ->
            val (px, py) = toScreen(parked.latitude, parked.longitude)
            if (px in -50f..(width + 50f) && py in -50f..(height + 50f)) {
                fillPaint.color = Plum600.toArgb()
                canvas.drawCircle(px, py, 13f * scale, fillPaint)
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(px, py, 13f * scale, strokePaint)
                textPaint.color = Color.WHITE
                textPaint.textSize = 12f * scale
                canvas.drawText("P", px, py + 4.5f * scale, textPaint)
            }
        }

        // 6. Fotoradary i zagrożenia w pobliżu
        snap.allHazards.forEach { hazard ->
            val (hx, hy) = toScreen(hazard.latitude, hazard.longitude)
            if (hx in -40f..(width + 40f) && hy in -40f..(height + 40f)) {
                fillPaint.color = HazardColors.forType(hazard.type).toArgb()
                canvas.drawCircle(hx, hy, 12f * scale, fillPaint)
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = 2f * scale
                canvas.drawCircle(hx, hy, 12f * scale, strokePaint)
                textPaint.color = Color.WHITE
                textPaint.textSize = 10f * scale
                canvas.drawText(
                    if (hazard.isSpeedCamera) (hazard.speedLimit ?: 50).toString() else hazard.mapGlyph,
                    hx, hy + 3.5f * scale, textPaint
                )
            }
        }

        // 7. Pozycja kierowcy (dynamiczna strzałka obrócona w stronę kierunku jazdy)
        val (ux, uy) = toScreen(driverLat, driverLon)
        drawDriverArrow(canvas, ux, uy, snap.live.currentBearing, scale)

        // 8. Podpis źródła mapy
        attributionPaint.color = if (dark) Paper300.copy(alpha = 0.55f).toArgb() else Stone600.copy(alpha = 0.55f).toArgb()
        attributionPaint.textSize = 9f * scale
        canvas.drawText("© OpenStreetMap", safeRect.left + 12f * scale, safeRect.bottom - 4f * scale, attributionPaint)

        // 9. Licznik prędkości, status śledzenia i alert radarowy
        drawHud(canvas, safeRect, snap, scale, hudBg, hudText, mutedText)
    }

    private fun requestTile(tileUrl: String) {
        if (!pendingTiles.add(tileUrl)) return
        renderScope.launch(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(carContext)
                    .data(tileUrl)
                    .addHeader("User-Agent", ReverseGeocoder.USER_AGENT)
                    .allowHardware(false)
                    .build()
                val result = carContext.imageLoader.execute(request)
                if (result is SuccessResult) {
                    val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                    if (bitmap != null) {
                        tileCache.put(tileUrl, bitmap)
                        withContext(Dispatchers.Main) {
                            redraw()
                        }
                    }
                }
            } catch (_: Throwable) {
                // Brak sieci ignorujemy bez crasha
            } finally {
                pendingTiles.remove(tileUrl)
            }
        }
    }

    private fun drawDriverArrow(canvas: Canvas, cx: Float, cy: Float, bearing: Float, scale: Float) {
        fillPaint.color = MapColors.activeTarget.copy(alpha = 0.22f).toArgb()
        canvas.drawCircle(cx, cy, 22f * scale, fillPaint)

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(bearing)
        val r = 14f * scale
        val arrow = Path().apply {
            moveTo(0f, -r)
            lineTo(r * 0.72f, r * 0.85f)
            lineTo(0f, r * 0.42f)
            lineTo(-r * 0.72f, r * 0.85f)
            close()
        }
        fillPaint.color = MapColors.activeTarget.toArgb()
        canvas.drawPath(arrow, fillPaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = 2f * scale
        canvas.drawPath(arrow, strokePaint)
        canvas.restore()
    }

    private fun drawHud(
        canvas: Canvas,
        safeRect: Rect,
        snap: AutoCarSnapshot,
        scale: Float,
        hudBg: Int,
        hudText: Int,
        mutedText: Int
    ) {
        val pad = 12f * scale
        val boxW = 92f * scale
        val boxH = 54f * scale

        // Prędkość w lewym dolnym rogu
        val speedRect = RectF(
            safeRect.left + pad,
            safeRect.bottom - pad - boxH,
            safeRect.left + pad + boxW,
            safeRect.bottom - pad
        )
        fillPaint.color = hudBg
        canvas.drawRoundRect(speedRect, 14f * scale, 14f * scale, fillPaint)

        hudTextPaint.color = hudText
        hudTextPaint.textAlign = Paint.Align.CENTER
        hudTextPaint.textSize = 22f * scale
        val speedStr = snap.live.currentSpeedKmh.roundToInt().toString()
        canvas.drawText(speedStr, speedRect.centerX(), speedRect.top + 28f * scale, hudTextPaint)

        hudTextPaint.color = mutedText
        hudTextPaint.textSize = 11f * scale
        canvas.drawText("km/h", speedRect.centerX(), speedRect.bottom - 10f * scale, hudTextPaint)

        // Dystans i status śledzenia w prawym dolnym rogu
        val statusW = 148f * scale
        val statusRect = RectF(
            safeRect.right - pad - statusW,
            safeRect.bottom - pad - boxH,
            safeRect.right - pad,
            safeRect.bottom - pad
        )
        fillPaint.color = hudBg
        canvas.drawRoundRect(statusRect, 14f * scale, 14f * scale, fillPaint)

        val statusColor = when {
            snap.live.isTrackingActive && !snap.live.isPaused -> MapColors.live.toArgb()
            snap.live.isTrackingActive && snap.live.isPaused -> Amber300.toArgb()
            else -> mutedText
        }
        val statusText = when {
            snap.live.isTrackingActive && !snap.live.isPaused -> "ŚLEDZENIE"
            snap.live.isTrackingActive && snap.live.isPaused -> "PAUZA"
            else -> "ZATRZYMANE"
        }
        hudTextPaint.color = statusColor
        hudTextPaint.textSize = 10.5f * scale
        canvas.drawText(statusText, statusRect.centerX(), statusRect.top + 19f * scale, hudTextPaint)

        val distKm = snap.live.totalDistanceMeters / 1000.0
        hudTextPaint.color = hudText
        hudTextPaint.textSize = 17f * scale
        canvas.drawText(
            String.format(Locale.getDefault(), "%.1f km", distKm),
            statusRect.centerX(),
            statusRect.bottom - 11f * scale,
            hudTextPaint
        )

        // Ostrzeżenie o fotoradarze na środku ekranu
        val alert = snap.activeCameraAlert
        if (alert != null) {
            val bannerW = (safeRect.width() - boxW - statusW - pad * 4).coerceAtLeast(180f * scale)
            if (bannerW >= 160f * scale) {
                val bx = safeRect.left + pad + boxW + pad
                val alertRect = RectF(bx, safeRect.bottom - pad - boxH, bx + bannerW, safeRect.bottom - pad)
                fillPaint.color = when (alert.alertLevel) {
                    AlertLevel.CRITICAL -> Red600.toArgb()
                    AlertLevel.WARNING -> Signal600.toArgb()
                    AlertLevel.INFO -> Graphite800.toArgb()
                }
                canvas.drawRoundRect(alertRect, 14f * scale, 14f * scale, fillPaint)
                hudTextPaint.color = Color.WHITE
                hudTextPaint.textSize = 13f * scale
                canvas.drawText(
                    (if (alert.hazard.isSpeedCamera) "RADAR ${alert.speedLimit} km/h" else alert.hazard.shortLabel) +
                        " · ${alert.distanceMeters.roundToInt()} m",
                    alertRect.centerX(),
                    alertRect.centerY() + 5f * scale,
                    hudTextPaint
                )
            }
        }
    }

    private fun lonToWorldPixelX(lon: Double, zoom: Double): Double {
        return (lon + 180.0) / 360.0 * 256.0 * 2.0.pow(zoom)
    }

    private fun latToWorldPixelY(lat: Double, zoom: Double): Double {
        val sinLat = sin(Math.toRadians(lat)).coerceIn(-0.9999, 0.9999)
        val y = 0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)
        return y * 256.0 * 2.0.pow(zoom)
    }

    private fun worldPixelXToLon(px: Double, zoom: Double): Double {
        return px / (256.0 * 2.0.pow(zoom)) * 360.0 - 180.0
    }

    private fun worldPixelYToLat(py: Double, zoom: Double): Double {
        val y = py / (256.0 * 2.0.pow(zoom))
        val n = PI - 2.0 * PI * y
        return Math.toDegrees(atan(sinh(n)))
    }
}
