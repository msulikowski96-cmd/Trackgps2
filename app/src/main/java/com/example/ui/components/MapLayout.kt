package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.model.PlaceEntity
import com.example.data.traffic.TrafficEta
import com.example.ui.theme.MapColors
import com.example.ui.theme.appColors
import kotlinx.coroutines.launch

/**
 * Układ „mapa na cały ekran”: mapa pod spodem, stały element u góry i biały panel wysuwany z dołu.
 * Wspólny dla Śledzenia, Tras i dnia z Historii.
 */

/** Steruje panelem z dołu (rozwinięty / zwinięty). */
class MapSheetControl internal constructor(
    val expanded: Boolean,
    val expand: () -> Unit,
    val collapse: () -> Unit
) {
    fun toggle() = if (expanded) collapse() else expand()
}

/**
 * @param peekFraction jaką część ekranu zajmuje zwinięty panel; null = tyle, ile potrzebuje [peek]
 * @param top element nad mapą; rozwinięty panel sięga tuż pod niego, więc zawsze go widać
 * @param map mapa; dostaje marginesy części zasłoniętej przez [top] i zwinięty panel
 * @param peek część panelu widoczna także po zwinięciu
 * @param content reszta panelu; sama musi się przewijać
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapSheetLayout(
    top: @Composable BoxScope.(MapSheetControl) -> Unit,
    map: @Composable (padding: PaddingValues, sheet: MapSheetControl) -> Unit,
    peek: @Composable ColumnScope.(MapSheetControl) -> Unit,
    modifier: Modifier = Modifier,
    peekFraction: Float? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val scaffold = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded)
    )
    val sheetState = scaffold.bottomSheetState
    val expanded = sheetState.targetValue == SheetValue.Expanded
    val control = remember(expanded, sheetState) {
        MapSheetControl(
            expanded = expanded,
            expand = { scope.launch { sheetState.expand() } },
            collapse = { scope.launch { sheetState.partialExpand() } }
        )
    }
    BackHandler(enabled = expanded) { control.collapse() }

    // Wartości startowe zbliżone do prawdziwych, żeby pierwsza klatka nie „skakała”
    var topPx by remember { mutableIntStateOf(with(density) { 96.dp.roundToPx() }) }
    var peekPx by remember { mutableIntStateOf(with(density) { 190.dp.roundToPx() }) }

    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val topHeight = with(density) { topPx.toDp() }
        val sheetHeight = (maxHeight - topHeight - 8.dp).coerceAtLeast(120.dp)
        val peekHeight = (peekFraction?.let { maxHeight * it } ?: with(density) { peekPx.toDp() }).coerceAtMost(sheetHeight)

        BottomSheetScaffold(
            scaffoldState = scaffold,
            sheetPeekHeight = peekHeight,
            sheetMaxWidth = 640.dp,
            sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            sheetContainerColor = MaterialTheme.colorScheme.surface,
            sheetContentColor = MaterialTheme.colorScheme.onSurface,
            sheetTonalElevation = 0.dp,
            sheetShadowElevation = 12.dp,
            sheetDragHandle = null,
            sheetContent = {
                Column(Modifier.height(sheetHeight).fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().onSizeChanged { peekPx = it.height }) {
                        SheetHandle(control)
                        peek(control)
                    }
                    content()
                }
            }
        ) {
            map(PaddingValues(top = topHeight, bottom = peekHeight), control)
        }
        Box(Modifier.fillMaxWidth().onSizeChanged { topPx = it.height }) { top(control) }
    }
}

/** Uchwyt panelu: można go przeciągnąć albo dotknąć. */
@Composable
private fun SheetHandle(sheet: MapSheetControl) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(24.dp)
            .clickable(onClickLabel = if (sheet.expanded) "Zwiń panel" else "Rozwiń panel", onClick = sheet::toggle)
            .testTag("sheet_handle")
            .semantics {
                contentDescription = "Panel z dołu"
                stateDescription = if (sheet.expanded) "rozwinięty" else "zwinięty"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 38.dp, height = 4.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
    }
}

