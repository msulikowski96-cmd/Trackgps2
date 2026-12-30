package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.navigation.GuidedRoute
import com.example.data.navigation.NavFix
import com.example.data.navigation.TurnByTurnGuide
import com.example.ui.theme.MapColors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Powiększenie kafelków: napisy są czytelne z daleka, a na ekran wchodzi mniej płatnych kafelków. */
private const val MAP_SCALE = 1.6f
/** O tyle pikseli kafelka auto może odjechać od środka, zanim mapa ułoży się od nowa. */
private const val RECENTER_PX = 128.0

/** Dalej widać przy większej prędkości; zapas 5 km/h, żeby przybliżenie nie skakało. */
internal fun navigationZoom(speedKmh: Double, current: Int): Int = when {
    speedKmh > (if (current <= 15) 95 else 105) -> 15
    speedKmh > (if (current <= 16) 60 else 70) -> 16
    else -> 17
}

/**
 * Mapa nawigacji: auto stoi w stałym miejscu ekranu ([carX], [carY] w pikselach), a mapa przesuwa się i obraca pod nim.
 * Kafelki układają się na nowo dopiero co kilkadziesiąt metrów, resztę robi płynne przesunięcie warstwy.
 */
@Composable
internal fun NavigationMap(
    fix: NavFix,
    route: GuidedRoute?,
    segment: Int,
    headingUp: Boolean,
    carX: Float,
    carY: Float,
    modifier: Modifier = Modifier
) {
    val x = (fix.lon + 180.0) / 360.0
    val y = latToWorldPixelY(fix.lat, 0.0) / 256.0
    var zoom by remember { mutableIntStateOf(navigationZoom(fix.speedKmh, 17)) }
    LaunchedEffect(fix) { zoom = navigationZoom(fix.speedKmh, zoom) }
    val world = 256.0 * (1 shl zoom)

    // Środek ułożonych kafelków; Float nie ma dość cyfr na współrzędne, więc animujemy samo odchylenie od niego
    var anchorX by remember { mutableDoubleStateOf(x) }
    var anchorY by remember { mutableDoubleStateOf(y) }
    val dx = remember { Animatable(0f) }
    val dy = remember { Animatable(0f) }
    val bearing = remember { Animatable(fix.bearing ?: 0f) }
    LaunchedEffect(x, y, world) {
        if (hypot(x - anchorX, y - anchorY) * world > RECENTER_PX) {
            // Bieżące miejsce na ekranie zostaje to samo, zmienia się tylko punkt odniesienia
            val nowX = anchorX + dx.value / 1e6
            val nowY = anchorY + dy.value / 1e6
            val jump = hypot(x - nowX, y - nowY) * world > RECENTER_PX * 8
            anchorX = x
            anchorY = y
            dx.snapTo(if (jump) 0f else ((nowX - x) * 1e6).toFloat())
            dy.snapTo(if (jump) 0f else ((nowY - y) * 1e6).toFloat())
        }
        val move = tween<Float>(950, easing = LinearEasing)
        launch { dx.animateTo(((x - anchorX) * 1e6).toFloat(), move) }
        launch { dy.animateTo(((y - anchorY) * 1e6).toFloat(), move) }
    }
    LaunchedEffect(fix.bearing) {
        fix.bearing?.let { bearing.animateTo(bearing.value + TurnByTurnGuide.turn(bearing.value, it), tween(600)) }
    }

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().testTag("navigation_map")) {
        val density = LocalDensity.current.density
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        // Kwadrat, który po dowolnym obrocie zakrywa cały ekran
        val reach = hypot(max(carX, abs(width - carX)), max(carY, abs(height - carY)))
        val side = ceil(2 * (reach / MAP_SCALE + RECENTER_PX)).toFloat()
        Box(
            Modifier
                .offset { IntOffset((carX - side / 2).roundToInt(), (carY - side / 2).roundToInt()) }
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize((side / density).dp)
                .graphicsLayer {
                    val offX = (dx.value / 1e6 * world).toFloat()
                    val offY = (dy.value / 1e6 * world).toFloat()
                    transformOrigin = TransformOrigin(0.5f + offX / side, 0.5f + offY / side)
                    translationX = -offX
                    translationY = -offY
                    scaleX = MAP_SCALE
                    scaleY = MAP_SCALE
                    rotationZ = if (headingUp) -bearing.value else 0f
                }
        ) {
            MapTilesLayer(
                centerLat = worldPixelYToLat(anchorY * 256.0, 0.0),
                centerLon = anchorX * 360.0 - 180.0,
                zoom = zoom.toDouble(), widthPx = side, heightPx = side, mapTheme = MapVisualTheme.LIGHT
            )
            if (route != null) Canvas(Modifier.fillMaxSize()) {
                val path = route.path
                fun at(i: Int) = Offset(
                    ((path.mapX[i] - anchorX) * world).toFloat() + side / 2, ((path.mapY[i] - anchorY) * world).toFloat() + side / 2
                )
                // Droga zaczyna się pod autem, a nie w ostatnim minionym punkcie trasy
                val car = Offset(((x - anchorX) * world).toFloat() + side / 2, ((y - anchorY) * world).toFloat() + side / 2)
                fun line(from: Int, to: Int) = Path().apply {
                    var previous = if (from == segment) car else at(from)
                    moveTo(previous.x, previous.y)
                    for (i in from + 1..to) {
                        val p = at(i)
                        if (i < to && (p - previous).getDistanceSquared() < 4f) continue
                        lineTo(p.x, p.y)
                        previous = p
                    }
                }
                fun stroke(dp: Float) = Stroke(dp.dp.toPx() / MAP_SCALE, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val ahead = line(segment, path.points.lastIndex)
                drawPath(ahead, Color.White, style = stroke(15f))
                drawPath(ahead, MapColors.roadAhead, style = stroke(10f))
                route.jams.filter { it.to > segment }.forEach {
                    drawPath(line(max(it.from, segment), it.to), if (it.heavy) MapColors.end else MapColors.longStop, style = stroke(10f))
                }
                val end = at(path.points.lastIndex)
                drawCircle(Color.White, 13.dp.toPx() / MAP_SCALE, end)
                drawCircle(MapColors.activeTarget, 10.dp.toPx() / MAP_SCALE, end)
                drawCircle(Color.White, 4.dp.toPx() / MAP_SCALE, end)
            }
        }
        Canvas(
            Modifier
                .offset { IntOffset((carX - 28.dp.toPx()).roundToInt(), (carY - 28.dp.toPx()).roundToInt()) }
                .requiredSize(56.dp)
                .graphicsLayer { rotationZ = if (headingUp) 0f else bearing.value }
        ) {
            drawCircle(Color.White, size.minDimension / 2 - 2.dp.toPx())
            drawCircle(MapColors.location, size.minDimension / 2 - 5.dp.toPx())
            val c = size.width / 2
            drawPath(Path().apply {
                moveTo(c, c - 15.dp.toPx())
                lineTo(c + 11.dp.toPx(), c + 12.dp.toPx())
                lineTo(c, c + 6.dp.toPx())
                lineTo(c - 11.dp.toPx(), c + 12.dp.toPx())
                close()
            }, Color.White)
        }
    }
}
