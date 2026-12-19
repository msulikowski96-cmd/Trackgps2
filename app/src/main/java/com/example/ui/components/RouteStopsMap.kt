package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MapColors
import com.example.ui.theme.appColors
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

/** Punkt trasy do pokazania na mapie. */
data class MapStop(
    val id: Long,
    /** Krótki napis w kółku, np. numer na trasie. */
    val label: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val color: Color,
    val visited: Boolean,
    /** Oznaczony jako „dziś go nie było” (czerwony z krzyżykiem). */
    val missed: Boolean = false
)

/**
 * Mapa punktów z bazy adresów (kafelki OpenStreetMap): ponumerowane kółka w kolorze trasy,
 * zaliczone na zielono, a po przybliżeniu – strefa zaliczenia (np. 20 m) wokół każdego punktu.
 */
@Composable
fun RouteStopsMap(
    stops: List<MapStop>,
    modifier: Modifier = Modifier,
    myLatitude: Double? = null,
    myLongitude: Double? = null,
    radiusMeters: Int = 20,
    selectedStopId: Long? = null,
    onStopClick: (Long) -> Unit = {},
    /** Przytrzymanie palca na mapie: współrzędne wskazanego miejsca (ręczne dodanie / ustawienie punktu). */
    onMapLongPress: ((latitude: Double, longitude: Double) -> Unit)? = null,
    /** Ustawiony początek i koniec trasy (znaczniki S i K). */
    startPoint: Pair<Double, Double>? = null,
    endPoint: Pair<Double, Double>? = null,
) {
    val mapTheme = MapVisualTheme.LIGHT
    var centerLat by remember { mutableDoubleStateOf(stops.firstOrNull()?.latitude ?: myLatitude ?: 52.2297) }
    var centerLon by remember { mutableDoubleStateOf(stops.firstOrNull()?.longitude ?: myLongitude ?: 21.0122) }
    var zoom by remember { mutableFloatStateOf(12f) }
    var userMoved by remember { mutableStateOf(false) }
    var mapWidthPx by remember { mutableFloatStateOf(1000f) }
    var mapHeightPx by remember { mutableFloatStateOf(1000f) }
    val density = LocalDensity.current.density

    fun fitAll() {
        if (stops.isEmpty()) {
            if (myLatitude != null && myLongitude != null) {
                centerLat = myLatitude; centerLon = myLongitude; zoom = 14f
            }
            return
        }
        val minLat = stops.minOf { it.latitude }
        val maxLat = stops.maxOf { it.latitude }
        val minLon = stops.minOf { it.longitude }
        val maxLon = stops.maxOf { it.longitude }
        centerLat = (minLat + maxLat) / 2.0
        centerLon = (minLon + maxLon) / 2.0
        if (stops.size == 1) {
            zoom = 16f
            return
        }
        val spanX = max(lonToWorldPixelX(maxLon, 0.0) - lonToWorldPixelX(minLon, 0.0), 1e-9)
        val spanY = max(latToWorldPixelY(minLat, 0.0) - latToWorldPixelY(maxLat, 0.0), 1e-9)
        val zx = ln(mapWidthPx * 0.78 / spanX) / ln(2.0)
        val zy = ln(mapHeightPx * 0.72 / spanY) / ln(2.0)
        zoom = minOf(zx, zy).toFloat().coerceIn(3f, 17f)
    }

    val positionsKey = stops.joinToString("|") { "${it.id}:${"%.5f".format(it.latitude)},${"%.5f".format(it.longitude)}" }
    LaunchedEffect(positionsKey) { if (!userMoved) fitAll() }
    LaunchedEffect(selectedStopId) {
        val s = stops.firstOrNull { it.id == selectedStopId } ?: return@LaunchedEffect
        centerLat = s.latitude
        centerLon = s.longitude
        zoom = maxOf(zoom, 16.5f)
        userMoved = true
    }

    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val meColor = MapColors.location
    val visitedColor = MapColors.routeStopVisited
    val selectedColor = MapColors.activeTarget
    val missedColor = MaterialTheme.appColors.danger
    val startColor = MapColors.start
    val endColor = MapColors.end

    BoxWithConstraints(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(mapTheme.placeholderColor)
            .clipToBounds()
            .testTag("route_stops_map")
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    userMoved = true
                    val z = zoom.toDouble()
                    val cx = lonToWorldPixelX(centerLon, z) - pan.x
                    val cy = latToWorldPixelY(centerLat, z) - pan.y
                    centerLon = worldPixelXToLon(cx, z).coerceIn(-180.0, 180.0)
                    centerLat = worldPixelYToLat(cy, z).coerceIn(-85.0, 85.0)
                    zoom = (zoom * gestureZoom).coerceIn(3f, 19f)
                }
            }
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        LaunchedEffect(widthPx, heightPx) {
            mapWidthPx = widthPx
            mapHeightPx = heightPx
            if (!userMoved) fitAll()
        }

        fun project(lat: Double, lon: Double): Offset {
            val z = zoom.toDouble()
            val x = lonToWorldPixelX(lon, z) - lonToWorldPixelX(centerLon, z) + widthPx / 2f
            val y = latToWorldPixelY(lat, z) - latToWorldPixelY(centerLat, z) + heightPx / 2f
            return Offset(x.toFloat(), y.toFloat())
        }

        MapTilesLayer(
            centerLat = centerLat,
            centerLon = centerLon,
            zoom = zoom.toDouble(),
            widthPx = widthPx,
            heightPx = heightPx,
            mapTheme = mapTheme,
            tileStyle = com.example.data.location.MapProvider.Style.STREETS,
            tileFilter = null
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(stops, onMapLongPress != null) {
                    detectTapGestures(onLongPress = { press ->
                        if (onMapLongPress != null) {
                            val z = zoom.toDouble()
                            val wx = lonToWorldPixelX(centerLon, z) + (press.x - widthPx / 2f)
                            val wy = latToWorldPixelY(centerLat, z) + (press.y - heightPx / 2f)
                            onMapLongPress(
                                worldPixelYToLat(wy, z).coerceIn(-85.0, 85.0),
                                worldPixelXToLon(wx, z).coerceIn(-180.0, 180.0)
                            )
                        }
                    }) { tap ->
                        val hit = stops.minByOrNull { (project(it.latitude, it.longitude) - tap).getDistance() }
                        if (hit != null && (project(hit.latitude, hit.longitude) - tap).getDistance() < 28f * density) {
                            onStopClick(hit.id)
                        }
                    }
                }
        ) {
            val dp = density
            val textPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            val metersPerPx = 156543.03392 * cos(Math.toRadians(centerLat)) / 2.0.pow(zoom.toDouble())
            val zonePx = (radiusMeters / metersPerPx).toFloat()
            val showZones = zonePx >= 6f * dp
            val bigMarkers = stops.size <= 150 || zoom >= 13f
            val r = (if (bigMarkers) 11f else 6f) * dp

            // Strefy zaliczenia pod znacznikami
            if (showZones) {
                stops.forEach { s ->
                    val c = project(s.latitude, s.longitude)
                    val col = if (s.visited) visitedColor else s.color
                    drawCircle(col.copy(alpha = 0.12f), zonePx, c)
                    drawCircle(col.copy(alpha = 0.5f), zonePx, c, style = Stroke(width = 1.2f * dp))
                }
            }

            // Początek (S) i koniec (K) trasy – kwadratowe znaczniki (rysowane nad punktami)
            fun endpointMarker(point: Pair<Double, Double>?, label: String, col: Color) {
                if (point == null) return
                val c = project(point.first, point.second)
                val half = 10f * dp
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(c.x - half - 2f * dp, c.y - half - 2f * dp),
                    size = androidx.compose.ui.geometry.Size((half + 2f * dp) * 2, (half + 2f * dp) * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(5f * dp)
                )
                drawRoundRect(
                    color = col,
                    topLeft = Offset(c.x - half, c.y - half),
                    size = androidx.compose.ui.geometry.Size(half * 2, half * 2),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f * dp)
                )
                textPaint.color = android.graphics.Color.WHITE
                textPaint.textSize = 11f * dp
                drawContext.canvas.nativeCanvas.drawText(label, c.x, c.y + 4f * dp, textPaint)
            }

            // Najpierw nieodwiedzone, zaliczone na wierzchu; wybrany punkt na samej górze
            stops.sortedWith(compareBy<MapStop> { it.id == selectedStopId }.thenBy { it.visited }).forEach { s ->
                val c = project(s.latitude, s.longitude)
                if (c.x < -40f || c.y < -40f || c.x > size.width + 40f || c.y > size.height + 40f) return@forEach
                val selected = s.id == selectedStopId
                val body = when {
                    selected -> selectedColor
                    s.visited -> visitedColor
                    s.missed -> missedColor
                    else -> s.color
                }
                val radius = if (selected) r * 1.25f else r
                drawCircle(Color.Black.copy(alpha = 0.18f), radius + 1.5f * dp, c + Offset(0f, 1.5f * dp))
                drawCircle(Color.White, radius + 2f * dp, c)
                drawCircle(body, radius, c)
                if (bigMarkers) {
                    textPaint.color = android.graphics.Color.WHITE
                    textPaint.textSize = (if (s.label.length > 2) 9f else 11f) * dp
                    val text = when {
                        s.visited && !selected -> "✓"
                        s.missed && !selected -> "✕"
                        else -> s.label
                    }
                    drawContext.canvas.nativeCanvas.drawText(text, c.x, c.y + 4f * dp, textPaint)
                }
                if (selected) {
                    textPaint.textSize = 12f * dp
                    val w = textPaint.measureText(s.name)
                    val pad = 7f * dp
                    val top = c.y + radius + 6f * dp
                    drawRoundRect(
                        color = surface.copy(alpha = 0.96f),
                        topLeft = Offset(c.x - w / 2 - pad, top),
                        size = androidx.compose.ui.geometry.Size(w + 2 * pad, 20f * dp),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f * dp)
                    )
                    textPaint.color = onSurface.toArgb()
                    drawContext.canvas.nativeCanvas.drawText(s.name, c.x, top + 14f * dp, textPaint)
                }
            }

            // Początek i koniec trasy nad punktami, żeby nie chowały się pod nimi
            val sameEndpoint = startPoint != null && startPoint == endPoint
            endpointMarker(startPoint, if (sameEndpoint) "S/K" else "S", startColor)
            if (!sameEndpoint) endpointMarker(endPoint, "K", endColor)

            // Moja pozycja
            if (myLatitude != null && myLongitude != null) {
                val p = project(myLatitude, myLongitude)
                drawCircle(meColor.copy(alpha = 0.16f), 22f * dp, p)
                drawCircle(Color.White, 9f * dp, p)
                drawCircle(meColor, 6.5f * dp, p)
            }
        }

        MapAttribution(
            mapTheme = mapTheme,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 8.dp)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
        ) {
            MapRoundButton(Icons.Default.Add, "Przybliż") { zoom = (zoom + 1f).coerceAtMost(19f); userMoved = true }
            MapRoundButton(Icons.Default.Remove, "Oddal") { zoom = (zoom - 1f).coerceAtLeast(3f); userMoved = true }
            MapRoundButton(Icons.Default.CenterFocusStrong, "Pokaż wszystkie punkty") { userMoved = false; fitAll() }
        }
    }
}
