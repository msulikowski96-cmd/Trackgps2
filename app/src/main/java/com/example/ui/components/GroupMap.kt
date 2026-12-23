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
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlin.math.ln
import kotlin.math.pow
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
    /** Krótki opis świeżości pozycji pod imieniem, np. "teraz", "5 min". */
    val ageLabel: String? = null,
    /** Osoba wysłała SOS – znacznik miga na czerwono. */
    val sos: Boolean = false,
)

/** Miejsce grupy (np. Dom) – rysowane jako okrąg o promieniu strefy. */
data class MapPlace(val id: String, val name: String, val latitude: Double, val longitude: Double, val radiusMeters: Int)

/** Styl podkładu mapy grupy. */
enum class GroupMapStyle(val label: String) {
    CALM("Spokojna"),
    DETAILED("Szczegółowa"),
    TERRAIN("Teren"),
}

/**
 * Mapa grupy (kafelki OpenStreetMap): znacznik z inicjałem i imieniem dla każdej osoby.
 * Sama dopasowuje widok do wszystkich osób, dopóki użytkownik nie przesunie mapy.
 */
@Composable
fun GroupMap(
    members: List<MapMember>,
    modifier: Modifier = Modifier,
    places: List<MapPlace> = emptyList(),
    focusMemberId: String? = null,
    onMemberClick: (String) -> Unit = {},
) {
    // Mapa zawsze jasna (również w trybie ciemnym aplikacji) – tak jest najczytelniejsza
    var style by rememberSaveable { mutableStateOf(GroupMapStyle.CALM) }
    val mapTheme = when (style) {
        GroupMapStyle.CALM -> MapVisualTheme.CALM
        GroupMapStyle.DETAILED -> MapVisualTheme.LIGHT
        GroupMapStyle.TERRAIN -> MapVisualTheme.TERRAIN
    }
    val tileStyle = when (style) {
        GroupMapStyle.CALM -> com.example.data.location.MapProvider.Style.CALM
        GroupMapStyle.DETAILED -> com.example.data.location.MapProvider.Style.STREETS
        GroupMapStyle.TERRAIN -> com.example.data.location.MapProvider.Style.TERRAIN
    }
    val tileFilter = when {
        style == GroupMapStyle.TERRAIN -> null
        // Jasny styl MapTiler jest już spokojny; kafelki OSM przygaszamy w aplikacji
        style == GroupMapStyle.CALM && !com.example.data.location.MapProvider.usesMapTiler -> CalmMapColorFilter
        else -> null
    }

    var centerLat by remember { mutableDoubleStateOf(members.firstOrNull()?.latitude ?: 52.2297) }
    var centerLon by remember { mutableDoubleStateOf(members.firstOrNull()?.longitude ?: 21.0122) }
    var zoom by remember { mutableFloatStateOf(13f) }
    var userMoved by remember { mutableStateOf(false) }
    var mapWidthPx by remember { mutableFloatStateOf(1000f) }
    var mapHeightPx by remember { mutableFloatStateOf(1000f) }

    val density = LocalDensity.current.density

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
        // Margines: u góry na pinezki, u dołu na etykiety i przełącznik stylu
        val topInset = 56f * density
        val bottomInset = 104f * density
        val usableW = mapWidthPx * 0.70
        val usableH = (mapHeightPx - topInset - bottomInset).coerceAtLeast(mapHeightPx * 0.3f)
        val zx = ln(usableW / spanX) / ln(2.0)
        val zy = ln(usableH / spanY) / ln(2.0)
        zoom = minOf(zx, zy).toFloat().coerceIn(3f, 16.5f)
        // Przesunięcie środka tak, żeby osoby były w wolnej części mapy (między marginesami)
        val z = zoom.toDouble()
        val midY = (latToWorldPixelY(minLat, z) + latToWorldPixelY(maxLat, z)) / 2.0
        centerLat = worldPixelYToLat(midY + (bottomInset - topInset) / 2.0, z)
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

    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val meColor = MaterialTheme.colorScheme.primary
    val sosColor = com.example.ui.theme.LocalAppColors.current.danger
    // Miejsca na jasnej mapie: kolor miejsc z jasnego motywu (mapa jest jasna także w trybie ciemnym)
    val placeColor = com.example.ui.theme.MapColors.place

    // Miganie znaczników z SOS (animacja działa tylko, gdy ktoś ma alarm)
    val anySos = members.any { it.sos }
    val blink = if (anySos) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "sosBlink")
        val v by t.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                androidx.compose.animation.core.tween(700),
                androidx.compose.animation.core.RepeatMode.Restart
            ),
            label = "sosPhase"
        )
        v
    } else 0f
    // Pinezka "mruga": jasna w pierwszej połowie cyklu, przygaszona w drugiej
    val blinkOn = blink < 0.5f

    BoxWithConstraints(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(mapTheme.placeholderColor)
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
            mapTheme = mapTheme,
            tileStyle = tileStyle,
            tileFilter = tileFilter
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(members) {
                    detectTapGestures { tap ->
                        fun hitPoint(m: MapMember): Offset =
                            project(m.latitude, m.longitude) - if (m.isMe) Offset.Zero else Offset(0f, 24f * density)
                        val hit = members.minByOrNull { (hitPoint(it) - tap).getDistance() }
                        if (hit != null && (hitPoint(hit) - tap).getDistance() < 40f * density) {
                            onMemberClick(hit.id)
                        }
                    }
                }
        ) {
            val textPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textAlign = android.graphics.Paint.Align.CENTER
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
            }
            val dp = density

            fun drawLabel(text: String, anchor: Offset, alpha: Float) {
                textPaint.textSize = 12f * dp
                val w = textPaint.measureText(text)
                val pad = 7f * dp
                val top = anchor.y + 4f * dp
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.12f * alpha),
                    topLeft = Offset(anchor.x - w / 2 - pad, top + 1.5f * dp),
                    size = androidx.compose.ui.geometry.Size(w + 2 * pad, 20f * dp),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f * dp)
                )
                drawRoundRect(
                    color = surfaceColor.copy(alpha = 0.96f * alpha),
                    topLeft = Offset(anchor.x - w / 2 - pad, top),
                    size = androidx.compose.ui.geometry.Size(w + 2 * pad, 20f * dp),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f * dp)
                )
                textPaint.color = onSurface.copy(alpha = alpha).toArgbCompat()
                drawContext.canvas.nativeCanvas.drawText(text, anchor.x, top + 14f * dp, textPaint)
            }

            // Miejsca grupy pod znacznikami osób
            places.forEach { pl ->
                val c = project(pl.latitude, pl.longitude)
                val metersPerPx = 156543.03392 * kotlin.math.cos(Math.toRadians(pl.latitude)) / 2.0.pow(zoom.toDouble())
                val rPx = (pl.radiusMeters / metersPerPx).toFloat().coerceAtLeast(6f * dp)
                drawCircle(placeColor.copy(alpha = 0.12f), rPx, c)
                drawCircle(placeColor.copy(alpha = 0.55f), rPx, c, style = Stroke(width = 1.5f * dp))
                drawCircle(Color.White, 5f * dp, c)
                drawCircle(placeColor, 3.5f * dp, c)
                // Nazwa tylko po przybliżeniu – na oddalonej mapie zasłaniałaby osoby
                if (rPx < 18f * dp) return@forEach
                textPaint.textSize = 11f * dp
                textPaint.color = placeColor.toArgbCompat()
                val outline = android.graphics.Paint(textPaint).apply {
                    this.style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 3f * dp
                    color = android.graphics.Color.WHITE
                }
                drawContext.canvas.nativeCanvas.drawText(pl.name, c.x, c.y - 9f * dp, outline)
                drawContext.canvas.nativeCanvas.drawText(pl.name, c.x, c.y - 9f * dp, textPaint)
            }

            // Najpierw inni, na końcu "ja" (na wierzchu)
            members.sortedWith(compareBy<MapMember> { it.sos }.thenBy { it.isMe }).forEach { m ->
                val p = project(m.latitude, m.longitude)
                if (m.sos) {
                    // Rozchodzące się czerwone kręgi wokół osoby z SOS
                    val center = if (m.isMe) p else p - Offset(0f, 24f * dp)
                    for (k in 0..1) {
                        val phase = (blink + k * 0.5f) % 1f
                        drawCircle(
                            sosColor.copy(alpha = (1f - phase) * 0.55f),
                            radius = (18f + 34f * phase) * dp,
                            center = center
                        )
                    }
                }
                if (m.isMe) {
                    // Własna pozycja: niebieska kropka z poświatą
                    val dotColor = if (m.sos) sosColor else meColor
                    drawCircle(dotColor.copy(alpha = 0.16f), 26f * dp, p)
                    drawCircle(Color.Black.copy(alpha = 0.15f), 10.5f * dp, p + Offset(0f, 1.5f * dp))
                    drawCircle(Color.White, 10f * dp, p)
                    drawCircle(dotColor.copy(alpha = if (m.sos && !blinkOn) 0.45f else 1f), 7f * dp, p)
                    drawLabel(if (m.sos) "Ty · SOS" else "Ty", p + Offset(0f, 12f * dp), 1f)
                    return@forEach
                }

                val alpha = when {
                    m.sos -> if (blinkOn) 1f else 0.55f
                    m.stale -> 0.6f
                    else -> 1f
                }
                val bodyColor = when {
                    m.sos -> sosColor
                    m.stale -> lerp(m.color, com.example.ui.theme.Stone400, 0.55f)
                    else -> m.color
                }
                val r = 15f * dp
                val tip = 9f * dp
                val head = p - Offset(0f, r + tip)

                // Cień pod czubkiem pinezki
                drawOval(
                    color = Color.Black.copy(alpha = 0.22f * alpha),
                    topLeft = p - Offset(7f * dp, 2.5f * dp),
                    size = androidx.compose.ui.geometry.Size(14f * dp, 5f * dp)
                )
                // Kształt pinezki: koło + zwężenie do czubka
                val pin = androidx.compose.ui.graphics.Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(head, r))
                    moveTo(head.x - r * 0.62f, head.y + r * 0.78f)
                    lineTo(p.x, p.y)
                    lineTo(head.x + r * 0.62f, head.y + r * 0.78f)
                    close()
                }
                drawPath(pin, Color.White.copy(alpha = alpha), style = Stroke(width = 5f * dp, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(pin, bodyColor.copy(alpha = alpha))

                // Inicjał
                textPaint.color = android.graphics.Color.WHITE
                textPaint.alpha = (alpha * 255).toInt()
                textPaint.textSize = 14f * dp
                val initial = m.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                drawContext.canvas.nativeCanvas.drawText(initial, head.x, head.y + 5f * dp, textPaint)

                // Etykieta: imię i świeżość pozycji
                val label = if (m.sos) "SOS · ${m.name}" else listOfNotNull(m.name, m.ageLabel).joinToString(" · ")
                drawLabel(label, p, if (m.sos) 1f else alpha)
            }
        }

        // Przełącznik stylu mapy
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f), CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            val tomTom = rememberTomTomSource() != null
            // TomTom zastępuje oba zwykłe style, więc do wyboru zostaje on i teren
            GroupMapStyle.entries.filterNot { tomTom && it == GroupMapStyle.DETAILED }.forEach { option ->
                val selected = option == style || (tomTom && option == GroupMapStyle.CALM && style == GroupMapStyle.DETAILED)
                Surface(
                    onClick = { style = option },
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier.testTag("group_map_style_${option.name.lowercase()}")
                ) {
                    Text(
                        if (tomTom && option == GroupMapStyle.CALM) "TomTom" else option.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        MapAttribution(
            mapTheme = mapTheme,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 6.dp, end = 8.dp)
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
internal fun MapRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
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
