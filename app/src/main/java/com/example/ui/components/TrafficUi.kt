package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.network.HttpException
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.location.TomTomMap
import com.example.data.traffic.TrafficEta
import com.example.data.traffic.TrafficSettings
import com.example.data.traffic.TrafficTiles
import com.example.data.traffic.TrafficTravelTimes
import com.example.ui.theme.MapColors
import com.example.ui.theme.appColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TOMTOM_PAGE = "https://developer.tomtom.com"

/** Drogi pokolorowane według ruchu, nad kafelkami mapy a pod trasą i znacznikami. */
@Composable
internal fun TrafficTilesLayer(
    key: String,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float,
    onLoaded: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    var period by remember { mutableLongStateOf(TrafficTiles.period()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(TrafficTiles.REFRESH_MS - System.currentTimeMillis() % TrafficTiles.REFRESH_MS + 500)
            period = TrafficTiles.period()
        }
    }

    TomTomTiles(
        tileZoom = TrafficTiles.zoomFor(floor(zoom).toInt()),
        centerLat, centerLon, zoom, widthPx, heightPx,
        request = { tileZoom, x, y ->
            ImageRequest.Builder(context)
                .data(TrafficTiles.url(key, tileZoom, x, y))
                .memoryCacheKey(TrafficTiles.cacheKey(tileZoom, x, y, period))
                // Poprzedni obraz zostaje, dopóki nie przyjdzie nowy
                .placeholderMemoryCacheKey(TrafficTiles.cacheKey(tileZoom, x, y, period - 1))
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
        },
        requestKey = key to period,
        onSuccess = { onLoaded(true) },
        onError = { onLoaded(false) }
    )
}

/** Mapa TomTom, której należy teraz użyć, albo null, gdy zostaje OpenStreetMap. */
@Composable
internal fun rememberTomTomSource(): TomTomMap.Source? {
    val context = LocalContext.current
    val config by remember { TrafficSettings.config(context) }.collectAsState()
    // Odczyt stanu, żeby mapa zmieniła się od razu po odmowie serwera
    val state by TomTomMap.state.collectAsState()
    return remember(config, state) { TomTomMap.source(config) }
}

/** Podkład mapy TomTom. */
@Composable
internal fun TomTomMapLayer(
    source: TomTomMap.Source,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float
) {
    val context = LocalContext.current
    val key = remember { TrafficSettings.config(context) }.collectAsState().value.key
    TomTomTiles(
        tileZoom = TomTomMap.zoomFor(floor(zoom).toInt()),
        centerLat, centerLon, zoom, widthPx, heightPx,
        request = { tileZoom, x, y ->
            val cacheKey = TomTomMap.cacheKey(source, tileZoom, x, y)
            ImageRequest.Builder(context)
                .data(TomTomMap.url(source, key, tileZoom, x, y))
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .crossfade(true)
                .build()
        },
        requestKey = key to source,
        onError = { error -> (error as? HttpException)?.let { TomTomMap.report(source, it.response.code) } }
    )
}

