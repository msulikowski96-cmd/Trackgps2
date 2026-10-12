package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.ZoomIn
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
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
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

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

enum class MapEngine(val label: String) {
    GOOGLE_MAPS("Mapy Google"),
    OPEN_STREET_MAP("OpenStreetMap (OSM)")
}

enum class MapVisualTheme(val label: String, val mapType: MapType) {
    LIGHT("Standard / Jasna", MapType.NORMAL),
    DARK("Satelita / Ciemna", MapType.HYBRID),
    TERRAIN("Terenowa (Topo)", MapType.TERRAIN)
}

/**
 * Komponent Mapy z podwójnym silnikiem (Google Maps + OpenStreetMap awaryjnie/alternatywnie),
 * wyrysowywaniem precyzyjnych tras, klastrowaniem postojów > 15 min, znacznikiem pozycji GPS
 * oraz asystentem autoryzacji klucza Google Cloud.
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
    onUpdatePlaceName: ((placeId: Long, newName: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    // Domyślna pozycja (Warszawa/Polska)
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

    // Wybór silnika mapy: Google Maps lub OpenStreetMap
    var mapEngine by remember { mutableStateOf(MapEngine.GOOGLE_MAPS) }
    var showAuthHelpDialog by remember { mutableStateOf(false) }

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(LatLng(centerLat, centerLon), zoomLevel)
    }

    var selectedPlace by remember { mutableStateOf<PlaceEntity?>(null) }
    var selectedStopPin by remember { mutableStateOf<CustomStopPin?>(null) }
    var showRenameDialogForPin by remember { mutableStateOf<CustomStopPin?>(null) }
    var customTitles by remember { mutableStateOf(mapOf<Long, String>()) }
    var activeStopIndex by remember { mutableIntStateOf(0) }
    var userInteracted by remember { mutableStateOf(false) }
    var mapTheme by remember { mutableStateOf(MapVisualTheme.LIGHT) }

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
        if (mapEngine == MapEngine.GOOGLE_MAPS) {
            coroutineScope.launch {
                cameraPositionState.animate(
                    CameraUpdateFactory.newLatLngZoom(LatLng(stop.latitude, stop.longitude), 16.5f)
                )
            }
        }
    }

    // Tryb wiernego śladu GPS z filtracją szumów lub dopasowania do ulic
    var snapToRoads by remember { mutableStateOf(false) }
    var roadCoordinates by remember { mutableStateOf<List<RoadCoordinate>>(emptyList()) }
    var isSnappingLoading by remember { mutableStateOf(false) }

    // Asynchroniczne przygotowanie trasy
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

    // Automatyczne dopasowanie kamery przy wejściu na ekran
    LaunchedEffect(points.size, currentLatitude, currentLongitude) {
        if (!userInteracted && autoCenterOnCurrent) {
            if (currentLatitude != null && currentLongitude != null) {
                centerLat = currentLatitude
                centerLon = currentLongitude
                if (mapEngine == MapEngine.GOOGLE_MAPS) {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(LatLng(currentLatitude, currentLongitude), 16.0f)
                    )
                }
            } else if (points.isNotEmpty()) {
                val minLat = points.minOf { it.latitude }
                val maxLat = points.maxOf { it.latitude }
                val minLon = points.minOf { it.longitude }
                val maxLon = points.maxOf { it.longitude }
                centerLat = (minLat + maxLat) / 2.0
                centerLon = (minLon + maxLon) / 2.0

                if (mapEngine == MapEngine.GOOGLE_MAPS) {
                    val builder = LatLngBounds.Builder()
                    points.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
                    try {
                        val bounds = builder.build()
                        cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(bounds, 100))
                    } catch (_: Exception) {
                        val first = points.first()
                        cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(LatLng(first.latitude, first.longitude), 14.0f))
                    }
                }
            }
        }
    }

    // Centrowanie widoku
    fun centerOnRouteOrCurrent() {
        userInteracted = false
        if (currentLatitude != null && currentLongitude != null) {
            centerLat = currentLatitude
            centerLon = currentLongitude
            zoomLevel = 16.0f
            if (mapEngine == MapEngine.GOOGLE_MAPS) {
                coroutineScope.launch {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(LatLng(currentLatitude, currentLongitude), 16.0f)
                    )
                }
            }
        } else if (points.isNotEmpty()) {
            val minLat = points.minOf { it.latitude }
            val maxLat = points.maxOf { it.latitude }
            val minLon = points.minOf { it.longitude }
            val maxLon = points.maxOf { it.longitude }
            centerLat = (minLat + maxLat) / 2.0
            centerLon = (minLon + maxLon) / 2.0
            val latDiff = max(maxLat - minLat, 0.002)
            val lonDiff = max(maxLon - minLon, 0.002)
            val maxDiff = max(latDiff, lonDiff)
            zoomLevel = (15.5f - (ln(maxDiff / 0.005) / ln(2.0)).toFloat()).coerceIn(4.0f, 18.0f)

            if (mapEngine == MapEngine.GOOGLE_MAPS) {
                coroutineScope.launch {
                    val builder = LatLngBounds.Builder()
                    points.forEach { builder.include(LatLng(it.latitude, it.longitude)) }
                    try {
                        val bounds = builder.build()
                        cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(bounds, 100))
                    } catch (_: Exception) {
                        val first = points.first()
                        cameraPositionState.animate(CameraUpdateFactory.newLatLngZoom(LatLng(first.latitude, first.longitude), 14.0f))
                    }
                }
            }
        } else {
            centerLat = defaultLat
            centerLon = defaultLon
            zoomLevel = 14.0f
            if (mapEngine == MapEngine.GOOGLE_MAPS) {
                coroutineScope.launch {
                    cameraPositionState.animate(
                        CameraUpdateFactory.newLatLngZoom(LatLng(defaultLat, defaultLon), 14.0f)
                    )
                }
            }
        }
    }

    val routeColor = when (mapTheme) {
        MapVisualTheme.LIGHT -> Color(0xFF1D4ED8)
        MapVisualTheme.DARK -> Color(0xFF38BDF8)
        MapVisualTheme.TERRAIN -> Color(0xFF047857)
    }
    val routeGlowColor = when (mapTheme) {
        MapVisualTheme.LIGHT -> Color(0x662563EB)
        MapVisualTheme.DARK -> Color(0x6638BDF8)
        MapVisualTheme.TERRAIN -> Color(0x66059669)
    }

    val polylineLatLngs = remember(roadCoordinates) {
        roadCoordinates.map { LatLng(it.latitude, it.longitude) }
    }
    val plannedLatLngs = remember(places) {
        places.map { LatLng(it.latitude, it.longitude) }
    }

    val mapProperties = remember(mapTheme) {
        MapProperties(
            isMyLocationEnabled = false,
            mapType = mapTheme.mapType
        )
    }

    val uiSettings = remember {
        MapUiSettings(
            zoomControlsEnabled = false,
            compassEnabled = false,
            myLocationButtonEnabled = false,
            mapToolbarEnabled = false
        )
    }

    val infiniteTransition = rememberInfiniteTransition(label = "pulse_tracking_map")
    val pulseRingRadius by infiniteTransition.animateFloat(
        initialValue = 10f,
        targetValue = 35f,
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

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                when (mapTheme) {
                    MapVisualTheme.LIGHT -> Color(0xFFE2E8F0)
                    MapVisualTheme.DARK -> Color(0xFF0F172A)
                    MapVisualTheme.TERRAIN -> Color(0xFFE6E2D3)
                }
            )
            .testTag("tracking_map_view")
            .clipToBounds()
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        if (mapEngine == MapEngine.GOOGLE_MAPS) {
            // SILNIK 1: OFICJALNE MAPY GOOGLE (GoogleMap)
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                properties = mapProperties,
                uiSettings = uiSettings,
                onMapClick = {
                    selectedStopPin = null
                    selectedPlace = null
                }
            ) {
                if (plannedLatLngs.size >= 2) {
                    Polyline(
                        points = plannedLatLngs,
                        color = Color(0xFF6366F1).copy(alpha = 0.7f),
                        width = 8f
                    )
                }

                if (polylineLatLngs.isNotEmpty()) {
                    Polyline(
                        points = polylineLatLngs,
                        color = routeColor,
                        width = 14f,
                        geodesic = true
                    )

                    val startPos = polylineLatLngs.first()
                    Marker(
                        state = rememberMarkerState(key = "start_pin_gm", position = startPos),
                        title = "Punkt Startowy (A)",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN)
                    )

                    if (!isTrackingActive && polylineLatLngs.size > 1) {
                        val endPos = polylineLatLngs.last()
                        Marker(
                            state = rememberMarkerState(key = "end_pin_gm", position = endPos),
                            title = "Punkt Końcowy (B)",
                            icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)
                        )
                    }
                }

                stopPins.forEach { pin ->
                    val isSelected = selectedStopPin?.id == pin.id
                    val isActiveTarget = (activeTargetPlaceId != null && pin.id == activeTargetPlaceId)

                    MarkerComposable(
                        keys = arrayOf(pin.id, isSelected, isActiveTarget, mapTheme),
                        state = rememberMarkerState(key = "stop_gm_${pin.id}", position = LatLng(pin.latitude, pin.longitude)),
                        title = pin.placeName,
                        onClick = {
                            selectedStopPin = pin
                            selectedPlace = null
                            userInteracted = true
                            true
                        }
                    ) {
                        if (pin.isOver15Min) {
                            GoogleStopPinBadge(
                                durationMinutes = pin.durationMinutes,
                                isSelected = isSelected || isActiveTarget
                            )
                        } else {
                            GooglePoiPinBadge(
                                isSelected = isSelected || isActiveTarget
                            )
                        }
                    }
                }

                val curLat = currentLatitude ?: points.lastOrNull()?.latitude
                val curLon = currentLongitude ?: points.lastOrNull()?.longitude
                if (curLat != null && curLon != null) {
                    val curLatLng = LatLng(curLat, curLon)

                    Circle(
                        center = curLatLng,
                        radius = pulseRingRadius.toDouble(),
                        fillColor = routeColor.copy(alpha = 0.25f),
                        strokeColor = routeColor.copy(alpha = 0.6f),
                        strokeWidth = 2f
                    )

                    MarkerComposable(
                        keys = arrayOf(curLat, curLon, isTrackingActive, currentBearing),
                        state = rememberMarkerState(key = "cur_user_gm", position = curLatLng),
                        anchor = Offset(0.5f, 0.5f)
                    ) {
                        Box(
                            modifier = Modifier.size(36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White,
                                shadowElevation = 4.dp,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                        .clip(CircleShape)
                                        .background(if (isTrackingActive) Color(0xFF0284C7) else Color(0xFF059669)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (currentBearing != 0f) {
                                        Icon(
                                            imageVector = Icons.Default.Explore,
                                            contentDescription = "Kierunek",
                                            tint = Color.White,
                                            modifier = Modifier
                                                .size(12.dp)
                                                .rotate(currentBearing)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // SILNIK 2: OPENSTREETMAP (BEZPOŚREDNIE KAFELKI OSM / CARTO)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            userInteracted = true
                            val newZoom = (zoomLevel * zoom).coerceIn(3.0f, 18.5f)
                            val centerPxX = lonToWorldPixelX(centerLon, zoomLevel.toDouble()) - pan.x
                            val centerPxY = latToWorldPixelY(centerLat, zoomLevel.toDouble()) - pan.y

                            centerLon = worldPixelXToLon(centerPxX, zoomLevel.toDouble()).coerceIn(-180.0, 180.0)
                            centerLat = worldPixelYToLat(centerPxY, zoomLevel.toDouble()).coerceIn(-85.0, 85.0)
                            zoomLevel = newZoom
                        }
                    }
            ) {
                MapTilesLayer(
                    centerLat = centerLat,
                    centerLon = centerLon,
                    zoom = zoomLevel.toDouble(),
                    widthPx = widthPx,
                    heightPx = heightPx,
                    mapTheme = mapTheme
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(points.size, places.size, stopPins.size, zoomLevel, centerLat, centerLon) {
                            detectTapGestures { tapOffset ->
                                val tappedStop = findTappedStopPin(
                                    tapOffset = tapOffset,
                                    stopPins = stopPins,
                                    centerLat = centerLat,
                                    centerLon = centerLon,
                                    zoom = zoomLevel.toDouble(),
                                    width = widthPx,
                                    height = heightPx
                                )
                                if (tappedStop != null) {
                                    selectedStopPin = tappedStop
                                    selectedPlace = null
                                } else {
                                    val hitPlace = findTappedPlace(
                                        tapOffset = tapOffset,
                                        places = places,
                                        centerLat = centerLat,
                                        centerLon = centerLon,
                                        zoom = zoomLevel.toDouble(),
                                        width = widthPx,
                                        height = heightPx
                                    )
                                    selectedPlace = hitPlace
                                    if (hitPlace == null) {
                                        selectedStopPin = null
                                    }
                                }
                            }
                        }
                ) {
                    val z = zoomLevel.toDouble()
                    val centerWorldX = lonToWorldPixelX(centerLon, z)
                    val centerWorldY = latToWorldPixelY(centerLat, z)

                    fun project(lat: Double, lon: Double): Offset {
                        val px = (lonToWorldPixelX(lon, z) - centerWorldX) + widthPx / 2f
                        val py = (latToWorldPixelY(lat, z) - centerWorldY) + heightPx / 2f
                        return Offset(px.toFloat(), py.toFloat())
                    }

                    val activeRoute = roadCoordinates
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
                                path.moveTo(pt.x, pt.y)
                            } else {
                                path.lineTo(pt.x, pt.y)
                            }
                        }

                        drawPath(path = path, color = Color.White.copy(alpha = 0.9f), style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path = path, color = routeGlowColor, style = Stroke(width = 8.5f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(path = path, color = routeColor, style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                        drawPinMarker(project(activeRoute.first().latitude, activeRoute.first().longitude), Color.White, Color(0xFF10B981))
                        if (!isTrackingActive && activeRoute.size > 1) {
                            drawPinMarker(project(activeRoute.last().latitude, activeRoute.last().longitude), Color.White, Color(0xFFEF4444))
                        }
                    } else if (points.isNotEmpty()) {
                        drawPinMarker(project(points.first().latitude, points.first().longitude), Color.White, Color(0xFF10B981))
                    }

                    val stopNumPaint = android.graphics.Paint().apply {
                        color = android.graphics.Color.WHITE
                        textSize = 9.5f.dp.toPx()
                        textAlign = android.graphics.Paint.Align.CENTER
                        isFakeBoldText = true
                        isAntiAlias = true
                    }

                    stopPins.forEach { pin ->
                        val pinPos = project(pin.latitude, pin.longitude)
                        val isSelected = selectedStopPin?.id == pin.id
                        val isActiveTarget = (activeTargetPlaceId != null && pin.id == activeTargetPlaceId)
                        val orderIdx = places.indexOfFirst { it.id == pin.id }

                        if (pin.isOver15Min) {
                            drawStopPin(
                                pinPos = pinPos,
                                durationMinutes = pin.durationMinutes,
                                isSelected = isSelected || isActiveTarget,
                                isDarkTheme = (mapTheme == MapVisualTheme.DARK),
                                density = density
                            )
                        } else {
                            val pinRadius = if (isSelected || isActiveTarget) 12.dp.toPx() else 9.5f.dp.toPx()
                            val pinColor = if (isActiveTarget) Color(0xFF0284C7) else Color(0xFF8B5CF6)
                            drawCircle(Color.White, radius = pinRadius + 2.dp.toPx(), center = pinPos)
                            drawCircle(pinColor, radius = pinRadius, center = pinPos)
                            if (orderIdx >= 0) {
                                val numStr = "${orderIdx + 1}"
                                val fm = stopNumPaint.fontMetrics
                                val textY = pinPos.y - (fm.ascent + fm.descent) / 2f
                                drawContext.canvas.nativeCanvas.drawText(numStr, pinPos.x, textY, stopNumPaint)
                            }
                        }
                    }

                    val curLat = currentLatitude ?: points.lastOrNull()?.latitude
                    val curLon = currentLongitude ?: points.lastOrNull()?.longitude
                    if (curLat != null && curLon != null) {
                        val curPos = project(curLat, curLon)
                        if (isTrackingActive) {
                            drawCircle(routeColor.copy(alpha = pulseRingAlpha), radius = pulseRingRadius.dp.toPx(), center = curPos)
                        }
                        drawCircle(Color.White, radius = 9.dp.toPx(), center = curPos)
                        drawCircle(if (isTrackingActive) Color(0xFF0284C7) else Color(0xFF059669), radius = 6.5f.dp.toPx(), center = curPos)
                        if (currentBearing != 0f) {
                            rotate(degrees = currentBearing, pivot = curPos) {
                                val arrowPath = Path().apply {
                                    moveTo(curPos.x, curPos.y - 14.dp.toPx())
                                    lineTo(curPos.x - 4.5f.dp.toPx(), curPos.y - 6.dp.toPx())
                                    lineTo(curPos.x + 4.5f.dp.toPx(), curPos.y - 6.dp.toPx())
                                    close()
                                }
                                drawPath(arrowPath, color = Color(0xFF0284C7), style = Fill)
                            }
                        }
                    }

                    drawDynamicScaleBar(widthPx, heightPx, zoomLevel.toDouble(), centerLat)
                }
            }
        }

        // GÓRNY PASEK KONTROLNY
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (stopsOver15Min.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFFEA580C),
                    shadowElevation = 3.dp,
                    modifier = Modifier.clickable { cycleThroughStops() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Timer,
                            contentDescription = "Postoje > 15 min",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "${stopsOver15Min.size} >15m",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Przełącznik silnika mapy (Google Maps ↔ OpenStreetMap)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (mapEngine == MapEngine.GOOGLE_MAPS) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                shadowElevation = 3.dp,
                modifier = Modifier.clickable {
                    mapEngine = if (mapEngine == MapEngine.GOOGLE_MAPS) MapEngine.OPEN_STREET_MAP else MapEngine.GOOGLE_MAPS
                    userInteracted = true
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (mapEngine == MapEngine.GOOGLE_MAPS) Icons.Default.Map else Icons.Default.Public,
                        contentDescription = "Zmień silnik mapy",
                        modifier = Modifier.size(15.dp),
                        tint = if (mapEngine == MapEngine.GOOGLE_MAPS) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        text = if (mapEngine == MapEngine.GOOGLE_MAPS) "Google" else "OSM",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (mapEngine == MapEngine.GOOGLE_MAPS) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            // Przycisk pomocy autoryzacji Google API Key
            if (mapEngine == MapEngine.GOOGLE_MAPS) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    shadowElevation = 3.dp
                ) {
                    IconButton(
                        onClick = { showAuthHelpDialog = true },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = "Instrukcja klucza Google Maps",
                            modifier = Modifier.size(18.dp),
                            tint = Color(0xFFD97706)
                        )
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = if (snapToRoads) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shadowElevation = 3.dp
            ) {
                IconButton(
                    onClick = { snapToRoads = !snapToRoads },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (snapToRoads) Icons.Default.Route else Icons.Default.AltRoute,
                        contentDescription = if (snapToRoads) "Dopasowanie do ulic: WŁ" else "Wierna trasa GPS (rzeczywista)",
                        modifier = Modifier.size(18.dp),
                        tint = if (snapToRoads) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                shadowElevation = 3.dp
            ) {
                IconButton(
                    onClick = {
                        mapTheme = when (mapTheme) {
                            MapVisualTheme.LIGHT -> MapVisualTheme.DARK
                            MapVisualTheme.DARK -> MapVisualTheme.TERRAIN
                            MapVisualTheme.TERRAIN -> MapVisualTheme.LIGHT
                        }
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = when (mapTheme) {
                            MapVisualTheme.LIGHT -> Icons.Default.LightMode
                            MapVisualTheme.DARK -> Icons.Default.DarkMode
                            MapVisualTheme.TERRAIN -> Icons.Default.Terrain
                        },
                        contentDescription = "Zmień styl mapy",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Prawa kolumna przycisków: Przybliż (+), Oddal (-), Centruj pozycję / trasę
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .size(38.dp)
                    .shadow(3.dp, CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                IconButton(
                    onClick = {
                        userInteracted = true
                        zoomLevel = (zoomLevel + 1.0f).coerceAtMost(18.5f)
                        if (mapEngine == MapEngine.GOOGLE_MAPS) {
                            coroutineScope.launch {
                                cameraPositionState.animate(CameraUpdateFactory.zoomIn())
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Przybliż",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(38.dp)
                    .shadow(3.dp, CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                IconButton(
                    onClick = {
                        userInteracted = true
                        zoomLevel = (zoomLevel - 1.0f).coerceAtLeast(3.0f)
                        if (mapEngine == MapEngine.GOOGLE_MAPS) {
                            coroutineScope.launch {
                                cameraPositionState.animate(CameraUpdateFactory.zoomOut())
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = "Oddal",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(38.dp)
                    .shadow(3.dp, CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 3.dp
            ) {
                IconButton(
                    onClick = { centerOnRouteOrCurrent() },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = if (isTrackingActive) Icons.Default.MyLocation else Icons.Default.CenterFocusStrong,
                        contentDescription = "Centruj trasę / pozycję",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Informacyjny znaczek statusu w lewym górnym rogu
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            shadowElevation = 2.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (mapEngine == MapEngine.GOOGLE_MAPS) Icons.Default.Map else Icons.Default.Public,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "${mapEngine.label} • ${mapTheme.label}",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Karta klikniętego postoju (> 15 min) lub punktu POI
        AnimatedVisibility(
            visible = selectedStopPin != null || selectedPlace != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 12.dp, end = 60.dp)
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
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (stopPin.isOver15Min) Color(0xFFFFF7ED) else Color(0xFFF3E8FF),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (stopPin.isOver15Min) Color(0xFFFDBA74) else Color(0xFFD8B4FE)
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
                                        tint = if (stopPin.isOver15Min) Color(0xFFEA580C) else Color(0xFF8B5CF6),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (stopPin.isOver15Min) "POSTÓJ > 15 MIN (${stopPin.durationMinutes} MIN)" else "PUNKT TRASY",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 10.sp,
                                        color = if (stopPin.isOver15Min) Color(0xFFC2410C) else Color(0xFF7C3AED)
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
                            text = "🕒 Godz. $arrival – $departure • ${stopPin.durationMinutes} min",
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

                            OutlinedButton(
                                onClick = {
                                    userInteracted = true
                                    centerLat = stopPin.latitude
                                    centerLon = stopPin.longitude
                                    zoomLevel = 16.5f
                                    if (mapEngine == MapEngine.GOOGLE_MAPS) {
                                        coroutineScope.launch {
                                            cameraPositionState.animate(
                                                CameraUpdateFactory.newLatLngZoom(LatLng(stopPin.latitude, stopPin.longitude), 16.5f)
                                            )
                                        }
                                    }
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
                                    .background(Color(0xFF8B5CF6).copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Place,
                                    contentDescription = null,
                                    tint = Color(0xFF8B5CF6),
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
                                    text = "Godz. $arrival • ${place.durationMinutes} min",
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

        // Dialog diagnostyki i instrukcji autoryzacji Google Maps API
        if (showAuthHelpDialog) {
            val sha1 = "05:BF:F8:CD:80:48:1B:3B:AE:12:2A:13:40:B8:A3:B7:AA:74:16:8D"
            val pkg = "com.dzienniktras.geotracker"

            AlertDialog(
                onDismissRequest = { showAuthHelpDialog = false },
                icon = {
                    Icon(imageVector = Icons.Default.Key, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(28.dp))
                },
                title = { Text("Konfiguracja Google Maps API", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Jeśli widzisz szare kafelki w trybie Google Maps, upewnij się, że w Google Cloud Console (console.cloud.google.com):",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "1. Włączono API: Maps SDK for Android\n2. Dozwolono ten pakiet i certyfikat w ograniczeniach klucza:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Pakiet:", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(pkg, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("Package Name", pkg))
                                            Toast.makeText(context, "Skopiowano nazwę pakietu", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Kopiuj", modifier = Modifier.size(14.dp))
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Odcisk SHA-1:", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(sha1, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                    IconButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("SHA1", sha1))
                                            Toast.makeText(context, "Skopiowano SHA-1", Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = "Kopiuj", modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }

                        Text(
                            "Możesz też w każdej chwili przełączyć na OpenStreetMap (OSM) – działa od razu bez klucza!",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            mapEngine = MapEngine.OPEN_STREET_MAP
                            showAuthHelpDialog = false
                        }
                    ) {
                        Text("Przełącz na OpenStreetMap")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAuthHelpDialog = false }) {
                        Text("Zamknij")
                    }
                }
            )
        }

        // Dialog edycji etykiety postoju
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

@Composable
private fun GoogleStopPinBadge(
    durationMinutes: Long,
    isSelected: Boolean
) {
    val durationText = if (durationMinutes >= 60) {
        "${durationMinutes / 60}h ${durationMinutes % 60}m"
    } else {
        "${durationMinutes}m"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = if (isSelected) Color(0xFFDC2626) else Color(0xFFEA580C),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, Color.White),
            shadowElevation = 6.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = durationText,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp
                )
            }
        }

        Box(
            modifier = Modifier
                .size(if (isSelected) 18.dp else 14.dp)
                .clip(CircleShape)
                .background(Color.White)
                .padding(2.dp)
                .clip(CircleShape)
                .background(if (isSelected) Color(0xFFDC2626) else Color(0xFFEA580C))
        )
    }
}

@Composable
private fun GooglePoiPinBadge(
    isSelected: Boolean
) {
    Box(
        modifier = Modifier
            .size(if (isSelected) 20.dp else 14.dp)
            .clip(CircleShape)
            .background(Color.White)
            .padding(2.5.dp)
            .clip(CircleShape)
            .background(if (isSelected) Color(0xFF0284C7) else Color(0xFF8B5CF6))
    )
}

@Composable
private fun MapTilesLayer(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float,
    mapTheme: MapVisualTheme
) {
    val context = LocalContext.current
    val intZoom = floor(zoom).toInt().coerceIn(0, 18)
    val scaleFactor = (2.0.pow(zoom - intZoom)).toFloat()

    val centerWorldX = lonToWorldPixelX(centerLon, intZoom.toDouble())
    val centerWorldY = latToWorldPixelY(centerLat, intZoom.toDouble())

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

                    val tileUrl = when (mapTheme) {
                        MapVisualTheme.LIGHT -> "https://tile.openstreetmap.org/$intZoom/$normalizedTileX/$tileY.png"
                        MapVisualTheme.DARK -> "https://a.basemaps.cartocdn.com/dark_all/$intZoom/$normalizedTileX/$tileY.png"
                        MapVisualTheme.TERRAIN -> "https://a.tile.opentopomap.org/$intZoom/$normalizedTileX/$tileY.png"
                    }

                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(tileUrl)
                            .addHeader("User-Agent", "DziennikTrasGeoTracker/19.0 (Android; Compose)")
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .offset { IntOffset(tileScreenX, tileScreenY) }
                            .size((256 * scaleFactor).dp / LocalDensity.current.density)
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawDynamicScaleBar(widthPx: Float, heightPx: Float, zoom: Double, centerLat: Double) {
    val barWidthPx = 60.dp.toPx()
    val startX = 14.dp.toPx()
    val y = heightPx - 14.dp.toPx()

    val metersPerPixel = (156543.03392 * cos(Math.toRadians(centerLat))) / 2.0.pow(zoom)
    val scaleMeters = metersPerPixel * barWidthPx

    val stroke = 2.5f.dp.toPx()
    val barColor = Color(0xFF1E293B)

    drawLine(Color.White.copy(alpha = 0.8f), Offset(startX, y), Offset(startX + barWidthPx, y), strokeWidth = stroke + 2.dp.toPx())
    drawLine(barColor, Offset(startX, y), Offset(startX + barWidthPx, y), strokeWidth = stroke)
    drawLine(barColor, Offset(startX, y - 4.dp.toPx()), Offset(startX, y + 4.dp.toPx()), strokeWidth = stroke)
    drawLine(barColor, Offset(startX + barWidthPx, y - 4.dp.toPx()), Offset(startX + barWidthPx, y + 4.dp.toPx()), strokeWidth = stroke)
}

private fun DrawScope.drawPinMarker(center: Offset, outerColor: Color, innerColor: Color) {
    drawCircle(outerColor, radius = 9.dp.toPx(), center = center)
    drawCircle(innerColor, radius = 7.dp.toPx(), center = center)
    drawCircle(Color.White, radius = 2.5.dp.toPx(), center = center)
}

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

    drawOval(
        color = Color.Black.copy(alpha = 0.28f),
        topLeft = Offset(pinPos.x - 10.dp.toPx(), pinPos.y - 3.dp.toPx()),
        size = androidx.compose.ui.geometry.Size(20.dp.toPx(), 6.dp.toPx())
    )

    if (isSelected) {
        drawCircle(
            color = Color(0xFFF97316).copy(alpha = 0.35f),
            radius = pinHeadRadius + 8.dp.toPx(),
            center = headCenter
        )
    }

    val pinPath = Path().apply {
        moveTo(pinPos.x, pinPos.y)
        lineTo(headCenter.x - pinHeadRadius * 0.82f, headCenter.y + pinHeadRadius * 0.35f)
        lineTo(headCenter.x + pinHeadRadius * 0.82f, headCenter.y + pinHeadRadius * 0.35f)
        close()
    }
    val pinColor = if (isSelected) Color(0xFFDC2626) else Color(0xFFEA580C)
    drawPath(pinPath, color = pinColor)

    drawCircle(Color.White, radius = pinHeadRadius + 2.dp.toPx(), center = headCenter)
    drawCircle(pinColor, radius = pinHeadRadius, center = headCenter)

    val innerRadius = pinHeadRadius * 0.62f
    drawCircle(Color.White, radius = innerRadius, center = headCenter)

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

    drawRoundRect(
        color = if (isSelected) Color(0xFF991B1B) else Color(0xFF9A3412),
        topLeft = Offset(badgeLeft, badgeTop),
        size = androidx.compose.ui.geometry.Size(badgeW, badgeH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
    )
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(badgeLeft, badgeTop),
        size = androidx.compose.ui.geometry.Size(badgeW, badgeH),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )

    val fontMetrics = paint.fontMetrics
    val textY = badgeTop + (badgeH - (fontMetrics.ascent + fontMetrics.descent)) / 2f
    drawContext.canvas.nativeCanvas.drawText(
        durationText,
        headCenter.x,
        textY,
        paint
    )
}

private fun calculateDistMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
    val c = 2 * atan2(sqrt(a), sqrt(1 - a))
    return 6371000.0 * c
}

fun extractStopPins(
    places: List<PlaceEntity>,
    points: List<LocationPointEntity>,
    customOverrides: Map<Long, String>
): List<CustomStopPin> {
    val result = mutableListOf<CustomStopPin>()
    val registeredCoords = mutableListOf<Pair<Double, Double>>()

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
    return Math.toDegrees(atan2(kotlin.math.sinh(n), 1.0))
}
