package com.example.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AltRoute
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.ZoomIn
import com.example.data.model.RoadHazardEntity
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.HazardColors
import com.example.ui.theme.MapColors
import com.example.ui.theme.appColors
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.location.RoadCoordinate
import com.example.data.location.RoadSnappingEngine
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import androidx.compose.ui.graphics.nativeCanvas
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Model dedykowanego znacznika postoju na mapie, ze szczególnym wyróżnieniem postojów > 15 minut.
 */
data class CustomStopPin(
    val id: Long,
    val latitude: Double,
    val longitude: Double,
    val arrivalTimestamp: Long,
    val departureTimestamp: Long,
    val durationMinutes: Long,
    val placeName: String,
    val addressDetails: String? = null,
    val isOver15Min: Boolean = true
)

/**
 * Styl mapy. Wszystkie style są jasne – także w trybie ciemnym aplikacji, bo odwrócone
 * (ciemne) kafelki były nieczytelne.
 */
enum class MapVisualTheme(val label: String) {
    LIGHT("Szczegółowa"),
    CALM("Spokojna"),
    TERRAIN("Teren")
}

/**
 * Komponent Mapy z podkładem kafelkowym OpenStreetMap / CartoDB, inteligentnym dopasowywaniem
 * trasy wzdłuż ulic (Snap-to-Roads & Map Matching) oraz dedykowanymi znacznikami (pinami)
 * dla postojów powyżej 15 minut z możliwością edycji etykiety.
 */