/** Siatka kafelków 512 px ułożona dokładnie tak jak mapa. */
@Composable
private fun TomTomTiles(
    tileZoom: Int,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    widthPx: Float,
    heightPx: Float,
    request: (zoom: Int, x: Int, y: Int) -> ImageRequest,
    requestKey: Any,
    onSuccess: () -> Unit = {},
    onError: (Throwable) -> Unit = {}
) {
    val density = LocalDensity.current.density
    val tilePx = 256.0 * 2.0.pow(zoom - tileZoom)
    val centerX = lonToWorldPixelX(centerLon, tileZoom.toDouble()) / 256.0
    val centerY = latToWorldPixelY(centerLat, tileZoom.toDouble()) / 256.0
    val halfX = widthPx / 2f / tilePx
    val halfY = heightPx / 2f / tilePx
    val count = 1 shl tileZoom
    // Krawędzie zaokrąglone wspólnie dla sąsiadów, żeby między kafelkami nie było szpar
    fun left(tileX: Int) = ((tileX - centerX) * tilePx + widthPx / 2f).roundToInt()
    fun top(tileY: Int) = ((tileY - centerY) * tilePx + heightPx / 2f).roundToInt()

    Box(Modifier.fillMaxSize()) {
        for (tileX in floor(centerX - halfX).toInt()..floor(centerX + halfX).toInt()) {
            for (tileY in floor(centerY - halfY).toInt()..floor(centerY + halfY).toInt()) {
                if (tileY !in 0 until count) continue
                val x = Math.floorMod(tileX, count)
                key(tileZoom, tileX, tileY) {
                    AsyncImage(
                        model = remember(requestKey) { request(tileZoom, x, tileY) },
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        onSuccess = { onSuccess() },
                        onError = { onError(it.result.throwable) },
                        modifier = Modifier
                            .offset { IntOffset(left(tileX), top(tileY)) }
                            // Kafelek bywa większy niż okno mapy; bez tego Compose by go przesunął
                            .wrapContentSize(Alignment.TopStart, unbounded = true)
                            .requiredSize(
                                ((left(tileX + 1) - left(tileX)) / density).dp,
                                ((top(tileY + 1) - top(tileY)) / density).dp
                            )
                    )
                }
            }
        }
    }
}

/** Podpis warstwy korków (źródło danych); kliknięcie otwiera ustawienia. */
@Composable
internal fun TrafficBadge(visible: Boolean, working: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = when {
            !visible -> "Ustawienia TomTom"
            working -> TrafficTiles.ATTRIBUTION
            else -> "Korki: brak danych"
        },
        fontSize = 9.sp,
        color = if (working || !visible) MapColors.scaleBar else MapColors.end,
        modifier = modifier
            .background(Color.White.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 1.dp)
            .testTag("traffic_badge")
    )
}

/** Ustawienia TomTom: klucz wklejany przez użytkownika, korki i wygląd mapy. */
@Composable
fun TrafficSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val saved = remember { TrafficSettings.config(context).value }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mapa i korki TomTom") },
        text = { TrafficKeyForm(saved.key, onSaved = onDismiss) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } },
        dismissButton = if (saved.hasKey) {
            {
                TextButton(onClick = { TrafficSettings.setKey(context, ""); onDismiss() }) {
                    Text("Usuń klucz", color = MaterialTheme.appColors.danger)
                }
            }
        } else null
    )
}

