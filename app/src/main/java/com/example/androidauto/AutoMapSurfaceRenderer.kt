package com.example.androidauto

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import android.view.Surface
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.ui.graphics.Color as ComposeColor
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.data.location.MapProvider
import com.example.data.location.ReverseGeocoder
import com.example.data.routes.RouteEndpoint
import com.example.data.location.TomTomMap
import coil.network.HttpException
import coil.request.ErrorResult
import com.example.data.traffic.TrafficSettings
import com.example.data.traffic.TrafficTiles
import coil.request.CachePolicy
import androidx.compose.ui.graphics.toArgb
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.theme.HazardColors
import com.example.ui.theme.MapColors
import com.example.ui.theme.Plum600
import com.example.ui.theme.Red600
import com.example.ui.theme.Slate600
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Collections
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh

/**
 * Renderuje prawdziwą mapę drogową (OpenStreetMap / MapTiler) na powierzchni ekranu Android Auto
 * wraz ze śladem GPS, punktami trasy na dziś, fotoradarami, zaparkowanym autem i pozycją kierowcy.
 * Pulpit z prędkością i ostrzeżeniami rysuje [AutoDashboardPainter].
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
    internal val tileCache = object : LruCache<String, Bitmap>(128) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }
    /** Kafelki TomTom mają 512 px, dlatego trzymamy ich mało. */
    internal val trafficCache = LruCache<String, Bitmap>(24)
    internal val tomTomCache = LruCache<String, Bitmap>(24)
    private val traffic = TrafficSettings.config(carContext)
    /** Kafelki, których nie dało się pobrać; ponawiane dopiero w następnym okresie odświeżania. */
    private val failedTraffic: MutableSet<String> = Collections.synchronizedSet(HashSet<String>())
    private val pendingTiles: MutableSet<String> = Collections.synchronizedSet(HashSet<String>())

    private val listener: () -> Unit = { redraw() }

    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }
    private val attributionPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val dashboard = AutoDashboardPainter(carContext)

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
        trafficCache.evictAll()
        tomTomCache.evictAll()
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

    private fun snapLat(snap: AutoCarSnapshot = bridge.snapshot.value): Double {
        return snap.live.currentLatitude
            ?: snap.recentPoints.lastOrNull()?.latitude
            ?: snap.navTarget?.latitude
            ?: snap.allStops.firstOrNull { it.groupId == snap.plan.activeGroupId && it.hasPosition }?.latitude
            ?: 52.2297
    }

    private fun snapLon(snap: AutoCarSnapshot = bridge.snapshot.value): Double {
        return snap.live.currentLongitude
            ?: snap.recentPoints.lastOrNull()?.longitude
            ?: snap.navTarget?.longitude
            ?: snap.allStops.firstOrNull { it.groupId == snap.plan.activeGroupId && it.hasPosition }?.longitude
            ?: 21.0122
    }

    private fun drawMap(canvas: Canvas) {
        render(
            canvas = canvas,
            snap = bridge.snapshot.value,
            width = width,
            height = height,
            scale = (densityDpi / 160f).coerceIn(0.85f, 2.5f),
            visible = visibleArea?.takeIf { !it.isEmpty } ?: Rect(0, 0, width, height),
            dark = carContext.isDarkMode
        )
    }

    /** Cała klatka: mapa, trasa, znaczniki i pulpit. Osobno od powierzchni auta, żeby dało się ją obejrzeć w teście. */
    internal fun render(
        canvas: Canvas,
        snap: AutoCarSnapshot,
        width: Int,
        height: Int,
        scale: Float,
        visible: Rect,
        dark: Boolean
    ) {
        canvas.drawColor(MapColors.placeholder.toArgb())

        // Środek widocznej części mapy (nie pod kartą prowadzenia), nieco wyżej, bo na dole jest pulpit
        val centerPxX = visible.exactCenterX().toDouble()
        val centerPxY = visible.top + visible.height() * (if (isPanning) 0.5 else 0.46)

        val driverLat = snapLat(snap)
        val driverLon = snapLon(snap)

        val intZoom = floor(zoomLevel.toDouble()).toInt().coerceIn(10, 18)
        val scaleFactor = 2.0.pow(zoomLevel.toDouble() - intZoom).toFloat()
        val centerWorldX = lonToWorldPixelX(driverLon + panLonOffset, intZoom.toDouble())
        val centerWorldY = latToWorldPixelY(driverLat + panLatOffset, intZoom.toDouble())

        // 1. Kafelki mapy
        val minTileX = floor((centerWorldX - centerPxX / scaleFactor) / 256.0).toInt()
        val maxTileX = floor((centerWorldX + (width - centerPxX) / scaleFactor) / 256.0).toInt()
        val minTileY = floor((centerWorldY - centerPxY / scaleFactor) / 256.0).toInt()
        val maxTileY = floor((centerWorldY + (height - centerPxY) / scaleFactor) / 256.0).toInt()
        val tileCount = 1 shl intZoom
        val tomTom = TomTomMap.source(traffic.value)
        if (tomTom != null) {
            drawTomTomMap(canvas, tomTom, width, height, centerPxX, centerPxY, driverLat + panLatOffset, driverLon + panLonOffset)
        } else for (tileX in minTileX..maxTileX) {
            for (tileY in minTileY..maxTileY) {
                if (tileY !in 0 until tileCount) continue
                val left = ((tileX * 256.0 - centerWorldX) * scaleFactor + centerPxX).toFloat()
                val top = ((tileY * 256.0 - centerWorldY) * scaleFactor + centerPxY).toFloat()
                val size = 256f * scaleFactor
                val url = MapProvider.tileUrl(MapProvider.Style.STREETS, intZoom, Math.floorMod(tileX, tileCount), tileY)
                val bitmap = tileCache.get(url)
                if (bitmap != null && !bitmap.isRecycled) {
                    canvas.drawBitmap(bitmap, null, RectF(left, top, left + size, top + size), tilePaint)
                } else {
                    requestTile(url)
                }
            }
        }
        if (traffic.value.layerVisible) drawTraffic(canvas, width, height, centerPxX, centerPxY, driverLat + panLatOffset, driverLon + panLonOffset)
        // Mapa zostaje jasna także nocą (odwrócone kafelki były nieczytelne) – tylko ją przygaszamy, żeby nie raziła
        if (dark) canvas.drawColor(Navy950.copy(alpha = 0.32f).toArgb())

        fun toScreen(lat: Double, lon: Double): Pair<Float, Float> {
            val sx = (lonToWorldPixelX(lon, intZoom.toDouble()) - centerWorldX) * scaleFactor + centerPxX
            val sy = (latToWorldPixelY(lat, intZoom.toDouble()) - centerWorldY) * scaleFactor + centerPxY
            return sx.toFloat() to sy.toFloat()
        }
        fun onScreen(x: Float, y: Float) = x in -60f..(width + 60f) && y in -60f..(height + 60f)

        val activeStops = snap.plan.activeGroupId?.let { id ->
            snap.allStops.filter { it.groupId == id && it.hasPosition }
        }.orEmpty()
        val target = snap.navTarget
        val (ux, uy) = toScreen(driverLat, driverLon)

        // 2. Zaplanowana kolejność punktów (przerywana linia, jak na telefonie)
        val road = snap.trafficEta?.path
        if (road == null && activeStops.size >= 2) {
            val planned = Path()
            activeStops.forEachIndexed { i, stop ->
                val (x, y) = toScreen(stop.latitude!!, stop.longitude!!)
                if (i == 0) planned.moveTo(x, y) else planned.lineTo(x, y)
            }
            dashed(MapColors.planned.copy(alpha = 0.6f).toArgb(), 3.5f, 9f, 8f, scale)
            canvas.drawPath(planned, guidePaint)
        }

        // Droga przed nami wyznaczona ulicami, pod śladem już przejechanej trasy
        if (road != null) {
            val world = 256.0 * 2.0.pow(intZoom)
            fun roadLine(first: Int, last: Int, fromCar: Boolean) = Path().apply {
                fun px(i: Int) = ((road.mapX[i] * world - centerWorldX) * scaleFactor + centerPxX).toFloat()
                fun py(i: Int) = ((road.mapY[i] * world - centerWorldY) * scaleFactor + centerPxY).toFloat()
                var lastX = if (fromCar) ux else px(first)
                var lastY = if (fromCar) uy else py(first)
                moveTo(lastX, lastY)
                for (i in first..last) {
                    val x = px(i)
                    val y = py(i)
                    if (i < last && kotlin.math.abs(x - lastX) + kotlin.math.abs(y - lastY) < 3f) continue
                    lineTo(x, y)
                    lastX = x
                    lastY = y
                }
            }
            if (road.nextStopIndex < road.points.lastIndex) {
                val later = roadLine(road.nextStopIndex, road.points.lastIndex, false)
                trackPaint.color = ComposeColor.White.copy(alpha = 0.7f).toArgb()
                trackPaint.strokeWidth = 7f * scale
                canvas.drawPath(later, trackPaint)
                trackPaint.color = MapColors.roadLater.toArgb()
                trackPaint.strokeWidth = 3.5f * scale
                canvas.drawPath(later, trackPaint)
            }
            val match = road.match(driverLat, driverLon)?.takeIf { it.offMeters <= 60.0 }
            val ahead = roadLine(((match?.segment ?: -1) + 1).coerceAtMost(road.nextStopIndex), road.nextStopIndex, match != null)
            trackPaint.color = Color.WHITE
            trackPaint.strokeWidth = 11f * scale
            canvas.drawPath(ahead, trackPaint)
            trackPaint.color = MapColors.roadAhead.toArgb()
            trackPaint.strokeWidth = 6.5f * scale
            canvas.drawPath(ahead, trackPaint)
        }

        // 3. Ślad GPS dnia z białym obrysem
        if (snap.recentPoints.size >= 2) {
            val track = Path()
            snap.recentPoints.forEachIndexed { i, pt ->
                val (x, y) = toScreen(pt.latitude, pt.longitude)
                if (i == 0) track.moveTo(x, y) else track.lineTo(x, y)
            }
            trackPaint.color = Color.WHITE
            trackPaint.strokeWidth = 9f * scale
            canvas.drawPath(track, trackPaint)
            trackPaint.color = MapColors.route.toArgb()
            trackPaint.strokeWidth = 5.5f * scale
            canvas.drawPath(track, trackPaint)
        }

        // 4. Kierunek do celu
        if (road == null && target != null) {
            val (tx, ty) = toScreen(target.latitude, target.longitude)
            dashed(MapColors.toTarget.toArgb(), 4.5f, 12f, 8f, scale)
            canvas.drawLine(ux, uy, tx, ty, guidePaint)
        }

        // 5. Fotoradary i ostrzeżenia
        snap.allHazards.forEach { hazard ->
            val (x, y) = toScreen(hazard.latitude, hazard.longitude)
            if (!onScreen(x, y)) return@forEach
            val color = HazardColors.forType(hazard.type).toArgb()
            if (hazard.isSpeedCamera) {
                disc(canvas, x, y, 14f, Color.WHITE, scale)
                strokePaint.color = color
                strokePaint.strokeWidth = 3.5f * scale
                canvas.drawCircle(x, y, 12f * scale, strokePaint)
                number(canvas, (hazard.speedLimit ?: 50).toString(), x, y, 12f, Navy900.toArgb(), scale)
            } else {
                disc(canvas, x, y, 14f, color, scale)
                fillPaint.color = Color.WHITE
                AutoDesign.drawIcon(canvas, AutoDashboardPainter.hazardIcon(hazard.type), x, y, 17f * scale, fillPaint)
            }
        }

        // Wypadki, roboty i zamknięte drogi (z daleka tylko najważniejsze)
        snap.incidents.filter { it.kind.major || zoomLevel >= 12f }.sortedBy { it.kind.major }.forEach { incident ->
            val (x, y) = toScreen(incident.latitude, incident.longitude)
            if (!onScreen(x, y)) return@forEach
            disc(canvas, x, y, 14f, HazardColors.forIncident(incident.kind).toArgb(), scale)
            fillPaint.color = Color.WHITE
            AutoDesign.drawIcon(canvas, com.example.ui.components.incidentIcon(incident.kind), x, y, 18f * scale, fillPaint)
        }

        // 6. Zaparkowane auto
        snap.parkedCar?.let { parked ->
            val (x, y) = toScreen(parked.latitude, parked.longitude)
            if (onScreen(x, y)) {
                disc(canvas, x, y, 14f, Plum600.toArgb(), scale)
                number(canvas, "P", x, y, 16f, Color.WHITE, scale)
            }
        }

        // 7. Punkty trasy: numer, ✓ zaliczony, ✕ nie było; cel na wierzchu
        val visitByStop = snap.todayVisits.associateBy { it.stopId }
        activeStops.withIndex().sortedBy { it.value.id == target?.stopId }.forEach { (index, stop) ->
            val (x, y) = toScreen(stop.latitude!!, stop.longitude!!)
            if (!onScreen(x, y)) return@forEach
            val visit = visitByStop[stop.id]
            val isTarget = stop.id == target?.stopId
            if (isTarget) {
                fillPaint.color = MapColors.activeTarget.copy(alpha = 0.25f).toArgb()
                canvas.drawCircle(x, y, 26f * scale, fillPaint)
            }
            val color = when {
                visit?.missed == true -> Red600
                visit != null -> MapColors.routeStopVisited
                isTarget -> MapColors.activeTarget
                else -> MapColors.place
            }
            disc(canvas, x, y, if (isTarget) 17f else 13f, color.toArgb(), scale)
            if (visit != null) {
                fillPaint.color = Color.WHITE
                val icon = if (visit.missed) Icons.Default.Close else Icons.Default.Check
                AutoDesign.drawIcon(canvas, icon, x, y, 18f * scale, fillPaint)
            } else {
                number(canvas, "${index + 1}", x, y, if (isTarget) 18f else 14f, Color.WHITE, scale)
            }
        }
        if (target != null && target.stopId == null) {
            val (x, y) = toScreen(target.latitude, target.longitude)
            disc(canvas, x, y, 17f, MapColors.activeTarget.toArgb(), scale)
            fillPaint.color = Color.WHITE
            AutoDesign.drawIcon(canvas, Icons.Default.Flag, x, y, 20f * scale, fillPaint)
        }

        // 8. Początek (S) i koniec (K) trasy
        endpoint(canvas, snap.plan.start, "S", MapColors.start.toArgb(), scale, ::toScreen)
        endpoint(canvas, snap.plan.end, "K", MapColors.end.toArgb(), scale, ::toScreen)

        // 9. Pozycja kierowcy
        drawDriver(canvas, ux, uy, snap, scale)

        // 10. Podpis źródła mapy (wymagany przez licencję) i pulpit
        drawAttribution(canvas, visible, scale)
        dashboard.draw(canvas, RectF(visible), snap, scale, dark)
    }

    /** Mapa TomTom, gdy użytkownik wkleił klucz. */
    private fun drawTomTomMap(canvas: Canvas, source: TomTomMap.Source, width: Int, height: Int, centerPxX: Double, centerPxY: Double, lat: Double, lon: Double) =
        drawBigTiles(canvas, TomTomMap.zoomFor(tileZoom()), width, height, centerPxX, centerPxY, lat, lon) { zoom, x, y ->
            val cacheKey = TomTomMap.cacheKey(source, zoom, x, y)
            tomTomCache.get(cacheKey) ?: run {
                requestTile(TomTomMap.url(source, traffic.value.key, zoom, x, y), cacheKey, tomTomCache) { TomTomMap.report(source, it) }
                null
            }
        }

    /** Drogi pokolorowane według ruchu; dopóki nie przyjdzie nowy obraz, zostaje poprzedni. */
    private fun drawTraffic(canvas: Canvas, width: Int, height: Int, centerPxX: Double, centerPxY: Double, lat: Double, lon: Double) {
        val period = TrafficTiles.period()
        drawBigTiles(canvas, TrafficTiles.zoomFor(tileZoom()), width, height, centerPxX, centerPxY, lat, lon) { zoom, x, y ->
            val cacheKey = TrafficTiles.cacheKey(zoom, x, y, period)
            trafficCache.get(cacheKey) ?: run {
                if (cacheKey !in failedTraffic) requestTile(TrafficTiles.url(traffic.value.key, zoom, x, y), cacheKey, trafficCache)
                trafficCache.get(TrafficTiles.cacheKey(zoom, x, y, period - 1))
            }
        }
    }

    private fun tileZoom() = floor(zoomLevel.toDouble()).toInt().coerceIn(10, 18)

    /** Kafelki 512 px ułożone dokładnie tak jak mapa. */
    private fun drawBigTiles(
        canvas: Canvas, zoom: Int, width: Int, height: Int, centerPxX: Double, centerPxY: Double, lat: Double, lon: Double,
        bitmap: (zoom: Int, x: Int, y: Int) -> Bitmap?
    ) {
        val size = 256.0 * 2.0.pow(zoomLevel.toDouble() - zoom)
        val centerX = lonToWorldPixelX(lon, zoom.toDouble()) / 256.0
        val centerY = latToWorldPixelY(lat, zoom.toDouble()) / 256.0
        val count = 1 shl zoom
        for (tileX in floor(centerX - centerPxX / size).toInt()..floor(centerX + (width - centerPxX) / size).toInt()) {
            for (tileY in floor(centerY - centerPxY / size).toInt()..floor(centerY + (height - centerPxY) / size).toInt()) {
                if (tileY !in 0 until count) continue
                val tile = bitmap(zoom, Math.floorMod(tileX, count), tileY) ?: continue
                val left = ((tileX - centerX) * size + centerPxX).toFloat()
                val top = ((tileY - centerY) * size + centerPxY).toFloat()
                canvas.drawBitmap(tile, null, RectF(left, top, left + size.toFloat(), top + size.toFloat()), tilePaint)
            }
        }
    }

    private fun dashed(color: Int, widthDp: Float, on: Float, off: Float, scale: Float) {
        guidePaint.color = color
        guidePaint.strokeWidth = widthDp * scale
        guidePaint.pathEffect = DashPathEffect(floatArrayOf(on * scale, off * scale), 0f)
    }

    /** Kółko z białą obwódką i lekkim cieniem. */
    private fun disc(canvas: Canvas, x: Float, y: Float, radiusDp: Float, color: Int, scale: Float) {
        fillPaint.color = Navy950.copy(alpha = 0.22f).toArgb()
        canvas.drawCircle(x, y + 1.5f * scale, (radiusDp + 2.5f) * scale, fillPaint)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(x, y, (radiusDp + 2f) * scale, fillPaint)
        fillPaint.color = color
        canvas.drawCircle(x, y, radiusDp * scale, fillPaint)
    }

    private fun number(canvas: Canvas, value: String, x: Float, y: Float, sizeDp: Float, color: Int, scale: Float) {
        textPaint.typeface = AutoDesign.numbers(carContext)
        textPaint.color = color
        textPaint.textSize = (if (value.length > 2) sizeDp * 0.8f else sizeDp) * scale
        canvas.drawText(value, x, y - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
    }

    private fun endpoint(
        canvas: Canvas,
        point: RouteEndpoint?,
        label: String,
        color: Int,
        scale: Float,
        toScreen: (Double, Double) -> Pair<Float, Float>
    ) {
        if (point == null) return
        val (x, y) = toScreen(point.latitude, point.longitude)
        val half = 12f * scale
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(x - half - 2 * scale, y - half - 2 * scale, x + half + 2 * scale, y + half + 2 * scale, 7 * scale, 7 * scale, fillPaint)
        fillPaint.color = color
        canvas.drawRoundRect(x - half, y - half, x + half, y + half, 5 * scale, 5 * scale, fillPaint)
        number(canvas, label, x, y, 15f, Color.WHITE, scale)
    }

    private fun drawAttribution(canvas: Canvas, visible: Rect, scale: Float) {
        val label = (TomTomMap.source(traffic.value)?.attribution ?: MapProvider.attribution(MapProvider.Style.STREETS)) + if (traffic.value.layerVisible) " · ${TrafficTiles.ATTRIBUTION}" else ""
        attributionPaint.typeface = AutoDesign.text(carContext)
        attributionPaint.textSize = 9f * scale
        attributionPaint.color = Slate600.toArgb()
        val x = visible.left + 14f * scale
        val y = visible.top + 20f * scale
        fillPaint.color = ComposeColor.White.copy(alpha = 0.78f).toArgb()
        canvas.drawRoundRect(
            x - 5 * scale, y - 11 * scale, x + attributionPaint.measureText(label) + 5 * scale, y + 5 * scale,
            4 * scale, 4 * scale, fillPaint
        )
        canvas.drawText(label, x, y, attributionPaint)
    }

    private fun requestTile(tileUrl: String, cacheKey: String = tileUrl, cache: LruCache<String, Bitmap> = tileCache, onRefused: (Int) -> Unit = {}) {
        if (!pendingTiles.add(cacheKey)) return
        val isTraffic = cache === trafficCache
        renderScope.launch(Dispatchers.IO) {
            try {
                val request = ImageRequest.Builder(carContext)
                    .data(tileUrl)
                    .allowHardware(false)
                    .apply {
                        // Nazwy aplikacji w nagłówku wymagają serwery OpenStreetMap
                        if (cache === tileCache) addHeader("User-Agent", ReverseGeocoder.USER_AGENT) else memoryCacheKey(cacheKey)
                        if (isTraffic) diskCachePolicy(CachePolicy.DISABLED) else diskCacheKey(cacheKey)
                    }
                    .build()
                val result = carContext.imageLoader.execute(request)
                if (result is SuccessResult) {
                    val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                    if (bitmap != null) {
                        cache.put(cacheKey, bitmap)
                        withContext(Dispatchers.Main) {
                            redraw()
                        }
                    }
                } else if (isTraffic) {
                    if (failedTraffic.size > 200) failedTraffic.clear()
                    failedTraffic += cacheKey
                } else {
                    ((result as? ErrorResult)?.throwable as? HttpException)?.let { onRefused(it.response.code) }
                }
            } catch (_: Throwable) {
                // Brak sieci ignorujemy bez crasha
            } finally {
                pendingTiles.remove(cacheKey)
            }
        }
    }

    /** Niebieska pozycja jak na telefonie; w ruchu strzałka w stronę jazdy. */
    private fun drawDriver(canvas: Canvas, x: Float, y: Float, snap: AutoCarSnapshot, scale: Float) {
        val color = (if (snap.live.isTrackingActive) MapColors.location else MapColors.idleLocation)
        fillPaint.color = color.copy(alpha = 0.2f).toArgb()
        canvas.drawCircle(x, y, 28f * scale, fillPaint)
        disc(canvas, x, y, 15f, color.toArgb(), scale)
        fillPaint.color = Color.WHITE
        if (snap.live.currentBearing != 0f) {
            AutoDesign.drawIcon(canvas, Icons.Default.Navigation, x, y, 21f * scale, fillPaint, snap.live.currentBearing)
        } else {
            canvas.drawCircle(x, y, 5f * scale, fillPaint)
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