@Composable
fun TrackingMap(
    modifier: Modifier = Modifier,
    points: List<LocationPointEntity>,
    places: List<PlaceEntity> = emptyList(),
    currentLatitude: Double? = null,
    currentLongitude: Double? = null,
    currentBearing: Float = 0f,
    isTrackingActive: Boolean = false,
    autoCenterOnCurrent: Boolean = true,
    activeTargetPlaceId: Long? = null,
    onUpdatePlaceName: ((placeId: Long, newName: String) -> Unit)? = null,
    hazards: List<RoadHazardEntity> = emptyList(),
    /** Droga przed nami wyznaczona ulicami; zastępuje proste kreski do punktów. */
    roadPath: com.example.data.traffic.RoadPath? = null,
    /** Wypadki, roboty i zamknięte drogi. */
    incidents: List<com.example.data.traffic.RoadIncident> = emptyList(),
    /** Korki na żywo – tylko na mapie bieżącego dnia, nie w historii. */
    liveTraffic: Boolean = false,
    /** Część mapy zasłonięta przez panele: środek, przyciski i podpis mapy trzymają się widocznej części. */
    contentPadding: PaddingValues = PaddingValues(0.dp),
    /** Punkty trasy już zaliczone (ptaszek) i oznaczone „dziś go nie było” (krzyżyk). */
    donePlaceIds: Set<Long> = emptySet(),
    missedPlaceIds: Set<Long> = emptySet(),
    /** Linia łącząca kolejne punkty – dla trasy, która jest dopiero przed nami. */
    showPlannedLine: Boolean = true,
    /** Dodatkowe przyciski pod przyciskami warstw. */
    startControls: @Composable ColumnScope.(buttonSize: Dp) -> Unit = {},
    /** Lewy dolny róg widocznej mapy (prędkość). */
    speedBubble: (@Composable () -> Unit)? = null,
    /** Pasek trasy przy prawej krawędzi. */
    endBar: (@Composable (Modifier) -> Unit)? = null
) {
    // Domyślna pozycja (Warszawa/Polska), jeśli brak GPS
    val defaultLat = 52.2297
    val defaultLon = 21.0122

    var centerLat by remember {
        mutableDoubleStateOf(currentLatitude ?: points.lastOrNull()?.latitude ?: defaultLat)
    }
    var centerLon by remember {
        mutableDoubleStateOf(currentLongitude ?: points.lastOrNull()?.longitude ?: defaultLon)
    }
    var zoomLevel by remember {
        mutableFloatStateOf(if (points.size > 1) 14.5f else 15.0f)
    }

    var selectedPlace by remember { mutableStateOf<PlaceEntity?>(null) }
    var selectedStopPin by remember { mutableStateOf<CustomStopPin?>(null) }
    var selectedHazard by remember { mutableStateOf<RoadHazardEntity?>(null) }
    var selectedIncident by remember { mutableStateOf<com.example.data.traffic.RoadIncident?>(null) }
    // Zdarzenia, które widać przy tym przybliżeniu: z daleka tylko wypadki i zamknięte drogi
    val visibleIncidents = incidents.filter { zoomLevel >= if (it.kind.major) 9f else 12f }
    var showRadarLayer by rememberSaveable { mutableStateOf(true) }
    var showRenameDialogForPin by remember { mutableStateOf<CustomStopPin?>(null) }
    var customTitles by remember { mutableStateOf(mapOf<Long, String>()) }
    var activeStopIndex by remember { mutableIntStateOf(0) }
    var userInteracted by remember { mutableStateOf(false) }
    // Mapa zawsze jasna (również w trybie ciemnym aplikacji) – tak jest najczytelniejsza
    var mapTheme by rememberSaveable { mutableStateOf(MapVisualTheme.LIGHT) }
    val density = LocalDensity.current.density
    val context = LocalContext.current
    val traffic by remember { com.example.data.traffic.TrafficSettings.config(context) }.collectAsState()
    val showTraffic = liveTraffic && traffic.layerVisible
    var trafficWorks by remember(traffic.key) { mutableStateOf(true) }
    var showTrafficDialog by remember { mutableStateOf(false) }
    val tomTomMap = rememberTomTomSource() != null

    // Wyodrębnij postoje z bazy danych oraz z klastrów punktów GPS
    val stopPins = remember(places, points, customTitles) {
        extractStopPins(places, points, customTitles)
    }
    val stopsOver15Min = remember(stopPins) {
        stopPins.filter { it.isOver15Min }
    }

    fun cycleThroughStops() {
        if (stopsOver15Min.isEmpty()) return
        userInteracted = true
        val nextIdx = if (activeStopIndex >= stopsOver15Min.size - 1) 0 else activeStopIndex + 1
        activeStopIndex = nextIdx
        val stop = stopsOver15Min[nextIdx]
        centerLat = stop.latitude
        centerLon = stop.longitude
        zoomLevel = 16.5f
        selectedStopPin = stop
        selectedPlace = null
    }

    // Tryb wiernego śladu GPS z filtracją szumów (domyślnie Wierna trasa GPS)
    var snapToRoads by remember { mutableStateOf(false) }
    var roadCoordinates by remember { mutableStateOf<List<RoadCoordinate>>(emptyList()) }
    var isSnappingLoading by remember { mutableStateOf(false) }

    // Asynchroniczne przygotowanie trasy: wierny ślad GPS z filtracją szumu lub dopasowanie do ulic
    LaunchedEffect(points, snapToRoads) {
        if (points.isEmpty()) {
            roadCoordinates = emptyList()
        } else if (points.size == 1) {
            roadCoordinates = listOf(RoadCoordinate(points[0].latitude, points[0].longitude))
        } else {
            isSnappingLoading = true
            val matched = RoadSnappingEngine.snapPointsToRoads(
                points = points,
                enableNetworkRoadMatching = snapToRoads
            )
            roadCoordinates = matched
            isSnappingLoading = false
        }
    }

    var visibleWidthPx by remember { mutableFloatStateOf(0f) }
    var visibleHeightPx by remember { mutableFloatStateOf(0f) }

    /** Środek i przybliżenie tak, żeby cała trasa mieściła się w widocznej części mapy. */
    fun fitTo(coords: List<Pair<Double, Double>>) {
        val minLat = coords.minOf { it.first }
        val maxLat = coords.maxOf { it.first }
        val minLon = coords.minOf { it.second }
        val maxLon = coords.maxOf { it.second }
        centerLon = (minLon + maxLon) / 2.0
        centerLat = worldPixelYToLat((latToWorldPixelY(minLat, 0.0) + latToWorldPixelY(maxLat, 0.0)) / 2.0, 0.0)
        val spanX = max(lonToWorldPixelX(maxLon, 0.0) - lonToWorldPixelX(minLon, 0.0), 1e-9)
        val spanY = max(latToWorldPixelY(minLat, 0.0) - latToWorldPixelY(maxLat, 0.0), 1e-9)
        // Margines na przyciski po bokach i pinezki, które wystają w górę
        val usableW = max(visibleWidthPx - 128f * density, visibleWidthPx * 0.4f)
        val usableH = max(visibleHeightPx - 96f * density, visibleHeightPx * 0.4f)
        zoomLevel = minOf(ln(usableW / spanX) / ln(2.0), ln(usableH / spanY) / ln(2.0)).toFloat().coerceIn(4f, 16.5f)
    }

    /** Punkty, które mapa ma objąć, gdy nie zna bieżącej pozycji. */
    fun coordsToFit(): List<Pair<Double, Double>> =
        points.map { it.latitude to it.longitude } + places.map { it.latitude to it.longitude }

    // Wyśrodkowanie na bieżącej pozycji albo na całej trasie
    fun centerOnRouteOrCurrent() {
        userInteracted = false
        val coords = coordsToFit()
        when {
            currentLatitude != null && currentLongitude != null -> {
                centerLat = currentLatitude
                centerLon = currentLongitude
                zoomLevel = 16.0f
            }
            coords.isNotEmpty() -> fitTo(coords)
            else -> {
                centerLat = defaultLat
                centerLon = defaultLon
                zoomLevel = 14.0f
            }
        }
    }

    // Animacja pulsowania dla bieżącej pozycji
    val infiniteTransition = rememberInfiniteTransition(label = "pulse_map")
    val pulseRingRadius by infiniteTransition.animateFloat(
        initialValue = 10f,
        targetValue = 30f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_radius"
    )
    val pulseRingAlpha by infiniteTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    val incidentIconPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    }

    // Kolory trasy zależnie od wybranego motywu
    val routeColor = when (mapTheme) {
        MapVisualTheme.LIGHT -> MapColors.route
        MapVisualTheme.CALM -> MapColors.route
        MapVisualTheme.TERRAIN -> MapColors.routeTerrain
    }
    val routeGlowColor = when (mapTheme) {
        MapVisualTheme.LIGHT -> MapColors.routeGlow
        MapVisualTheme.CALM -> MapColors.routeGlow
        MapVisualTheme.TERRAIN -> MapColors.routeTerrainGlow
    }

    BoxWithConstraints(
        modifier = modifier
            .background(mapTheme.placeholderColor)
            .testTag("tracking_map_view")
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    userInteracted = true
                    val newZoom = (zoomLevel * zoom).coerceIn(3.0f, 18.5f)

                    // Przeliczenie przesunięcia na współrzędne geograficzne
                    val centerPxX = lonToWorldPixelX(centerLon, zoomLevel.toDouble()) - pan.x
                    val centerPxY = latToWorldPixelY(centerLat, zoomLevel.toDouble()) - pan.y

                    centerLon = worldPixelXToLon(centerPxX, zoomLevel.toDouble()).coerceIn(-180.0, 180.0)
                    centerLat = worldPixelYToLat(centerPxY, zoomLevel.toDouble()).coerceIn(-85.0, 85.0)
                    zoomLevel = newZoom
                }
            }
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val topPadPx = contentPadding.calculateTopPadding().value * density
        val bottomPadPx = contentPadding.calculateBottomPadding().value * density
        // Punkt „w środku” ma być w środku widocznej części, a nie całego ekranu
        val viewLat = worldPixelYToLat(
            latToWorldPixelY(centerLat, zoomLevel.toDouble()) + (bottomPadPx - topPadPx) / 2.0, zoomLevel.toDouble()
        )
        LaunchedEffect(points.size, places.size, currentLatitude, currentLongitude, widthPx, heightPx, topPadPx, bottomPadPx) {
            visibleWidthPx = widthPx
            visibleHeightPx = heightPx - topPadPx - bottomPadPx
            if (userInteracted || !autoCenterOnCurrent) return@LaunchedEffect
            if (currentLatitude != null && currentLongitude != null) {
                centerLat = currentLatitude
                centerLon = currentLongitude
            } else {
                coordsToFit().takeIf { it.isNotEmpty() }?.let { fitTo(it) }
            }
        }

        // 1. Podkład kafelkowy mapy (OSM / Carto / Topo)
        MapTilesLayer(
            centerLat = viewLat,
            centerLon = centerLon,
            zoom = zoomLevel.toDouble(),
            widthPx = widthPx,
            heightPx = heightPx,
            mapTheme = mapTheme
        )
        if (showTraffic) {
            TrafficTilesLayer(
                key = traffic.key,
                centerLat = viewLat,
                centerLon = centerLon,
                zoom = zoomLevel.toDouble(),
                widthPx = widthPx,
                heightPx = heightPx,
                onLoaded = { trafficWorks = it }
            )
        }

        // 2. Warstwa wektorowa trasy wzdłuż ulic, punktów A/B, POI i pozycji GPS
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(points.size, places.size, stopPins.size, hazards.size, showRadarLayer, incidents, zoomLevel, viewLat, centerLon, widthPx, heightPx) {
                    detectTapGestures { tapOffset ->
                        selectedIncident = visibleIncidents.firstOrNull {
                            val dx = tapOffset.x - ((lonToWorldPixelX(it.longitude, zoomLevel.toDouble()) - lonToWorldPixelX(centerLon, zoomLevel.toDouble())) + widthPx / 2f)
                            val dy = tapOffset.y - ((latToWorldPixelY(it.latitude, zoomLevel.toDouble()) - latToWorldPixelY(viewLat, zoomLevel.toDouble())) + heightPx / 2f)
                            dx * dx + dy * dy <= (18 * density) * (18 * density)
                        }
                        if (selectedIncident != null) {
                            selectedHazard = null
                            selectedStopPin = null
                            selectedPlace = null
                            return@detectTapGestures
                        }
                        val tappedHazard = if (showRadarLayer) findTappedHazard(
                            tapOffset = tapOffset,
                            hazards = hazards,
                            centerLat = viewLat,
                            centerLon = centerLon,
                            zoom = zoomLevel.toDouble(),
                            width = widthPx,
                            height = heightPx
                        ) else null

                        if (tappedHazard != null) {
                            selectedHazard = tappedHazard
                            selectedStopPin = null
                            selectedPlace = null
                        } else {
                            val tappedStop = findTappedStopPin(
                                tapOffset = tapOffset,
                                stopPins = stopPins,
                                centerLat = viewLat,
                                centerLon = centerLon,
                                zoom = zoomLevel.toDouble(),
                                width = widthPx,
                                height = heightPx
                            )
                            if (tappedStop != null) {
                                selectedStopPin = tappedStop
                                selectedPlace = null
                                selectedHazard = null
                            } else {
                                val hitPlace = findTappedPlace(
                                    tapOffset = tapOffset,
                                    places = places,
                                    centerLat = viewLat,
                                    centerLon = centerLon,
                                    zoom = zoomLevel.toDouble(),
                                    width = widthPx,
                                    height = heightPx
                                )
                                selectedPlace = hitPlace
                                if (hitPlace == null) {
                                    selectedStopPin = null
                                    selectedHazard = null
                                }
                            }
                        }
                    }
                }
        ) {
            val z = zoomLevel.toDouble()
            val centerWorldX = lonToWorldPixelX(centerLon, z)
            val centerWorldY = latToWorldPixelY(viewLat, z)

            fun project(lat: Double, lon: Double): Offset {
                val px = (lonToWorldPixelX(lon, z) - centerWorldX) + widthPx / 2f
                val py = (latToWorldPixelY(lat, z) - centerWorldY) + heightPx / 2f
                return Offset(px.toFloat(), py.toFloat())
            }

            // Droga przed nami leży pod śladem już przejechanej trasy
            if (roadPath != null) {
                drawRoadAhead(roadPath, currentLatitude, currentLongitude, centerWorldX, centerWorldY, 256.0 * 2.0.pow(z))
            }

            // Używamy przetworzonych współrzędnych (przefiltrowanych z szumu i dopasowanych)
            val activeRoute = roadCoordinates

            // Rysowanie precyzyjnej, wiernej trasy rzeczywistej
            if (activeRoute.size >= 2) {
                val path = Path()
                val firstPt = project(activeRoute[0].latitude, activeRoute[0].longitude)
                path.moveTo(firstPt.x, firstPt.y)

                for (i in 1 until activeRoute.size) {
                    val prev = activeRoute[i - 1]
                    val curr = activeRoute[i]
                    val pt = project(curr.latitude, curr.longitude)

                    val dist = RoadSnappingEngine.calculateDistance(prev.latitude, prev.longitude, curr.latitude, curr.longitude)
                    if (dist > 350.0) {
                        // Przerwa w jeździe / brak sygnału GPS - nie rysujemy fałszywej kreski przez nieodwiedzone miejsca
                        path.moveTo(pt.x, pt.y)
                    } else {
                        path.lineTo(pt.x, pt.y)
                    }
                }

                // 1. Obwódka drogi (casing podkładu w kolorze białym/kontrastowym)
                drawPath(
                    path = path,
                    color = Color.White.copy(alpha = 0.9f),
                    style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // 2. Poświata neonowa drogi
                drawPath(
                    path = path,
                    color = routeGlowColor,
                    style = Stroke(width = 8.5f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // 3. Główna linia trasy wzdłuż ulicy
                drawPath(
                    path = path,
                    color = routeColor,
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Znacznik startowy A (zielona pinezka)
                val startPos = project(activeRoute.first().latitude, activeRoute.first().longitude)
                drawPinMarker(
                    center = startPos,
                    outerColor = Color.White,
                    innerColor = MapColors.start
                )

                // Znacznik końcowy B (czerwona pinezka)
                if (!isTrackingActive && activeRoute.size > 1) {
                    val endPos = project(activeRoute.last().latitude, activeRoute.last().longitude)
                    drawPinMarker(
                        center = endPos,
                        outerColor = Color.White,
                        innerColor = MapColors.end
                    )
                }
            } else if (points.isNotEmpty()) {
                val start = points.first()
                val singlePos = project(start.latitude, start.longitude)
                drawPinMarker(
                    center = singlePos,
                    outerColor = Color.White,
                    innerColor = MapColors.start
                )
            }

            // Zaplanowana trasa łącząca kolejne punkty docelowe
            if (showPlannedLine && roadPath == null && places.size >= 2) {
                val plannedPath = Path()
                val firstP = project(places[0].latitude, places[0].longitude)
                plannedPath.moveTo(firstP.x, firstP.y)
                for (i in 1 until places.size) {
                    val p = project(places[i].latitude, places[i].longitude)
                    plannedPath.lineTo(p.x, p.y)
                }
                drawPath(
                    path = plannedPath,
                    color = MapColors.planned,
                    style = Stroke(
                        width = 3.5f.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(20f, 15f), 0f)
                    )
                )
            }

            // Znaczniki postojów (wyróżnione customowe pinezki dla postojów > 15 min)
            val stopNumPaint = android.graphics.Paint().apply {
                color = android.graphics.Color.WHITE
                textSize = 9.5f.dp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
                isFakeBoldText = true
                isAntiAlias = true
            }

            // Linia do najbliższego punktu, pod znacznikami
            val curLat = currentLatitude ?: points.lastOrNull()?.latitude
            val curLon = currentLongitude ?: points.lastOrNull()?.longitude
            if (roadPath == null && activeTargetPlaceId != null && curLat != null && curLon != null) {
                val targetPin = stopPins.firstOrNull { it.id == activeTargetPlaceId }
                if (targetPin != null) {
                    val userPos = project(curLat, curLon)
                    val targetPos = project(targetPin.latitude, targetPin.longitude)
                    drawLine(
                        color = MapColors.toTarget,
                        start = userPos,
                        end = targetPos,
                        strokeWidth = 3.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(25f, 15f), 0f)
                    )
                }
            }
            stopPins.forEach { pin ->
                val pinPos = project(pin.latitude, pin.longitude)
                val isSelected = selectedStopPin?.id == pin.id
                val isActiveTarget = (activeTargetPlaceId != null && pin.id == activeTargetPlaceId)
                val orderIdx = places.indexOfFirst { it.id == pin.id }

                if (isActiveTarget) {
                    // Pulsujący beacon aktywnego celu nawigacji
                    drawCircle(MapColors.toTarget.copy(alpha = 0.35f), radius = 24.dp.toPx(), center = pinPos)
                    drawCircle(MapColors.toTarget, radius = 18.dp.toPx(), center = pinPos, style = Stroke(width = 3.dp.toPx()))
                }

                if (pin.isOver15Min) {
                    // Dedykowany, duży i charakterystyczny custom pin postoju > 15 minut
                    drawStopPin(
                        pinPos = pinPos,
                        durationMinutes = pin.durationMinutes,
                        isSelected = isSelected || isActiveTarget,
                        isDarkTheme = false,
                        density = density
                    )
                } else {
                    // Zwykły krótki postój / punkt POI
                    val pinRadius = if (isSelected || isActiveTarget) 12.dp.toPx() else 9.5f.dp.toPx()
                    val done = pin.id in donePlaceIds
                    val missed = pin.id in missedPlaceIds
                    val pinColor = when {
                        missed -> MapColors.end
                        done || pin.arrivalTimestamp > 0L -> MapColors.routeStopVisited
                        isActiveTarget -> MapColors.activeTarget
                        else -> MapColors.stopNumber
                    }
                    drawCircle(Color.White, radius = pinRadius + 2.dp.toPx(), center = pinPos)
                    drawCircle(pinColor, radius = pinRadius, center = pinPos)
                    if (orderIdx >= 0) {
                        val numStr = if (missed) "✕" else if (done) "✓" else "${orderIdx + 1}"
                        val fm = stopNumPaint.fontMetrics
                        val textY = pinPos.y - (fm.ascent + fm.descent) / 2f
                        drawContext.canvas.nativeCanvas.drawText(numStr, pinPos.x, textY, stopNumPaint)
                    } else {
                        drawCircle(Color.White, radius = pinRadius * 0.4f, center = pinPos)
                    }
                }
            }

            // Warstwa fotoradarów i ostrzeżeń drogowych
            if (showRadarLayer && hazards.isNotEmpty()) {
                val speedSignPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.BLACK
                    textSize = 10.dp.toPx()
                    textAlign = android.graphics.Paint.Align.CENTER
                    isFakeBoldText = true
                    isAntiAlias = true
                }

                hazards.forEach { h ->
                    val hPos = project(h.latitude, h.longitude)
                    if (hPos.x >= -40f && hPos.x <= widthPx + 40f && hPos.y >= -40f && hPos.y <= heightPx + 40f) {
                        val isSelected = selectedHazard?.id == h.id
                        val r = if (isSelected) 17.dp.toPx() else 13.dp.toPx()

                        if (h.isSpeedCamera) {
                            drawCircle(Color.White, radius = r, center = hPos)
                            drawCircle(HazardColors.speedCamera, radius = r, center = hPos, style = Stroke(width = 3.dp.toPx()))
                            val limitText = if (h.type == "AVERAGE_SPEED_ZONE") "OPP" else "${h.speedLimit ?: 50}"
                            val fm = speedSignPaint.fontMetrics
                            val textY = hPos.y - (fm.ascent + fm.descent) / 2f
                            drawContext.canvas.nativeCanvas.drawText(limitText, hPos.x, textY, speedSignPaint)
                        } else {
                            val dotColor = HazardColors.forType(h.type)
                            drawCircle(Color.White, radius = r + 2.dp.toPx(), center = hPos)
                            drawCircle(dotColor, radius = r, center = hPos)
                            drawCircle(Color.White, radius = r * 0.45f, center = hPos)
                        }
                    }
                }
            }

            // Wypadki, roboty i zamknięte drogi
            visibleIncidents.sortedBy { it.kind.major }.forEach { incident ->
                val pos = project(incident.latitude, incident.longitude)
                if (pos.x in -40f..(widthPx + 40f) && pos.y in -40f..(heightPx + 40f)) {
                    val r = (if (selectedIncident?.id == incident.id) 15 else 12).dp.toPx()
                    drawCircle(Color.White, radius = r + 2.dp.toPx(), center = pos)
                    drawCircle(HazardColors.forIncident(incident.kind), radius = r, center = pos)
                    com.example.androidauto.AutoDesign.drawIcon(
                        drawContext.canvas.nativeCanvas, incidentIcon(incident.kind), pos.x, pos.y, r * 1.4f, incidentIconPaint
                    )
                }
            }

            // Bieżąca pozycja
            if (curLat != null && curLon != null) {
                val curPos = project(curLat, curLon)

                if (isTrackingActive) {
                    // Pulsująca fala radaru
                    drawCircle(
                        color = routeColor.copy(alpha = pulseRingAlpha),
                        radius = pulseRingRadius.dp.toPx(),
                        center = curPos
                    )
                }

                drawCircle(MapColors.locationAccuracy, radius = 22.dp.toPx(), center = curPos)
                if (isTrackingActive && currentBearing != 0f) {
                    // W ruchu: strzałka obrócona w kierunku jazdy
                    rotate(degrees = currentBearing, pivot = curPos) {
                        val r = 15.dp.toPx()
                        val arrow = Path().apply {
                            moveTo(curPos.x, curPos.y - r)
                            lineTo(curPos.x + r * 0.78f, curPos.y + r * 0.82f)
                            lineTo(curPos.x, curPos.y + r * 0.42f)
                            lineTo(curPos.x - r * 0.78f, curPos.y + r * 0.82f)
                            close()
                        }
                        drawPath(arrow, Color.White, style = Stroke(width = 6.dp.toPx(), join = StrokeJoin.Round))
                        drawPath(arrow, MapColors.location)
                    }
                } else {
                    drawCircle(Color.White, radius = 10.dp.toPx(), center = curPos)
                    drawCircle(if (isTrackingActive) MapColors.location else MapColors.idleLocation, radius = 7.dp.toPx(), center = curPos)
                }
            }

            // Podziałka skali odległości
            drawDynamicScaleBar(heightPx - bottomPadPx, zoomLevel.toDouble(), viewLat)
        }

        // Przyciski trzymają się widocznej części mapy (między górnym elementem a panelem)
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            val visibleHeight = this@BoxWithConstraints.maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding()
            val small = visibleHeight < 330.dp
            val buttonSize = if (small) 40.dp else 46.dp

            Column(
                Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (small) 6.dp else 10.dp)
            ) {
                // Korki na żywo: bez klucza TomTom otwiera ustawienia, z kluczem włącza i wyłącza warstwę
                if (liveTraffic) {
                    MapControlButton(
                        icon = Icons.Default.Traffic,
                        contentDescription = if (showTraffic) "Korki: WŁ" else "Korki: WYŁ",
                        active = showTraffic,
                        size = buttonSize,
                        onClick = {
                            if (traffic.hasKey) com.example.data.traffic.TrafficSettings.setShowOnMap(context, !traffic.showOnMap)
                            else showTrafficDialog = true
                        },
                        modifier = Modifier.testTag("map_traffic_button")
                    )
                }
                if (liveTraffic || hazards.isNotEmpty()) {
                    MapControlButton(
                        icon = Icons.Default.CameraAlt,
                        contentDescription = if (showRadarLayer) "Fotoradary: WŁ" else "Fotoradary: WYŁ",
                        active = showRadarLayer,
                        size = buttonSize,
                        onClick = { showRadarLayer = !showRadarLayer }
                    )
                }
                Box {
                    var menu by remember { mutableStateOf(false) }
                    MapControlButton(
                        icon = Icons.Default.Layers,
                        contentDescription = "Wygląd mapy",
                        size = buttonSize,
                        onClick = { menu = true },
                        modifier = Modifier.testTag("map_layers_button")
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        // TomTom zastępuje oba zwykłe style, więc zostaje on i teren
                        MapVisualTheme.entries.filterNot { tomTomMap && it == MapVisualTheme.CALM }.forEach { option ->
                            val selected = option == mapTheme || (tomTomMap && option == MapVisualTheme.LIGHT && mapTheme == MapVisualTheme.CALM)
                            DropdownMenuItem(
                                text = { Text(if (tomTomMap && option == MapVisualTheme.LIGHT) "Mapa TomTom" else "Mapa ${option.label.lowercase()}") },
                                leadingIcon = {
                                    Icon(if (option == MapVisualTheme.TERRAIN) Icons.Default.Terrain else Icons.Default.Map, contentDescription = null)
                                },
                                trailingIcon = if (selected) { { Icon(Icons.Default.Check, contentDescription = "Wybrana") } } else null,
                                onClick = { mapTheme = option; menu = false }
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.appColors.cardBorder)
                        DropdownMenuItem(
                            text = { Text("Dopasuj ślad do ulic") },
                            leadingIcon = { Icon(Icons.Default.Route, contentDescription = null) },
                            trailingIcon = if (snapToRoads) { { Icon(Icons.Default.Check, contentDescription = "Włączone") } } else null,
                            onClick = { snapToRoads = !snapToRoads; menu = false }
                        )
                        if (stopsOver15Min.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Pokaż postoje dłuższe niż 15 min (${stopsOver15Min.size})") },
                                leadingIcon = { Icon(Icons.Default.Timer, contentDescription = null) },
                                onClick = { cycleThroughStops() }
                            )
                        }
                        if (liveTraffic) {
                            DropdownMenuItem(
                                text = { Text("Ustawienia TomTom") },
                                leadingIcon = { Icon(Icons.Default.Traffic, contentDescription = null) },
                                onClick = { menu = false; showTrafficDialog = true }
                            )
                        }
                    }
                }
                startControls(buttonSize)
            }

            if (speedBubble != null && visibleHeight >= 270.dp) {
                Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 26.dp)) { speedBubble() }
            }

            Column(
                Modifier.align(Alignment.BottomEnd).fillMaxHeight().padding(end = 12.dp, top = 12.dp, bottom = 26.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom)
            ) {
                if (endBar != null) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.TopEnd) { endBar(Modifier) }
                }
                // Przybliżanie w jednym przycisku, żeby na mapie zostało więcej miejsca
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, shadowElevation = 4.dp) {
                    Column(Modifier.width(buttonSize)) {
                        IconButton(
                            onClick = { userInteracted = true; zoomLevel = (zoomLevel + 1.0f).coerceAtMost(18.0f) },
                            modifier = Modifier.size(buttonSize)
                        ) { Icon(Icons.Default.Add, contentDescription = "Przybliż") }
                        IconButton(
                            onClick = { userInteracted = true; zoomLevel = (zoomLevel - 1.0f).coerceAtLeast(3.0f) },
                            modifier = Modifier.size(buttonSize)
                        ) { Icon(Icons.Default.Remove, contentDescription = "Oddal") }
                    }
                }
                MapControlButton(
                    icon = if (isTrackingActive) Icons.Default.MyLocation else Icons.Default.CenterFocusStrong,
                    contentDescription = "Centruj trasę / pozycję",
                    size = buttonSize,
                    onClick = { centerOnRouteOrCurrent() }
                )
            }

            // Wymagane przez licencję ODbL oznaczenie źródła danych mapy
            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MapAttribution(mapTheme = mapTheme)
                if (liveTraffic && traffic.hasKey) TrafficBadge(visible = showTraffic, working = trafficWorks, onClick = { showTrafficDialog = true })
            }
        }
        if (showTrafficDialog) TrafficSettingsDialog(onDismiss = { showTrafficDialog = false })

        selectedIncident?.let { incident ->
            IncidentAheadCard(
                ahead = com.example.data.traffic.IncidentAhead(incident, 0.0),
                onDismiss = { selectedIncident = null },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = contentPadding.calculateBottomPadding())
                    .padding(start = 12.dp, bottom = 26.dp, end = 66.dp)
            )
        }

        // Dymek / karta klikniętego postoju (w szczególności > 15 min) lub punktu POI
        AnimatedVisibility(
            visible = selectedStopPin != null || selectedPlace != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = contentPadding.calculateBottomPadding())
                .padding(start = 12.dp, bottom = 26.dp, end = 66.dp)
        ) {
            val stopPin = selectedStopPin
            if (stopPin != null) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    modifier = Modifier.fillMaxWidth(0.92f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Badge statusu postoju
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (stopPin.isOver15Min) MapColors.longStopContainer else MapColors.stopContainer,
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (stopPin.isOver15Min) MapColors.longStopBorder else MapColors.stopBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Timer,
                                        contentDescription = null,
                                        tint = if (stopPin.isOver15Min) MapColors.longStop else MapColors.stop,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (stopPin.isOver15Min) "Postój dłuższy niż 15 min (${stopPin.durationMinutes} min)" else "Punkt trasy",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 10.sp,
                                        color = if (stopPin.isOver15Min) MapColors.longStopText else MapColors.stopText
                                    )
                                }
                            }

                            IconButton(
                                onClick = { selectedStopPin = null },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Zamknij",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = stopPin.placeName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )

                        if (!stopPin.addressDetails.isNullOrBlank()) {
                            Text(
                                text = stopPin.addressDetails,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.5.sp,
                                maxLines = 1
                            )
                        }

                        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
                        val arrival = timeFormat.format(Date(stopPin.arrivalTimestamp))
                        val departure = timeFormat.format(Date(stopPin.departureTimestamp))
                        Text(
                            text = when {
                                stopPin.arrivalTimestamp <= 0L -> "Jeszcze nieodwiedzony"
                                stopPin.arrivalTimestamp == stopPin.departureTimestamp -> "🕒 Godz. $arrival"
                                else -> "🕒 Godz. $arrival – $departure • ${stopPin.durationMinutes} min"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 3.dp)
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Przycisk edycji własnej etykiety
                            Button(
                                onClick = { showRenameDialogForPin = stopPin },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Edytuj etykietę", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }

                            // Przycisk przybliżenia do postoju
                            OutlinedButton(
                                onClick = {
                                    userInteracted = true
                                    centerLat = stopPin.latitude
                                    centerLon = stopPin.longitude
                                    zoomLevel = 16.5f
                                },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ZoomIn,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Przybliż", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            } else if (selectedPlace != null) {
                selectedPlace?.let { place ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(MapColors.place.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Place,
                                    contentDescription = null,
                                    tint = MapColors.place,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Text(
                                    text = place.placeName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
                                val arrival = timeFormat.format(Date(place.arrivalTimestamp))
                                Text(
                                    text = if (place.arrivalTimestamp <= 0L) "Jeszcze nieodwiedzony" else "Godz. $arrival • ${place.durationMinutes} min",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 11.sp
                                )
                            }

                            IconButton(
                                onClick = { selectedPlace = null },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Zamknij",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Karta klikniętego fotoradaru lub zgłoszenia
        AnimatedVisibility(
            visible = selectedHazard != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = contentPadding.calculateBottomPadding())
                .padding(start = 12.dp, bottom = 26.dp, end = 66.dp)
        ) {
            selectedHazard?.let { h ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                    modifier = Modifier.fillMaxWidth(0.92f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (h.speedLimit != null) {
                                    EuropeanSpeedLimitSign(speedLimit = h.speedLimit, sizeDp = 34)
                                }
                                Column {
                                    Text(
                                        text = h.displayLabel,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (h.isUserReported) "Zgłoszenie użytkownika" else "Baza CANARD",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = { selectedHazard = null }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Zamknij")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = h.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Okno dialogowe edycji własnej etykiety znacznika postoju
        showRenameDialogForPin?.let { pin ->
            var tempName by remember(pin.id) { mutableStateOf(pin.placeName) }
            AlertDialog(
                onDismissRequest = { showRenameDialogForPin = null },
                title = { Text("Własna etykieta postoju") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Wprowadź własną nazwę dla tego znacznika postoju (${pin.durationMinutes} min):",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedTextField(
                            value = tempName,
                            onValueChange = { tempName = it },
                            label = { Text("Nazwa znacznika") },
                            placeholder = { Text("np. Spotkanie z klientem, Magazyn, Obiad") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val newName = tempName.trim()
                            if (newName.isNotBlank()) {
                                customTitles = customTitles + (pin.id to newName)
                                onUpdatePlaceName?.invoke(pin.id, newName)
                                if (selectedStopPin?.id == pin.id) {
                                    selectedStopPin = selectedStopPin?.copy(placeName = newName)
                                }
                            }
                            showRenameDialogForPin = null
                        }
                    ) {
                        Text("Zapisz")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRenameDialogForPin = null }) {
                        Text("Anuluj")
                    }
                }
            )
        }
    }
}

/**
 * Podkład mapy (Web Mercator): TomTom, gdy użytkownik wkleił swój klucz, inaczej OpenStreetMap.
 * Mapa terenowa jest zawsze z OpenTopoMap.
 */
@Composable
internal fun MapTilesLayer(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float,
    mapTheme: MapVisualTheme,
    tileStyle: com.example.data.location.MapProvider.Style = mapTheme.providerStyle,
    tileFilter: androidx.compose.ui.graphics.ColorFilter? =
        if (mapTheme == MapVisualTheme.CALM && !com.example.data.location.MapProvider.usesMapTiler) CalmMapColorFilter else null
) {
    val tomTom = rememberTomTomSource()
    if (tomTom != null && tileStyle != com.example.data.location.MapProvider.Style.TERRAIN) {
        TomTomMapLayer(tomTom, centerLat, centerLon, zoom, widthPx, heightPx)
        return
    }
    val context = LocalContext.current
    val intZoom = floor(zoom).toInt().coerceIn(0, 18)
    val scaleFactor = (2.0.pow(zoom - intZoom)).toFloat()

    val centerWorldX = lonToWorldPixelX(centerLon, intZoom.toDouble())
    val centerWorldY = latToWorldPixelY(centerLat, intZoom.toDouble())

    // Wyznaczanie zakresu widocznych kafelków
    val minTileX = floor((centerWorldX - (widthPx / 2f) / scaleFactor) / 256.0).toInt()
    val maxTileX = floor((centerWorldX + (widthPx / 2f) / scaleFactor) / 256.0).toInt()
    val minTileY = floor((centerWorldY - (heightPx / 2f) / scaleFactor) / 256.0).toInt()
    val maxTileY = floor((centerWorldY + (heightPx / 2f) / scaleFactor) / 256.0).toInt()

    val maxTileIndex = (1 shl intZoom) - 1

    Box(modifier = Modifier.fillMaxSize()) {
        for (tileX in minTileX..maxTileX) {
            val normalizedTileX = ((tileX % (maxTileIndex + 1)) + (maxTileIndex + 1)) % (maxTileIndex + 1)
            for (tileY in minTileY..maxTileY) {
                if (tileY in 0..maxTileIndex) {
                    val tileScreenX = ((tileX * 256.0 - centerWorldX) * scaleFactor + widthPx / 2f).toInt()
                    val tileScreenY = ((tileY * 256.0 - centerWorldY) * scaleFactor + heightPx / 2f).toInt()

                    val tileUrl = com.example.data.location.MapProvider.tileUrl(
                        style = tileStyle,
                        zoom = intZoom,
                        x = normalizedTileX,
                        y = tileY
                    )

                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(tileUrl)
                            .addHeader("User-Agent", com.example.data.location.ReverseGeocoder.USER_AGENT)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        // Tryb ciemny: zwykłe kafelki OSM przyciemniane w aplikacji (bez zewnętrznych, płatnych serwerów)
                        colorFilter = tileFilter,
                        modifier = Modifier
                            .offset { IntOffset(tileScreenX, tileScreenY) }
                            .size((256 * scaleFactor).dp / LocalDensity.current.density)
                    )
                }
            }
        }
    }
}

/**
 * Podpis źródła mapy. Kliknięcie otwiera stronę z informacją o licencji.
 */
@Composable
internal fun MapAttribution(mapTheme: MapVisualTheme, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val tomTom = rememberTomTomSource()?.takeIf { mapTheme != MapVisualTheme.TERRAIN }
    val text = tomTom?.attribution ?: com.example.data.location.MapProvider.attribution(mapTheme.providerStyle)
    Text(
        text = text,
        fontSize = 9.sp,
        color = MapColors.scaleBar,
        // Mapa jest zawsze jasna, więc podpis też
        modifier = modifier
            .background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
            .clickable {
                try {
                    context.startActivity(
                        android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(tomTom?.attributionUrl ?: com.example.data.location.MapProvider.attributionUrl)
                        )
                    )
                } catch (_: Exception) {
                }
            }
            .padding(horizontal = 4.dp, vertical = 1.dp)
    )
}

/**
 * Podziałka z okrągłą odległością (np. 200 m), najdłuższą, jaka mieści się w ok. 70 dp.
 */
private fun DrawScope.drawDynamicScaleBar(bottomPx: Float, zoom: Double, centerLat: Double) {
    val metersPerPixel = (156543.03392 * cos(Math.toRadians(centerLat))) / 2.0.pow(zoom)
    val meters = roundScaleMeters(metersPerPixel * 70.dp.toPx())
    val widthPx = (meters / metersPerPixel).toFloat()
    val startX = 14.dp.toPx()
    val y = bottomPx - 11.dp.toPx()
    val stroke = 2.dp.toPx()
    val tick = 3.5.dp.toPx()
    val barColor = MapColors.scaleBar

    drawLine(Color.White.copy(alpha = 0.8f), Offset(startX, y), Offset(startX + widthPx, y), strokeWidth = stroke + 2.dp.toPx())
    drawLine(barColor, Offset(startX, y), Offset(startX + widthPx, y), strokeWidth = stroke)
    drawLine(barColor, Offset(startX, y - tick), Offset(startX, y + tick), strokeWidth = stroke)
    drawLine(barColor, Offset(startX + widthPx, y - tick), Offset(startX + widthPx, y + tick), strokeWidth = stroke)

    val label = if (meters >= 1000) "${(meters / 1000).toInt()} km" else "${meters.toInt()} m"
    val paint = android.graphics.Paint().apply {
        isAntiAlias = true
        textSize = 10.dp.toPx()
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    val textX = startX + widthPx + 6.dp.toPx()
    val textY = y + 3.5.dp.toPx()
    paint.style = android.graphics.Paint.Style.STROKE
    paint.strokeWidth = 3.dp.toPx()
    paint.color = android.graphics.Color.WHITE
    drawContext.canvas.nativeCanvas.drawText(label, textX, textY, paint)
    paint.style = android.graphics.Paint.Style.FILL
    paint.color = barColor.toArgb()
    drawContext.canvas.nativeCanvas.drawText(label, textX, textY, paint)
}

/** Największa z wartości 1, 2, 5 × 10ⁿ nie większa od [maxMeters]. */
internal fun roundScaleMeters(maxMeters: Double): Double {
    val power = 10.0.pow(kotlin.math.floor(kotlin.math.log10(maxMeters)))
    return power * when {
        maxMeters >= 5 * power -> 5
        maxMeters >= 2 * power -> 2
        else -> 1
    }
}

/**
 * Rysuje pinezkę A / B z obwódką.
 */
private fun DrawScope.drawPinMarker(center: Offset, outerColor: Color, innerColor: Color) {
    drawCircle(outerColor, radius = 9.dp.toPx(), center = center)
    drawCircle(innerColor, radius = 7.dp.toPx(), center = center)
    drawCircle(Color.White, radius = 2.5.dp.toPx(), center = center)
}

/**
 * Wykrywa kliknięty punkt POI.
 */
private fun findTappedPlace(
    tapOffset: Offset,
    places: List<PlaceEntity>,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    width: Float,
    height: Float
): PlaceEntity? {
    if (places.isEmpty()) return null

    val centerWorldX = lonToWorldPixelX(centerLon, zoom)
    val centerWorldY = latToWorldPixelY(centerLat, zoom)
    val hitRadiusSq = 32f * 32f

    for (pl in places) {
        val px = (lonToWorldPixelX(pl.longitude, zoom) - centerWorldX) + width / 2f
        val py = (latToWorldPixelY(pl.latitude, zoom) - centerWorldY) + height / 2f

        val dx = tapOffset.x - px.toFloat()
        val dy = tapOffset.y - py.toFloat()
        if ((dx * dx + dy * dy) <= hitRadiusSq) {
            return pl
        }
    }
    return null
}

/**
 * Wykrywa kliknięty znacznik postoju (>15 min).
 */
private fun findTappedStopPin(
    tapOffset: Offset,
    stopPins: List<CustomStopPin>,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    width: Float,
    height: Float
): CustomStopPin? {
    if (stopPins.isEmpty()) return null

    val centerWorldX = lonToWorldPixelX(centerLon, zoom)
    val centerWorldY = latToWorldPixelY(centerLat, zoom)
    val hitRadiusSq = 38f * 38f

    for (pin in stopPins) {
        val px = (lonToWorldPixelX(pin.longitude, zoom) - centerWorldX) + width / 2f
        val py = (latToWorldPixelY(pin.latitude, zoom) - centerWorldY) + height / 2f

        val dx = tapOffset.x - px.toFloat()
        val dyTip = tapOffset.y - py.toFloat()
        val dyHead = tapOffset.y - (py.toFloat() - 26f)

        if ((dx * dx + dyTip * dyTip) <= hitRadiusSq || (dx * dx + dyHead * dyHead) <= hitRadiusSq) {
            return pin
        }
    }
    return null
}

/** Droga przed nami: do najbliższego punktu wyraźna, dalej cieńsza i jaśniejsza. Zaczyna się od auta. */
private fun DrawScope.drawRoadAhead(
    road: com.example.data.traffic.RoadPath, lat: Double?, lon: Double?, centerX: Double, centerY: Double, worldSize: Double
) {
    fun at(i: Int) = Offset(
        (road.mapX[i] * worldSize - centerX).toFloat() + size.width / 2f,
        (road.mapY[i] * worldSize - centerY).toFloat() + size.height / 2f
    )
    fun line(first: Int, last: Int, start: Offset? = null) = Path().apply {
        var previous = start ?: at(first)
        moveTo(previous.x, previous.y)
        for (i in first..last) {
            val p = at(i)
            // Punkty zlewające się na ekranie nie są potrzebne
            if (i < last && (p - previous).getDistanceSquared() < 9f) continue
            lineTo(p.x, p.y)
            previous = p
        }
    }
    val match = if (lat != null && lon != null) road.match(lat, lon)?.takeIf { it.offMeters <= 60.0 } else null
    val first = ((match?.segment ?: -1) + 1).coerceAtMost(road.nextStopIndex)
    val car = if (match != null) Offset(
        ((lon!! + 180.0) / 360.0 * worldSize - centerX).toFloat() + size.width / 2f,
        (latToWorldPixelY(lat!!, 0.0) / 256.0 * worldSize - centerY).toFloat() + size.height / 2f
    ) else null
    if (road.nextStopIndex < road.points.lastIndex) {
        val later = line(road.nextStopIndex, road.points.lastIndex)
        drawPath(later, Color.White.copy(alpha = 0.7f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(later, MapColors.roadLater, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    val next = line(first, road.nextStopIndex, car)
    drawPath(next, Color.White, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(next, MapColors.roadAhead, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * Wykrywa kliknięty fotoradar lub zgłoszenie drogowe.
 */
private fun findTappedHazard(
    tapOffset: Offset,
    hazards: List<RoadHazardEntity>,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    width: Float,
    height: Float
): RoadHazardEntity? {
    if (hazards.isEmpty()) return null

    val centerWorldX = lonToWorldPixelX(centerLon, zoom)
    val centerWorldY = latToWorldPixelY(centerLat, zoom)
    val hitRadiusSq = 36f * 36f

    for (h in hazards) {
        val px = (lonToWorldPixelX(h.longitude, zoom) - centerWorldX) + width / 2f
        val py = (latToWorldPixelY(h.latitude, zoom) - centerWorldY) + height / 2f

        val dx = tapOffset.x - px.toFloat()
        val dy = tapOffset.y - py.toFloat()

        if ((dx * dx + dy * dy) <= hitRadiusSq) {
            return h
        }
    }
    return null
}

/**
 * Rysuje charakterystyczny, profesjonalny znacznik (pin) dla postoju powyżej 15 minut.
 * Zawiera cień, igłę, główkę z symbolem pauzy/czasomierza oraz plakietkę z czasem postoju.
 */
private fun DrawScope.drawStopPin(
    pinPos: Offset,
    durationMinutes: Long,
    isSelected: Boolean,
    isDarkTheme: Boolean,
    density: Float
) {
    val pinHeight = if (isSelected) 34.dp.toPx() else 28.dp.toPx()
    val pinHeadRadius = if (isSelected) 14.dp.toPx() else 12.dp.toPx()
    val headCenterY = pinPos.y - pinHeight
    val headCenter = Offset(pinPos.x, headCenterY)

    // 1. Cień na ziemi
    drawOval(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(pinPos.x - 10.dp.toPx(), pinPos.y - 3.dp.toPx()),
        size = androidx.compose.ui.geometry.Size(20.dp.toPx(), 6.dp.toPx())
    )

    // 2. Poświata selekcji (gdy użytkownik kliknie pin)
    if (isSelected) {
        drawCircle(
            color = MapColors.waypoint.copy(alpha = 0.35f),
            radius = pinHeadRadius + 8.dp.toPx(),
            center = headCenter
        )
    }

    // 3. Kształt igły/łezki pinezki wskazującej dokładny punkt na mapie
    val pinPath = Path().apply {
        moveTo(pinPos.x, pinPos.y)
        lineTo(headCenter.x - pinHeadRadius * 0.82f, headCenter.y + pinHeadRadius * 0.35f)
        lineTo(headCenter.x + pinHeadRadius * 0.82f, headCenter.y + pinHeadRadius * 0.35f)
        close()
    }
    val pinColor = if (isSelected) MapColors.waypointSelected else MapColors.waypoint
    drawPath(pinPath, color = pinColor)

    // 4. Główka pinezki
    drawCircle(Color.White, radius = pinHeadRadius + 2.dp.toPx(), center = headCenter)
    drawCircle(pinColor, radius = pinHeadRadius, center = headCenter)

    // 5. Wewnętrzny biały dysk
    val innerRadius = pinHeadRadius * 0.62f
    drawCircle(Color.White, radius = innerRadius, center = headCenter)

    // 6. Symbol pauzy / zatrzymania (dwie pionowe kreski)
    val barW = 2.dp.toPx()
    val barH = innerRadius * 0.9f
    drawRoundRect(
        color = pinColor,
        topLeft = Offset(headCenter.x - barW - 1.5.dp.toPx(), headCenter.y - barH / 2f),
        size = androidx.compose.ui.geometry.Size(barW, barH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )
    drawRoundRect(
        color = pinColor,
        topLeft = Offset(headCenter.x + 1.5.dp.toPx(), headCenter.y - barH / 2f),
        size = androidx.compose.ui.geometry.Size(barW, barH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx(), 1.dp.toPx())
    )

    // 7. Plakietka z czasem trwania postoju (np. "18m", "45m", "1h 20m")
    val durationText = if (durationMinutes >= 60) {
        "${durationMinutes / 60}h ${durationMinutes % 60}m"
    } else {
        "${durationMinutes}m"
    }

    val paint = android.graphics.Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 10f * density
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        textAlign = android.graphics.Paint.Align.CENTER
        isAntiAlias = true
    }

    val textWidth = paint.measureText(durationText)
    val badgeW = textWidth + 12.dp.toPx()
    val badgeH = 16.dp.toPx()
    val badgeTop = headCenter.y - pinHeadRadius - badgeH - 3.dp.toPx()
    val badgeLeft = headCenter.x - badgeW / 2f

    // Tło plakietki
    drawRoundRect(
        color = if (isSelected) MapColors.waypointSelectedText else MapColors.waypointText,
        topLeft = Offset(badgeLeft, badgeTop),
        size = androidx.compose.ui.geometry.Size(badgeW, badgeH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
    )
    // Obwódka plakietki
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(badgeLeft, badgeTop),
        size = androidx.compose.ui.geometry.Size(badgeW, badgeH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )

    // Napis czasu
    val fontMetrics = paint.fontMetrics
    val textY = badgeTop + (badgeH - (fontMetrics.ascent + fontMetrics.descent)) / 2f
    drawContext.canvas.nativeCanvas.drawText(
        durationText,
        headCenter.x,
        textY,
        paint
    )
}

/**
 * Oblicza odległość w metrach między dwiema współrzędnymi GPS.
 */
private fun calculateDistMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
    return 6371000.0 * c
}

/**
 * Ekstrahuje i przygotowuje listę znaczników postojów na mapie, łącząc zarejestrowane miejsca
 * z bazy danych oraz wykryte klastry stacjonarne z surowych punktów GPS.
 */
fun extractStopPins(
    places: List<PlaceEntity>,
    points: List<LocationPointEntity>,
    customOverrides: Map<Long, String>
): List<CustomStopPin> {
    val result = mutableListOf<CustomStopPin>()
    val registeredCoords = mutableListOf<Pair<Double, Double>>()

    // 1. Zarejestrowane miejsca z bazy danych
    for (pl in places) {
        val overrideName = customOverrides[pl.id] ?: pl.placeName
        val isOver15 = pl.durationMinutes >= 15
        result.add(
            CustomStopPin(
                id = pl.id,
                latitude = pl.latitude,
                longitude = pl.longitude,
                arrivalTimestamp = pl.arrivalTimestamp,
                departureTimestamp = pl.departureTimestamp,
                durationMinutes = pl.durationMinutes,
                placeName = overrideName,
                addressDetails = pl.addressDetails ?: "Współrzędne: ${String.format(Locale.US, "%.4f, %.4f", pl.latitude, pl.longitude)}",
                isOver15Min = isOver15
            )
        )
        registeredCoords.add(Pair(pl.latitude, pl.longitude))
    }

    // 2. Klastry stacjonarne z punktów GPS (gdy postój trwa na żywo lub w sesji przed zakończeniem)
    if (points.size >= 2) {
        val sorted = points.sortedBy { it.timestamp }
        var clusterStart = 0
        var virtualId = 900000L

        for (i in 1 until sorted.size) {
            val startPt = sorted[clusterStart]
            val curPt = sorted[i]
            val dist = calculateDistMeters(startPt.latitude, startPt.longitude, curPt.latitude, curPt.longitude)

            if (dist > 75.0) {
                val durationMs = sorted[i - 1].timestamp - startPt.timestamp
                val durationMin = durationMs / (60 * 1000L)
                if (durationMin >= 15) {
                    val sub = sorted.subList(clusterStart, i)
                    val avgLat = sub.map { it.latitude }.average()
                    val avgLon = sub.map { it.longitude }.average()
                    val isAlreadyNear = registeredCoords.any {
                        calculateDistMeters(it.first, it.second, avgLat, avgLon) < 120.0
                    }
                    if (!isAlreadyNear) {
                        virtualId++
                        val name = customOverrides[virtualId] ?: "Długi postój (${durationMin} min)"
                        result.add(
                            CustomStopPin(
                                id = virtualId,
                                latitude = avgLat,
                                longitude = avgLon,
                                arrivalTimestamp = startPt.timestamp,
                                departureTimestamp = sorted[i - 1].timestamp,
                                durationMinutes = durationMin,
                                placeName = name,
                                addressDetails = "Współrzędne: ${String.format(Locale.US, "%.4f, %.4f", avgLat, avgLon)}",
                                isOver15Min = true
                            )
                        )
                        registeredCoords.add(Pair(avgLat, avgLon))
                    }
                }
                clusterStart = i
            }
        }

        // Końcowy segment postoju (np. aktualnie trwający postój na trasie)
        if (clusterStart < sorted.size) {
            val startPt = sorted[clusterStart]
            val lastPt = sorted.last()
            val durationMs = lastPt.timestamp - startPt.timestamp
            val durationMin = durationMs / (60 * 1000L)
            if (durationMin >= 15) {
                val sub = sorted.subList(clusterStart, sorted.size)
                val avgLat = sub.map { it.latitude }.average()
                val avgLon = sub.map { it.longitude }.average()
                val isAlreadyNear = registeredCoords.any {
                    calculateDistMeters(it.first, it.second, avgLat, avgLon) < 120.0
                }
                if (!isAlreadyNear) {
                    virtualId++
                    val name = customOverrides[virtualId] ?: "Bieżący postój (${durationMin} min)"
                    result.add(
                        CustomStopPin(
                            id = virtualId,
                            latitude = avgLat,
                            longitude = avgLon,
                            arrivalTimestamp = startPt.timestamp,
                            departureTimestamp = lastPt.timestamp,
                            durationMinutes = durationMin,
                            placeName = name,
                            addressDetails = "Współrzędne: ${String.format(Locale.US, "%.4f, %.4f", avgLat, avgLon)}",
                            isOver15Min = true
                        )
                    )
                }
            }
        }
    }

    return result
}

// -------------------------------------------------------------
// Matematyka Web Mercator (EPSG:3857) dla kafelków mapowych
// -------------------------------------------------------------

internal fun lonToWorldPixelX(lon: Double, zoom: Double): Double {
    return (lon + 180.0) / 360.0 * 256.0 * 2.0.pow(zoom)
}

internal fun latToWorldPixelY(lat: Double, zoom: Double): Double {
    val sinLat = sin(Math.toRadians(lat)).coerceIn(-0.9999, 0.9999)
    val y = 0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)
    return y * 256.0 * 2.0.pow(zoom)
}

internal fun worldPixelXToLon(px: Double, zoom: Double): Double {
    return px / (256.0 * 2.0.pow(zoom)) * 360.0 - 180.0
}

internal fun worldPixelYToLat(py: Double, zoom: Double): Double {
    val y = py / (256.0 * 2.0.pow(zoom))
    val n = PI - 2.0 * PI * y
    return Math.toDegrees(kotlin.math.atan(kotlin.math.sinh(n)))
}


/** Kolor tła mapy, zanim wczytają się kafelki (jasny jak sama mapa, także w trybie ciemnym). */
internal val MapVisualTheme.placeholderColor: Color
    get() = if (this == MapVisualTheme.TERRAIN) MapColors.placeholderTerrain else MapColors.placeholder

/** Rodzaj podkładu u dostawcy map. */
internal val MapVisualTheme.providerStyle: com.example.data.location.MapProvider.Style
    get() = when (this) {
        MapVisualTheme.LIGHT -> com.example.data.location.MapProvider.Style.STREETS
        MapVisualTheme.CALM -> com.example.data.location.MapProvider.Style.CALM
        MapVisualTheme.TERRAIN -> com.example.data.location.MapProvider.Style.TERRAIN
    }

/**
 * Filtr "spokojnej mapy" dla kafelków OSM bez klucza MapTiler: mniej nasycone kolory
 * i rozjaśnienie, żeby znaczniki osób wyraźnie odcinały się od podkładu.
 */
internal val CalmMapColorFilter: androidx.compose.ui.graphics.ColorFilter by lazy {
    val sat = 0.35f
    val lr = 0.2126f * (1 - sat); val lg = 0.7152f * (1 - sat); val lb = 0.0722f * (1 - sat)
    val k = 0.80f            // ile zostaje z oryginału
    val lift = 255f * 0.20f  // rozjaśnienie w stronę bieli
    androidx.compose.ui.graphics.ColorFilter.colorMatrix(
        androidx.compose.ui.graphics.ColorMatrix(
            floatArrayOf(
                k * (lr + sat), k * lg, k * lb, 0f, lift,
                k * lr, k * (lg + sat), k * lb, 0f, lift,
                k * lr, k * lg, k * (lb + sat), 0f, lift,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
}
