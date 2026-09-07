package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.model.LocationPointEntity
import com.example.data.model.PlaceEntity
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrackingMap(
    modifier: Modifier = Modifier,
    points: List<LocationPointEntity>,
    places: List<PlaceEntity> = emptyList(),
    currentLatitude: Double? = null,
    currentLongitude: Double? = null,
    currentBearing: Float = 0f,
    isTrackingActive: Boolean = false,
    autoCenterOnCurrent: Boolean = true
) {
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isMapReady by remember { mutableStateOf(false) }
    var hasRendererCrashed by remember { mutableStateOf(false) }
    var useVectorMap by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val initialLat = currentLatitude ?: points.lastOrNull()?.latitude ?: 52.2297
    val initialLon = currentLongitude ?: points.lastOrNull()?.longitude ?: 21.0122

    val htmlContent = remember(reloadKey) {
        generateLeafletHtml(initialLat, initialLon)
    }

    // Auto-fallback: if the tile map does not finish loading within 3.5 seconds (e.g. offline/restricted CDN),
    // automatically switch to the instant vector map so the user is never stuck on a spinner
    LaunchedEffect(isMapReady, reloadKey, useVectorMap) {
        if (!isMapReady && !useVectorMap && !hasRendererCrashed) {
            delay(3500L)
            if (!isMapReady) {
                useVectorMap = true
            }
        }
    }

    // When points or current location change, send update into JavaScript safely
    LaunchedEffect(points.size, currentLatitude, currentLongitude, places.size, isMapReady, hasRendererCrashed, useVectorMap) {
        if (!isMapReady || hasRendererCrashed || useVectorMap || webViewRef == null) return@LaunchedEffect

        try {
            val pointsJson = JSONArray()
            for (p in points) {
                val pt = JSONObject()
                pt.put("lat", p.latitude)
                pt.put("lon", p.longitude)
                pointsJson.put(pt)
            }

            val placesJson = JSONArray()
            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            for (place in places) {
                val pl = JSONObject()
                pl.put("lat", place.latitude)
                pl.put("lon", place.longitude)
                pl.put("name", place.placeName)
                pl.put("arrival", timeFormat.format(Date(place.arrivalTimestamp)))
                pl.put("departure", timeFormat.format(Date(place.departureTimestamp)))
                pl.put("duration", "${place.durationMinutes} min")
                pl.put("details", place.addressDetails ?: "")
                placesJson.put(pl)
            }

            val curLat = currentLatitude ?: points.lastOrNull()?.latitude
            val curLon = currentLongitude ?: points.lastOrNull()?.longitude

            val jsCode = """
                if (window.updateMapData) {
                    window.updateMapData(
                        ${curLat ?: "null"},
                        ${curLon ?: "null"},
                        $currentBearing,
                        $isTrackingActive,
                        $pointsJson,
                        $placesJson,
                        $autoCenterOnCurrent
                    );
                }
            """.trimIndent()

            webViewRef?.evaluateJavascript(jsCode, null)
        } catch (_: Exception) {}
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (!hasRendererCrashed && !useVectorMap) {
            key(reloadKey) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("tracking_map_webview"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                cacheMode = WebSettings.LOAD_DEFAULT
                                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                setSupportZoom(true)
                                builtInZoomControls = false
                                displayZoomControls = false
                                loadsImagesAutomatically = true
                            }
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    isMapReady = true
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    super.onReceivedError(view, request, error)
                                    // If Leaflet CDN or tiles cannot be loaded, fallback to vector map
                                    if (request?.isForMainFrame == true) {
                                        useVectorMap = true
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    isMapReady = false
                                    hasRendererCrashed = true
                                    try {
                                        (view?.parent as? ViewGroup)?.removeView(view)
                                        view?.destroy()
                                    } catch (_: Exception) {}
                                    webViewRef = null
                                    return true
                                }
                            }
                            loadDataWithBaseURL("https://tile.openstreetmap.org", htmlContent, "text/html", "UTF-8", null)
                            webViewRef = this
                        }
                    },
                    update = { webView ->
                        webViewRef = webView
                    }
                )
            }

            DisposableEffect(reloadKey) {
                onDispose {
                    webViewRef?.apply {
                        try {
                            stopLoading()
                            loadUrl("about:blank")
                            clearHistory()
                            removeAllViews()
                            destroy()
                        } catch (_: Exception) {}
                    }
                    webViewRef = null
                }
            }

            // Loading indicator
            if (!isMapReady) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(32.dp),
                            strokeWidth = 3.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Ładowanie mapy...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = { useVectorMap = true },
                            modifier = Modifier.padding(top = 4.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Włącz tryb wektorowy (natychmiastowy)", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Mode switcher and controls
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    shadowElevation = 2.dp
                ) {
                    FilledTonalButton(
                        onClick = { useVectorMap = true },
                        modifier = Modifier.size(height = 32.dp, width = 110.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Default.Timeline, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Wektorowa", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Overlay Map Controls (Zoom In, Zoom Out, Center Location)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(4.dp, CircleShape),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    IconButton(
                        onClick = {
                            webViewRef?.evaluateJavascript("if (window.zoomIn) window.zoomIn();", null)
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Przybliż mapę",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(4.dp, CircleShape),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp
                ) {
                    IconButton(
                        onClick = {
                            webViewRef?.evaluateJavascript("if (window.zoomOut) window.zoomOut();", null)
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = "Oddal mapę",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(40.dp)
                        .shadow(4.dp, CircleShape),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    tonalElevation = 4.dp
                ) {
                    IconButton(
                        onClick = {
                            webViewRef?.evaluateJavascript("if (window.fitRoute) window.fitRoute();", null)
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.CenterFocusStrong,
                            contentDescription = "Dopasuj trasę do ekranu",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        } else {
            // High-performance Native Vector Fallback Map (Guaranteed 0 crashes, 0 network lag, perfectly displays route & points)
            NativeVectorMapFallback(
                points = points,
                places = places,
                currentLatitude = currentLatitude,
                currentLongitude = currentLongitude,
                onSwitchToTileMap = {
                    hasRendererCrashed = false
                    useVectorMap = false
                    isMapReady = false
                    reloadKey++
                }
            )
        }
    }
}

@Composable
private fun NativeVectorMapFallback(
    points: List<LocationPointEntity>,
    places: List<PlaceEntity>,
    currentLatitude: Double?,
    currentLongitude: Double?,
    onSwitchToTileMap: () -> Unit
) {
    var zoomScale by remember { mutableFloatStateOf(1.0f) }

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF3F4F6))
        ) {
            val w = size.width
            val h = size.height
            val pad = 40.dp.toPx()

            // Draw subtle background grid
            val gridColor = Color(0xFFE5E7EB)
            val step = 40.dp.toPx()
            var x = 0f
            while (x < w) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < h) {
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }

            val allLats = mutableListOf<Double>()
            val allLons = mutableListOf<Double>()

            points.forEach {
                allLats.add(it.latitude)
                allLons.add(it.longitude)
            }
            if (currentLatitude != null && currentLongitude != null) {
                allLats.add(currentLatitude)
                allLons.add(currentLongitude)
            }
            places.forEach {
                allLats.add(it.latitude)
                allLons.add(it.longitude)
            }

            if (allLats.isEmpty()) {
                // Draw empty state indicator in center
                val centerOffset = Offset(w / 2f, h / 2f)
                drawCircle(Color(0x222563EB), radius = 24.dp.toPx(), center = centerOffset)
                drawCircle(Color(0xFF2563EB), radius = 6.dp.toPx(), center = centerOffset)
                return@Canvas
            }

            val minLat = allLats.minOrNull() ?: 52.0
            val maxLat = allLats.maxOrNull() ?: 52.1
            val minLon = allLons.minOrNull() ?: 21.0
            val maxLon = allLons.maxOrNull() ?: 21.1

            val latSpan = max((maxLat - minLat) / zoomScale, 0.0006)
            val lonSpan = max((maxLon - minLon) / zoomScale, 0.0006)

            val centerLat = (maxLat + minLat) / 2.0
            val centerLon = (maxLon + minLon) / 2.0

            val viewMinLat = centerLat - latSpan / 2.0
            val viewMinLon = centerLon - lonSpan / 2.0

            fun project(lat: Double, lon: Double): Offset {
                val px = pad + ((lon - viewMinLon) / lonSpan).toFloat() * (w - 2 * pad)
                val py = h - (pad + ((lat - viewMinLat) / latSpan).toFloat() * (h - 2 * pad))
                return Offset(px, py)
            }

            // Draw Route Polyline
            if (points.size >= 2) {
                val path = Path()
                val start = project(points[0].latitude, points[0].longitude)
                path.moveTo(start.x, start.y)

                for (i in 1 until points.size) {
                    val pt = project(points[i].latitude, points[i].longitude)
                    path.lineTo(pt.x, pt.y)
                }

                drawPath(
                    path = path,
                    color = Color(0xFF2563EB),
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
                )

                // Start Marker (Green A)
                val startPos = project(points.first().latitude, points.first().longitude)
                drawCircle(Color.White, radius = 9.dp.toPx(), center = startPos)
                drawCircle(Color(0xFF10B981), radius = 7.dp.toPx(), center = startPos)

                // End Marker (Red B)
                val endPos = project(points.last().latitude, points.last().longitude)
                drawCircle(Color.White, radius = 9.dp.toPx(), center = endPos)
                drawCircle(Color(0xFFEF4444), radius = 7.dp.toPx(), center = endPos)
            } else if (points.size == 1) {
                val startPos = project(points.first().latitude, points.first().longitude)
                drawCircle(Color.White, radius = 9.dp.toPx(), center = startPos)
                drawCircle(Color(0xFF10B981), radius = 7.dp.toPx(), center = startPos)
            }

            // Places / POIs (Purple)
            places.forEach { pl ->
                val pos = project(pl.latitude, pl.longitude)
                drawCircle(Color.White, radius = 8.dp.toPx(), center = pos)
                drawCircle(Color(0xFF8B5CF6), radius = 6.dp.toPx(), center = pos)
            }

            // Current Location Marker (Blue Pulsing Indicator)
            if (currentLatitude != null && currentLongitude != null) {
                val curPos = project(currentLatitude, currentLongitude)
                drawCircle(Color(0x330284C7), radius = 16.dp.toPx(), center = curPos)
                drawCircle(Color.White, radius = 8.dp.toPx(), center = curPos)
                drawCircle(Color(0xFF0284C7), radius = 6.dp.toPx(), center = curPos)
            }
        }

        // Information banner & mode switch
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp, start = 12.dp, end = 12.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
            shadowElevation = 3.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Timeline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Mapa wektorowa (Szybka / Offline)",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FilledTonalButton(
                    onClick = onSwitchToTileMap,
                    modifier = Modifier.size(height = 28.dp, width = 105.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Icon(
                        imageVector = Icons.Default.Map,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Kafelkowa", fontSize = 11.sp)
                }
            }
        }

        // Zoom & Reset buttons for vector map
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                modifier = Modifier
                    .size(40.dp)
                    .shadow(4.dp, CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                IconButton(
                    onClick = { zoomScale = (zoomScale * 1.3f).coerceAtMost(5.0f) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Przybliż mapę",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(40.dp)
                    .shadow(4.dp, CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                IconButton(
                    onClick = { zoomScale = (zoomScale / 1.3f).coerceAtLeast(0.5f) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = "Oddal mapę",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .size(40.dp)
                    .shadow(4.dp, CircleShape),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 4.dp
            ) {
                IconButton(
                    onClick = { zoomScale = 1.0f },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = "Zresetuj widok",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

private fun generateLeafletHtml(initialLat: Double, initialLon: Double): String {
    return """
<!DOCTYPE html>
<html>
<head>
    <meta charset="utf-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
    <script>
        // Disable 3D transforms to avoid Mesa DRI rendernode crashes in headless/emulator environments
        window.L_DISABLE_3D = true;
    </script>
    <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
    <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
    <style>
        html, body, #map {
            width: 100%;
            height: 100%;
            margin: 0;
            padding: 0;
            background-color: #e5e7eb;
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
        }
        .leaflet-control-zoom { display: none; }
        .current-marker {
            background-color: #0284c7;
            border: 3px solid #ffffff;
            border-radius: 50%;
            box-shadow: 0 0 6px rgba(2, 132, 199, 0.6);
        }
        .start-marker {
            background-color: #10b981;
            border: 2px solid white;
            color: white;
            border-radius: 50%;
            text-align: center;
            font-weight: bold;
            font-size: 11px;
            line-height: 22px;
            box-shadow: 0 2px 5px rgba(0,0,0,0.3);
        }
        .end-marker {
            background-color: #ef4444;
            border: 2px solid white;
            color: white;
            border-radius: 50%;
            text-align: center;
            font-weight: bold;
            font-size: 11px;
            line-height: 22px;
            box-shadow: 0 2px 5px rgba(0,0,0,0.3);
        }
        .place-marker {
            background-color: #8b5cf6;
            border: 2px solid white;
            color: white;
            border-radius: 50%;
            text-align: center;
            font-weight: bold;
            font-size: 10px;
            line-height: 20px;
            box-shadow: 0 2px 6px rgba(0,0,0,0.35);
        }
        .custom-popup .leaflet-popup-content-wrapper {
            border-radius: 12px;
            padding: 4px;
            font-size: 12px;
            box-shadow: 0 4px 12px rgba(0,0,0,0.15);
        }
        .popup-title {
            font-weight: bold;
            font-size: 13px;
            color: #1f2937;
            margin-bottom: 2px;
        }
        .popup-desc {
            color: #6b7280;
            font-size: 11px;
        }
    </style>
</head>
<body>
    <div id="map"></div>
    <script>
        var map = L.map('map', {
            zoomControl: false,
            attributionControl: false,
            fadeAnimation: false,
            zoomAnimation: false,
            markerZoomAnimation: false
        }).setView([$initialLat, $initialLon], 15);

        var tileLayer = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
            maxZoom: 18,
            updateWhenZooming: false,
            updateWhenIdle: true,
            keepBuffer: 1,
            attribution: '&copy; OpenStreetMap contributors'
        }).addTo(map);

        var routePolyline = L.polyline([], {
            color: '#2563eb',
            weight: 5,
            opacity: 0.85,
            lineJoin: 'round'
        }).addTo(map);

        var currentPosMarker = null;
        var startMarker = null;
        var endMarker = null;
        var placeMarkers = [];

        window.zoomIn = function() { map.zoomIn(); };
        window.zoomOut = function() { map.zoomOut(); };

        window.fitRoute = function() {
            if (routePolyline.getLatLngs().length > 1) {
                map.fitBounds(routePolyline.getBounds(), { padding: [40, 40] });
            } else if (currentPosMarker) {
                map.setView(currentPosMarker.getLatLng(), 16);
            }
        };

        window.updateMapData = function(curLat, curLon, bearing, isTracking, points, places, autoCenter) {
            var latlngs = [];
            for (var i = 0; i < points.length; i++) {
                latlngs.push([points[i].lat, points[i].lon]);
            }
            routePolyline.setLatLngs(latlngs);

            // Start marker
            if (latlngs.length > 0) {
                if (!startMarker) {
                    var startIcon = L.divIcon({
                        className: 'start-marker',
                        html: 'A',
                        iconSize: [22, 22],
                        iconAnchor: [11, 11]
                    });
                    startMarker = L.marker(latlngs[0], { icon: startIcon }).addTo(map);
                    startMarker.bindPopup('<div class="popup-title">Początek trasy</div><div class="popup-desc">Rozpoczęcie śledzenia</div>');
                } else {
                    startMarker.setLatLng(latlngs[0]);
                }
            }

            // End marker
            if (!isTracking && latlngs.length > 1) {
                var lastCoord = latlngs[latlngs.length - 1];
                if (!endMarker) {
                    var endIcon = L.divIcon({
                        className: 'end-marker',
                        html: 'B',
                        iconSize: [22, 22],
                        iconAnchor: [11, 11]
                    });
                    endMarker = L.marker(lastCoord, { icon: endIcon }).addTo(map);
                    endMarker.bindPopup('<div class="popup-title">Koniec trasy</div><div class="popup-desc">Zakończenie śledzenia</div>');
                } else {
                    endMarker.setLatLng(lastCoord);
                }
            } else if (isTracking && endMarker) {
                map.removeLayer(endMarker);
                endMarker = null;
            }

            // Current position marker
            if (curLat !== null && curLon !== null) {
                var curPos = [curLat, curLon];
                if (!currentPosMarker) {
                    var curIcon = L.divIcon({
                        className: 'current-marker',
                        iconSize: [18, 18],
                        iconAnchor: [9, 9]
                    });
                    currentPosMarker = L.marker(curPos, { icon: curIcon }).addTo(map);
                } else {
                    currentPosMarker.setLatLng(curPos);
                }
            }

            // Places
            for (var p = 0; p < placeMarkers.length; p++) {
                map.removeLayer(placeMarkers[p]);
            }
            placeMarkers = [];

            if (places && places.length > 0) {
                for (var j = 0; j < places.length; j++) {
                    var pl = places[j];
                    var placeIcon = L.divIcon({
                        className: 'place-marker',
                        html: '📍',
                        iconSize: [24, 24],
                        iconAnchor: [12, 12]
                    });
                    var m = L.marker([pl.lat, pl.lon], { icon: placeIcon }).addTo(map);
                    var popupHtml = '<div class="custom-popup">' +
                        '<div class="popup-title">' + pl.name + '</div>' +
                        (pl.details ? '<div class="popup-desc" style="color:#2563eb;font-weight:600;margin-bottom:2px;">' + pl.details + '</div>' : '') +
                        (pl.duration && pl.duration !== '0 min' ? '<div class="popup-desc">Pobyt: ' + pl.duration + '</div>' : '') +
                        '<div class="popup-desc">' + pl.arrival + '</div>' +
                        '</div>';
                    m.bindPopup(popupHtml);
                    placeMarkers.push(m);
                }
            }

            if (autoCenter) {
                if (latlngs.length > 1) {
                    map.fitBounds(routePolyline.getBounds(), { padding: [35, 35], maxZoom: 16 });
                } else if (curLat !== null && curLon !== null) {
                    map.setView([curLat, curLon], 16);
                }
            }
        };
    </script>
</body>
</html>
    """.trimIndent()
}