/** Zawartość okna: krótka instrukcja, pole na klucz i sprawdzenie go przed zapisaniem. */
@Composable
internal fun TrafficKeyForm(savedKey: String, onSaved: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(savedKey) }
    var problem by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (savedKey.isNotBlank()) TomTomSwitches()
        Text(
            "Włącza mapy TomTom, korki, trasę po drogach z ograniczeniami prędkości oraz ostrzeżenia o wypadkach i zamkniętych drogach. Pomaga też znaleźć adresy, których nie zna OpenStreetMap, i układa kolejność punktów z uwzględnieniem korków. Potrzebny jest Twój darmowy klucz API:",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "1. Załóż konto na developer.tomtom.com.\n2. Skopiuj klucz API ze swojego konta.\n3. Wklej go poniżej.",
            style = MaterialTheme.typography.bodyMedium
        )
        TextButton(
            onClick = {
                try {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(TOMTOM_PAGE)))
                } catch (_: android.content.ActivityNotFoundException) {
                    problem = "Nie ma przeglądarki. Wejdź na developer.tomtom.com na innym urządzeniu."
                }
            }
        ) { Text("Otwórz stronę TomTom") }
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.filterNot(Char::isWhitespace); problem = null },
            label = { Text("Klucz API TomTom") },
            singleLine = true,
            enabled = !checking,
            isError = problem != null,
            supportingText = problem?.let { { Text(it) } },
            trailingIcon = {
                IconButton(onClick = { clipboard.getText()?.text?.let { key = it.filterNot(Char::isWhitespace); problem = null } }) {
                    Icon(Icons.Default.ContentPaste, contentDescription = "Wklej klucz")
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("traffic_key")
        )
        TextButton(
            enabled = key.isNotBlank() && !checking,
            onClick = {
                checking = true
                scope.launch {
                    problem = TrafficTravelTimes.checkKey(key)
                    checking = false
                    if (problem == null) {
                        TrafficSettings.setKey(context, key)
                        onSaved()
                    }
                }
            },
            modifier = Modifier.testTag("traffic_save")
        ) { Text(if (checking) "Sprawdzam klucz…" else "Sprawdź i zapisz") }
        Text(
            "Do TomTom trafia oglądany obszar mapy, Twoja pozycja i współrzędne punktów trasy. Treść adresu wysyłamy tylko wtedy, gdy OpenStreetMap nie znajdzie budynku. Klucz zostaje w telefonie.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Co ma korzystać z zapisanego klucza. */
@Composable
private fun TomTomSwitches() {
    val context = LocalContext.current
    val config by remember { TrafficSettings.config(context) }.collectAsState()
    SwitchLine("Mapa TomTom", config.tomTomMap, "tomtom_map_switch") { TrafficSettings.setTomTomMap(context, it) }
    if (config.tomTomMap && rememberTomTomSource() == null) {
        Text(
            "TomTom odmówił mapy dla tego klucza (brak dostępu albo wyczerpany limit), dlatego widać OpenStreetMap.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.appColors.warning
        )
    }
    SwitchLine("Korki na mapie", config.showOnMap, "traffic_switch") { TrafficSettings.setShowOnMap(context, it) }
    SwitchLine("Wypadki, roboty i zamknięte drogi", config.showIncidents, "incidents_switch") { TrafficSettings.setShowIncidents(context, it) }
}

@Composable
private fun SwitchLine(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

/** Kolory czasu dojazdu: osobne dla ciemnego panelu prowadzenia i zwykłej karty. */
@Composable
private fun levelColor(level: TrafficEta.Level, onHero: Boolean): Color {
    val colors = MaterialTheme.appColors
    return when (level) {
        TrafficEta.Level.CLEAR -> if (onHero) colors.heroSuccess else colors.success
        TrafficEta.Level.SLOW -> if (onHero) colors.heroWarning else colors.warning
        TrafficEta.Level.HEAVY -> if (onHero) colors.heroDanger else colors.danger
    }
}

/** „Dojazd 24 min, na miejscu 14:35 · korki +6 min” i jazda do końca trasy. */
@Composable
internal fun TrafficEtaLines(eta: TrafficEta, onHero: Boolean, modifier: Modifier = Modifier) {
    val muted = if (onHero) MaterialTheme.appColors.heroContentMuted else MaterialTheme.colorScheme.onSurfaceVariant
    val content = if (onHero) MaterialTheme.appColors.heroContent else MaterialTheme.colorScheme.onSurface
    Row(modifier.fillMaxWidth().testTag("traffic_eta"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Traffic, contentDescription = null, tint = levelColor(eta.level, onHero), modifier = Modifier.size(20.dp).align(Alignment.Top))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Dojazd ${formatDriving(eta.minutesToNext())}, na miejscu ok. " +
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(eta.arrivalAt)),
                style = MaterialTheme.typography.bodyMedium,
                color = content
            )
            Text(
                delayText(eta.delayToNextMinutes),
                style = MaterialTheme.typography.bodySmall,
                color = levelColor(eta.level, onHero)
            )
            eta.minutesToEnd()?.let { minutes ->
                Text(
                    "Do końca trasy ${formatDriving(minutes)} jazdy bez postojów" +
                        if (eta.delayToEndMinutes > 0) ", w tym ruch ${formatDriving(eta.delayToEndMinutes)}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted
                )
            }
        }
    }
}

internal fun delayText(minutes: Int): String = if (minutes < 1) "Droga wolna" else "Ruch wydłuża dojazd o ${formatDriving(minutes)}"

internal fun formatDriving(minutes: Int): String =
    if (minutes < 60) "$minutes min" else "${minutes / 60} h" + if (minutes % 60 > 0) " ${minutes % 60} min" else ""