/** Strzałka rozwijająca panel. */
@Composable
fun SheetChevron(sheet: MapSheetControl) {
    IconButton(onClick = sheet::toggle) {
        Icon(
            if (sheet.expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
            contentDescription = if (sheet.expanded) "Zwiń panel" else "Rozwiń panel",
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Kolor ikon paska stanu na czas wyświetlania ekranu (mapa jest jasna także w ciemnym motywie,
 * a górny panel Śledzenia zawsze granatowy). Po wyjściu wraca ustawienie motywu.
 */
@Composable
fun StatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    val themeIsLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val controller = remember(view) {
        (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
    } ?: return
    SideEffect { controller.isAppearanceLightStatusBars = dark }
    DisposableEffect(controller, themeIsLight) {
        onDispose { controller.isAppearanceLightStatusBars = themeIsLight }
    }
}

/** Jasny pasek pod zegarem i baterią, żeby dało się je odczytać na mapie. */
@Composable
fun MapStatusBarScrim(modifier: Modifier = Modifier) {
    Spacer(modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Color.White.copy(alpha = 0.72f)))
}

/** Powrót i akcje ekranu jako okrągłe przyciski na mapie. */
@Composable
fun MapFloatingBar(onBack: () -> Unit, backTag: String, actions: @Composable () -> Unit) {
    Column {
        MapStatusBarScrim()
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MapControlButton(Icons.AutoMirrored.Filled.ArrowBack, "Wróć", onBack, Modifier.testTag(backTag))
            actions()
        }
    }
}

/** Tytuł panelu z dołu. */
@Composable
fun SheetHeading(title: String, subtitle: String, sheet: MapSheetControl) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        SheetChevron(sheet)
    }
}

/** Okrągły przycisk na mapie. [active] = warstwa włączona. */
@Composable
fun MapControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    size: Dp = 46.dp
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (active) colors.primary else colors.surface,
        contentColor = if (active) colors.onPrimary else colors.onSurface,
        shadowElevation = 4.dp,
        modifier = modifier.size(size)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, modifier = Modifier.size(size * 0.48f))
        }
    }
}

/** Prędkość na mapie: duża liczba w kółku. */
@Composable
fun SpeedBubble(speedKmh: Double, modifier: Modifier = Modifier, tooFast: Boolean = false) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
        modifier = modifier.size(74.dp).testTag("map_speed")
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                "%.0f".format(speedKmh.coerceAtLeast(0.0)),
                style = MaterialTheme.typography.headlineMedium,
                color = if (tooFast) MaterialTheme.appColors.danger else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text("km/h", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Granatowy panel u góry mapy, zaokrąglony od dołu, sięga pod pasek stanu. */
@Composable
fun MapTopPanel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val c = MaterialTheme.appColors
    Surface(
        color = c.hero,
        contentColor = c.heroContent,
        shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth().then(
            if (onClick != null) Modifier.clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)).clickable(onClick = onClick) else Modifier
        )
    ) {
        Column {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) { content() }
        }
    }
}

// --- Pasek całej trasy ---

/** Punkt na pasku trasy. */
data class RouteBarStop(val id: Long, val number: Int, val done: Boolean, val missed: Boolean = false)

/** Element paska po ułożeniu: kółko punktu, zwinięta grupa albo miejsce, w którym jesteśmy. */
internal sealed interface RouteBarItem {
    data class Stop(val stop: RouteBarStop, val next: Boolean) : RouteBarItem
    /** Zaliczone punkty, które się nie zmieściły. */
    data class DoneGroup(val count: Int) : RouteBarItem
    data class More(val count: Int) : RouteBarItem
    data object Position : RouteBarItem
}

/**
 * Układa pasek: zaliczone, nasza pozycja, najbliższy punkt i kolejne. Gdy punktów jest więcej niż miejsc,
 * zaliczone zwijają się do liczby, a dalsze do „+N”, żeby najbliższe zawsze było widać.
 */
internal fun routeBarItems(stops: List<RouteBarStop>, nextId: Long?, slots: Int): List<RouteBarItem> {
    if (stops.isEmpty() || slots < 3) return emptyList()
    val handled = stops.filter { it.done || it.missed }
    val open = stops.filterNot { it.done || it.missed }
    val next = open.firstOrNull { it.id == nextId } ?: open.firstOrNull()
    val ahead = listOfNotNull(next) + open.filter { it.id != next?.id }

    val free = slots - 1
    val doneSlots = when {
        handled.isEmpty() -> 0
        handled.size + ahead.size <= free -> handled.size
        else -> minOf(handled.size, maxOf(1, free - ahead.size))
    }
    val aheadSlots = free - doneSlots
    return buildList {
        if (doneSlots == handled.size) handled.forEach { add(RouteBarItem.Stop(it, next = false)) }
        else {
            add(RouteBarItem.DoneGroup(handled.size - (doneSlots - 1)))
            handled.takeLast(doneSlots - 1).forEach { add(RouteBarItem.Stop(it, next = false)) }
        }
        add(RouteBarItem.Position)
        if (ahead.size <= aheadSlots) ahead.forEach { add(RouteBarItem.Stop(it, next = it.id == next?.id)) }
        else {
            ahead.take(aheadSlots - 1).forEach { add(RouteBarItem.Stop(it, next = it.id == next?.id)) }
            add(RouteBarItem.More(ahead.size - (aheadSlots - 1)))
        }
    }
}

