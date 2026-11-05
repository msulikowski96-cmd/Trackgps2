package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.ln
import kotlin.math.max

/** Osoba z grupy do pokazania na mapie. */
data class MapMember(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val color: Color,
    val isMe: Boolean,
    /** Pozycja starsza niż kilka minut – znacznik jest przygaszony. */
    val stale: Boolean,
)

/**
 * Mapa grupy (kafelki OpenStreetMap): znacznik z inicjałem i imieniem dla każdej osoby.
 * Sama dopasowuje widok do wszystkich osób, dopóki użytkownik nie przesunie mapy.
 */
@Composable
fun GroupMap(
    members: List<MapMember>,
    modifier: Modifier = Modifier,
    focusMemberId: String? = null,
    onMemberClick: (String) -> Unit = {},
) {
    val appIsDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val mapTheme = if (appIsDark) MapVisualTheme.DARK else MapVisualTheme.LIGHT

    var centerLat by remember { mutableDoubleStateOf(members.firstOrNull()?.latitude ?: 52.2297) }
    var centerLon by remember { mutableDoubleStateOf(members.firstOrNull()?.longitude ?: 21.0122) }
    var zoom by remember { mutableFloatStateOf(13f) }
    var userMoved by remember { mutableStateOf(false) }
    var mapWidthPx by remember { mutableFloatStateOf(1000f) }
    var mapHeightPx by remember { mutableFloatStateOf(1000f) }

    /** Ustawia środek i przybliżenie tak, żeby wszystkie osoby mieściły się na mapie (z marginesem). */
    fun fitAll() {
        if (members.isEmpty()) return
        val minLat = members.minOf { it.latitude }
        val maxLat = members.maxOf { it.latitude }
        val minLon = members.minOf { it.longitude }
        val maxLon = members.maxOf { it.longitude }
        centerLat = (minLat + maxLat) / 2.0
        centerLon = (minLon + maxLon) / 2.0
        if (members.size == 1) {
            zoom = 15f
            return
        }
        // Rozpiętość w pikselach "świata" przy zoomie 0, potem dobór zoomu do rozmiaru mapy
        val spanX = max(lonToWorldPixelX(maxLon, 0.0) - lonToWorldPixelX(minLon, 0.0), 1e-9)
        val spanY = max(latToWorldPixelY(minLat, 0.0) - latToWorldPixelY(maxLat, 0.0), 1e-9)
        val usableW = mapWidthPx * 0.70
        val usableH = mapHeightPx * 0.60 // miejsce na etykiety pod znacznikami
        val zx = ln(usableW / spanX) / ln(2.0)
        val zy = ln(usableH / spanY) / ln(2.0)
        zoom = minOf(zx, zy).toFloat().coerceIn(3f, 16.5f)
    }

    // Dopasowanie widoku do osób z grupy (np. po odświeżeniu pozycji)
    val positionsKey = members.joinToString("|") { "${it.id}:${"%.4f".format(it.latitude)},${"%.4f".format(it.longitude)}" }
    LaunchedEffect(positionsKey) {
        if (!userMoved && focusMemberId == null) fitAll()
    }
    LaunchedEffect(focusMemberId) {
        val m = members.firstOrNull { it.id == focusMemberId } ?: return@LaunchedEffect
        centerLat = m.latitude
        centerLon = m.longitude
        zoom = 16f
        userMoved = true
    }

    val density = LocalDensity.current.density
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface

    BoxWithConstraints(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clipToBounds()
            .testTag("group_map")
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    userMoved = true
                    val z = zoom.toDouble()
                    val cx = lonToWorldPixelX(centerLon, z) - pan.x
                    val cy = latToWorldPixelY(centerLat, z) - pan.y
                    centerLon = worldPixelXToLon(cx, z).coerceIn(-180.0, 180.0)
                    centerLat = worldPixelYToLat(cy, z).coerceIn(-85.0, 85.0)
                    zoom = (zoom * gestureZoom).coerceIn(3f, 18.5f)
                }
            }
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        LaunchedEffect(widthPx, heightPx) {
            mapWidthPx = widthPx
            mapHeightPx = heightPx
            if (!userMoved && focusMemberId == null) fitAll()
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
            mapTheme = mapTheme
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(members) {
                    detectTapGestures { tap ->
                        val hit = members.minByOrNull { (project(it.latitude, it.longitude) - tap).getDistance() }
                        if (hit != null && (project(hit.latitude, hit.longitude) - tap).getDistance() < 40f * density) {
                            onMemberClick(hit.id)
                        }
                    }
                }
        ) {
            val textPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
            }
            // Najpierw inni, na końcu "ja" (na wierzchu)
            members.sortedBy { it.isMe }.forEach { m ->
                val p = project(m.latitude, m.longitude)
                val alpha = if (m.stale) 0.55f else 1f
                val r = 16f * density

                // Cień i obwódka
                drawCircle(Color.Black.copy(alpha = 0.18f * alpha), r + 3f * density, p + Offset(0f, 2f * density))
                drawCircle(Color.White.copy(alpha = alpha), r + 2.5f * density, p)
                drawCircle(m.color.copy(alpha = alpha), r, p)
                if (m.isMe) {
                    drawCircle(Color.White.copy(alpha = alpha), r + 7f * density, p, style = Stroke(width = 2f * density))
                }

                // Inicjał
                textPaint.color = android.graphics.Color.WHITE
                textPaint.textSize = 15f * density
                textPaint.alpha = (alpha * 255).toInt()
                val initial = m.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                drawContext.canvas.nativeCanvas.drawText(initial, p.x, p.y + 5.3f * density, textPaint)

                // Etykieta z imieniem pod znacznikiem
                val label = if (m.isMe) "Ty" else m.name
                textPaint.textSize = 12f * density
                val textWidth = textPaint.measureText(label)
                val labelTop = p.y + r + 6f * density
                val pad = 6f * density
                drawRoundRect(
                    color = surfaceColor.copy(alpha = 0.92f * alpha),
                    topLeft = Offset(p.x - textWidth / 2 - pad, labelTop),
                    size = androidx.compose.ui.geometry.Size(textWidth + 2 * pad, 18f * density),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(9f * density)
                )
                textPaint.color = onSurface.copy(alpha = alpha).toArgbCompat()
                drawContext.canvas.nativeCanvas.drawText(label, p.x, labelTop + 13f * density, textPaint)
            }
        }

        MapAttribution(
            mapTheme = mapTheme,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 8.dp, bottom = 6.dp)
        )

        // Przybliż / oddal / pokaż wszystkich
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(10.dp),
        ) {
            MapRoundButton(Icons.Default.Add, "Przybliż") { zoom = (zoom + 1f).coerceAtMost(18.5f); userMoved = true }
            MapRoundButton(Icons.Default.Remove, "Oddal") { zoom = (zoom - 1f).coerceAtLeast(3f); userMoved = true }
            MapRoundButton(Icons.Default.CenterFocusStrong, "Pokaż wszystkich") { userMoved = false; fitAll() }
        }
    }
}

@Composable
private fun MapRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier
            .padding(top = 8.dp)
            .size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        }
    }
}

private fun Color.toArgbCompat(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt()
)