/** Punkty do paska z tych samych danych, które są na mapie. Numery zgadzają się z pinezkami. */
fun routeBarStops(places: List<PlaceEntity>, doneIds: Set<Long>, missedIds: Set<Long>): List<RouteBarStop> =
    places.mapIndexed { i, p -> RouteBarStop(p.id, i + 1, done = p.id in doneIds, missed = p.id in missedIds) }

/** Pionowy pasek całej trasy przy krawędzi mapy; odcinek do najbliższego punktu ma kolor korka. */
@Composable
fun RouteBar(
    stops: List<RouteBarStop>,
    nextId: Long?,
    level: TrafficEta.Level?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier) {
        val slot = 38.dp
        val items = routeBarItems(stops, nextId, ((maxHeight - 16.dp) / slot).toInt())
        if (items.isEmpty()) return@BoxWithConstraints
        val done = stops.count { it.done }
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 4.dp,
            modifier = Modifier.width(46.dp).testTag("route_bar").clearAndSetSemantics {
                contentDescription = "Trasa: zaliczone $done z ${stops.size}. Rozwiń szczegóły"
                onClick { onClick(); true }
            }
        ) {
            Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val positionAt = items.indexOf(RouteBarItem.Position)
                items.forEachIndexed { i, item ->
                    // Linia przed kółkiem i za nim: szara = przejechane, kolor = odcinek do najbliższego, jasna = dalej
                    fun lineColor(segment: Int): Color? = when {
                        segment < 0 || segment >= items.lastIndex -> null
                        segment < positionAt -> MapColors.spineDone
                        segment == positionAt -> when (level) {
                            TrafficEta.Level.HEAVY -> MapColors.end
                            TrafficEta.Level.SLOW -> MapColors.spineJam
                            else -> MapColors.route
                        }
                        else -> MapColors.spineAhead
                    }
                    Box(Modifier.width(46.dp).height(slot), contentAlignment = Alignment.Center) {
                        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.width(7.dp).weight(1f).background(lineColor(i - 1) ?: Color.Transparent))
                            Box(Modifier.width(7.dp).weight(1f).background(lineColor(i) ?: Color.Transparent))
                        }
                        when (item) {
                            RouteBarItem.Position -> Box(
                                Modifier.size(28.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Default.Navigation, null, tint = MapColors.location, modifier = Modifier.size(24.dp)) }
                            is RouteBarItem.DoneGroup -> BarCircle(MapColors.routeStopVisited) { BarText("${item.count}") }
                            is RouteBarItem.More -> BarCircle(MapColors.idleLocation) { BarText("+${item.count}") }
                            is RouteBarItem.Stop -> when {
                                item.stop.done -> BarCircle(MapColors.routeStopVisited) { BarIcon(Icons.Default.Check) }
                                item.stop.missed -> BarCircle(MapColors.end) { BarIcon(Icons.Default.Close) }
                                item.next -> BarCircle(MaterialTheme.colorScheme.onSurface, 25.dp) {
                                    BarText("${item.stop.number}", MaterialTheme.colorScheme.surface)
                                }
                                else -> BarCircle(MapColors.idleLocation) { BarText("${item.stop.number}") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarCircle(color: Color, size: Dp = 22.dp, content: @Composable () -> Unit) {
    Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun BarIcon(icon: ImageVector) = Icon(icon, null, tint = Color.White, modifier = Modifier.size(14.dp))

@Composable
private fun BarText(text: String, color: Color = Color.White) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)

/** Liczba z podpisem w panelu („38,3 km / dystans”). */
@Composable
fun SheetStat(value: String, unit: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        ValueWithUnit(
            value = value,
            unit = unit,
            color = MaterialTheme.colorScheme.onSurface,
            unitColor = MaterialTheme.colorScheme.onSurfaceVariant,
            valueStyle = MaterialTheme.typography.headlineSmall
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
