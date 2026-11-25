package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.ThumbsUpDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.drivers.DriverReview
import com.example.data.drivers.PlateInfo
import com.example.data.drivers.RankEntry
import com.example.data.share.GroupShareRepository
import com.example.ui.components.AppCard
import com.example.ui.components.CardHeader
import com.example.ui.components.HeroSurface
import com.example.ui.components.IconBadge
import com.example.ui.components.Pill
import com.example.ui.components.SectionTitle
import com.example.ui.components.StatTile
import com.example.ui.theme.appColors
import com.example.ui.viewmodel.DriversTab
import com.example.ui.viewmodel.DriversUiState
import com.example.ui.viewmodel.DriversViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Zasady, które użytkownik akceptuje przy zakładaniu konta (wymóg Google Play dla treści użytkowników). */
private const val RULES =
    "Oceniaj styl jazdy, nie ludzi. Bez danych osobowych (imion, telefonów, adresów), wulgaryzmów i oskarżeń o przestępstwa. " +
        "Każdą opinię można zgłosić – po 3 zgłoszeniach jest ukrywana. Nie korzystaj z aplikacji podczas jazdy."

/** Zakładka „Kierowcy”: ranking najlepszych i najgorszych kierowców, ocenianie po numerze rejestracyjnym. */
@Composable
fun DriversScreen(viewModel: DriversViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsState()
    DriversScreenContent(
        state = state,
        actions = DriversActions(
            login = viewModel::login,
            register = viewModel::register,
            logout = viewModel::logout,
            selectTab = viewModel::selectTab,
            setWorst = viewModel::setWorst,
            refreshRanking = { viewModel.loadRanking() },
            setQuery = viewModel::setQuery,
            search = { viewModel.search() },
            openPlate = viewModel::openPlate,
            rate = viewModel::rate,
            report = viewModel::report,
            deleteAccount = { viewModel.deleteAccount() },
            clearMessages = viewModel::clearMessages,
        ),
        modifier = modifier
    )
}

/** Akcje ekranu (oddzielone od ViewModelu, żeby dało się go podejrzeć z przykładowymi danymi). */
data class DriversActions(
    val login: (email: String, password: String) -> Unit = { _, _ -> },
    val register: (email: String, password: String, nickname: String, plate: String) -> Unit = { _, _, _, _ -> },
    val logout: () -> Unit = {},
    val selectTab: (DriversTab) -> Unit = {},
    val setWorst: (Boolean) -> Unit = {},
    val refreshRanking: () -> Unit = {},
    val setQuery: (String) -> Unit = {},
    val search: () -> Unit = {},
    val openPlate: (String) -> Unit = {},
    val rate: (rating: Int, comment: String) -> Unit = { _, _ -> },
    val report: (Int) -> Unit = {},
    val deleteAccount: () -> Unit = {},
    val clearMessages: () -> Unit = {},
)

@Composable
fun DriversScreenContent(state: DriversUiState, actions: DriversActions, modifier: Modifier = Modifier) {
    val appColors = MaterialTheme.appColors
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text("Oceń kierowcę", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Kierowcy", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
        }

        state.error?.let { Banner(it, appColors.danger, appColors.dangerContainer, actions.clearMessages, "drivers_error") }
        state.message?.let { Banner(it, appColors.success, appColors.success.copy(alpha = 0.12f), actions.clearMessages, "drivers_message") }

        if (!state.loggedIn) {
            AuthContent(busy = state.busy, onLogin = actions.login, onRegister = actions.register)
            return@Column
        }

        // Ranking / Oceń / Profil
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(DriversTab.RANKING, "Ranking", Icons.Default.EmojiEvents),
                Triple(DriversTab.RATE, "Oceń", Icons.Default.Search),
                Triple(DriversTab.PROFILE, "Profil", Icons.Default.Person),
            ).forEach { (tab, label, icon) ->
                FilterChip(
                    selected = state.tab == tab,
                    onClick = { actions.selectTab(tab) },
                    label = { Text(label) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("drivers_tab_${tab.name.lowercase()}")
                )
            }
        }

        when (state.tab) {
            DriversTab.RANKING -> RankingContent(state, actions)
            DriversTab.RATE -> RateContent(state, actions)
            DriversTab.PROFILE -> ProfileContent(state, actions)
        }
    }
}

@Composable
private fun Banner(text: String, color: Color, container: Color, onClick: () -> Unit, tag: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = container,
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    ) {
        Text(text, color = color, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
    }
}

// ---------- Logowanie i rejestracja ----------

@Composable
private fun AuthContent(
    busy: Boolean,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String) -> Unit,
) {
    val appColors = MaterialTheme.appColors
    val context = LocalContext.current
    var registerMode by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var plate by remember { mutableStateOf("") }
    var accepted by remember { mutableStateOf(false) }

    HeroSurface {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("RANKING KIEROWCÓW", style = MaterialTheme.typography.labelSmall, color = appColors.heroContentMuted)
                Text(
                    "Oceń styl jazdy po numerze rejestracyjnym",
                    style = MaterialTheme.typography.titleLarge,
                    color = appColors.heroContent
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Zobacz najlepszych i najgorszych kierowców w Polsce i sprawdź, jak oceniają Ciebie.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = appColors.heroContentMuted
                )
            }
        }
    }

    AppCard {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !registerMode, onClick = { registerMode = false }, label = { Text("Zaloguj się") },
                modifier = Modifier.testTag("drivers_mode_login"))
            FilterChip(selected = registerMode, onClick = { registerMode = true }, label = { Text("Załóż konto") },
                modifier = Modifier.testTag("drivers_mode_register"))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = email, onValueChange = { email = it.trim() }, label = { Text("E-mail") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drivers_email")
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text(if (registerMode) "Hasło (min. 8 znaków)" else "Hasło") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drivers_password")
        )
        if (registerMode) {
            OutlinedTextField(
                value = nickname, onValueChange = { nickname = it.take(24) }, label = { Text("Pseudonim (widoczny przy opiniach)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drivers_nickname")
            )
            OutlinedTextField(
                value = plate, onValueChange = { plate = it.uppercase().take(10) }, label = { Text("Twój numer rejestracyjny (opcjonalnie)") },
                supportingText = { Text("Zobaczysz, jak oceniają Cię inni. Własnego numeru nie da się ocenić.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("drivers_own_plate")
            )
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.clickable { accepted = !accepted }) {
                Checkbox(checked = accepted, onCheckedChange = { accepted = it }, modifier = Modifier.testTag("drivers_accept_rules"))
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    Text("Akceptuję zasady oceniania:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(RULES, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GroupShareRepository.PRIVACY_POLICY_URL)))
                            } catch (_: Exception) {
                            }
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) { Text("Polityka prywatności", style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { if (registerMode) onRegister(email, password, nickname, plate) else onLogin(email, password) },
            enabled = !busy && email.isNotBlank() && password.isNotBlank() && (!registerMode || (accepted && nickname.isNotBlank())),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drivers_auth_submit")
        ) {
            if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text(if (registerMode) "Załóż konto" else "Zaloguj się")
        }
    }
}

// ---------- Ranking ----------

@Composable
private fun RankingContent(state: DriversUiState, actions: DriversActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !state.worst, onClick = { actions.setWorst(false) }, label = { Text("Najlepsi") },
            modifier = Modifier.testTag("drivers_best"))
        FilterChip(selected = state.worst, onClick = { actions.setWorst(true) }, label = { Text("Najgorsi") },
            modifier = Modifier.testTag("drivers_worst"))
    }
    val list = state.ranking
    when {
        list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        list.isEmpty() -> AppCard {
            Text(
                "Ranking jest jeszcze pusty. Do rankingu trafia numer z co najmniej 3 ocenami – oceń kogoś w zakładce „Oceń”.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        else -> list.forEach { e -> RankRow(e) { actions.openPlate(e.plate) } }
    }
}

@Composable
private fun RankRow(e: RankEntry, onClick: () -> Unit) {
    AppCard(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.testTag("drivers_rank_${e.plate}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "${e.position}.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                LicensePlate(e.plate)
                Text("${e.votes} ${votesLabel(e.votes)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            RatingPill(e.avg)
        }
    }
}

/** Numer w stylu polskiej tablicy rejestracyjnej (pasek „PL” z boku). */
@Composable
private fun LicensePlate(plate: String, large: Boolean = false) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier = Modifier
            .height(IntrinsicSize.Min)
            .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), shape)
            .background(MaterialTheme.colorScheme.surface, shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp))
                .padding(horizontal = if (large) 6.dp else 4.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Text("PL", color = MaterialTheme.colorScheme.onPrimary, fontSize = if (large) 11.sp else 9.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 2.dp))
        }
        Text(
            formatPlate(plate),
            style = if (large) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = if (large) 12.dp else 8.dp, vertical = 2.dp)
        )
    }
}

/** „WA12345” → „WA 12345” (wyróżnik powiatu i reszta, jak na tablicy). */
private fun formatPlate(p: String): String {
    val letters = p.takeWhile { it.isLetter() }.length.coerceIn(2, 3)
    return if (p.length > letters + 1) p.substring(0, letters) + " " + p.substring(letters) else p
}

@Composable
private fun ratingColor(avg: Double): Color {
    val c = MaterialTheme.appColors
    return when {
        avg >= 4.0 -> c.success
        avg >= 2.5 -> c.warning
        else -> c.danger
    }
}

@Composable
private fun RatingPill(avg: Double) {
    Pill(String.format(Locale("pl", "PL"), "★ %.2f", avg), ratingColor(avg))
}

private fun votesLabel(n: Int) = when {
    n == 1 -> "ocena"
    n % 10 in 2..4 && n % 100 !in 12..14 -> "oceny"
    else -> "ocen"
}

// ---------- Oceń ----------

@Composable
private fun RateContent(state: DriversUiState, actions: DriversActions) {
    val appColors = MaterialTheme.appColors
    AppCard {
        CardHeader(
            title = "Znajdź numer",
            subtitle = "Wpisz numer rejestracyjny pojazdu",
            icon = Icons.Default.Search,
            iconTint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.query,
                onValueChange = actions.setQuery,
                label = { Text("Numer rejestracyjny") },
                placeholder = { Text("np. WA12345") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { actions.search() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("drivers_query")
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = actions.search, enabled = !state.busy, modifier = Modifier.testTag("drivers_search")) {
                Icon(Icons.Default.Search, contentDescription = "Szukaj")
            }
        }
        Text(
            "Nie oceniaj podczas jazdy – zrób to po zatrzymaniu.",
            style = MaterialTheme.typography.bodySmall,
            color = appColors.warning,
            modifier = Modifier.padding(top = 6.dp)
        )
    }

    val p = state.plate ?: return
    PlateCard(p)
    RateCard(p, busy = state.busy, onRate = actions.rate)

    if (p.reviews.isNotEmpty()) {
        SectionTitle(title = "Opinie (${p.reviews.size})")
        p.reviews.forEach { r -> ReviewRow(r, onReport = { actions.report(r.id) }) }
    }
}

@Composable
private fun PlateCard(p: PlateInfo) {
    AppCard(modifier = Modifier.testTag("drivers_plate_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { LicensePlate(p.plate, large = true) }
            if (p.avg != null) RatingPill(p.avg)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Średnia",
                value = p.avg?.let { String.format(Locale("pl", "PL"), "%.2f", it) } ?: "–",
                icon = Icons.Default.Star,
                accent = MaterialTheme.appColors.warning,
                caption = "w skali 1–5",
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "Oceny",
                value = "${p.votes}",
                icon = Icons.Default.ThumbsUpDown,
                accent = MaterialTheme.appColors.info,
                caption = if (p.ranked) "w rankingu" else "min. 3 do rankingu",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RateCard(p: PlateInfo, busy: Boolean, onRate: (Int, String) -> Unit) {
    val appColors = MaterialTheme.appColors
    var rating by remember(p.plate) { mutableIntStateOf(0) }
    var comment by remember(p.plate) { mutableStateOf("") }
    AppCard(modifier = Modifier.testTag("drivers_rate_card")) {
        Text("Twoja ocena", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Row {
            (1..5).forEach { s ->
                IconButton(onClick = { rating = s }, modifier = Modifier.testTag("drivers_star_$s")) {
                    Icon(
                        if (s <= rating) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "$s",
                        tint = if (s <= rating) appColors.warning else MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }
        OutlinedTextField(
            value = comment,
            onValueChange = { if (it.length <= 300) comment = it },
            label = { Text("Komentarz o stylu jazdy (opcjonalnie)") },
            supportingText = { Text("${comment.length}/300 · bez danych osobowych i wulgaryzmów") },
            minLines = 2,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drivers_comment")
        )
        Button(
            onClick = { onRate(rating, comment) },
            enabled = rating > 0 && !busy,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drivers_rate_submit")
        ) { Text("Zapisz ocenę") }
    }
}

@Composable
private fun ReviewRow(r: DriverReview, onReport: () -> Unit) {
    val appColors = MaterialTheme.appColors
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Zgłosić opinię?") },
            text = { Text("Zgłoś opinię, jeśli zawiera dane osobowe, wulgaryzmy albo oskarżenia. Po 3 zgłoszeniach zostanie ukryta.") },
            confirmButton = {
                TextButton(onClick = { confirm = false; onReport() }, modifier = Modifier.testTag("drivers_report_confirm")) { Text("Zgłoś") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Anuluj") } }
        )
    }
    AppCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(modifier = Modifier.weight(1f)) {
                (1..5).forEach { s ->
                    Icon(
                        if (s <= r.rating) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = null,
                        tint = if (s <= r.rating) appColors.warning else MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(onClick = { confirm = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Flag, contentDescription = "Zgłoś opinię", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
            }
        }
        r.comment?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 4.dp))
        }
        Text(
            listOfNotNull(r.author, r.createdAt?.let { reviewDate(it) }).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun reviewDate(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale("pl", "PL")).format(Date(ms))

// ---------- Profil ----------

@Composable
private fun ProfileContent(state: DriversUiState, actions: DriversActions) {
    val appColors = MaterialTheme.appColors
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć konto?") },
            text = { Text("Trwale usuniemy Twoje konto i wszystkie opinie, które napisałeś. Trasy w Dzienniku Tras zostaną bez zmian.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmDelete = false; actions.deleteAccount() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("drivers_delete_confirm")
                ) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }

    val me = state.profile
    if (me == null) {
        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(me.nickname.firstOrNull()?.uppercase() ?: "?", style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onPrimary)
            }
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(me.nickname, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(me.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(
                label = "Jak Cię oceniają",
                value = me.myAvg?.let { String.format(Locale("pl", "PL"), "%.2f", it) } ?: "–",
                icon = Icons.Default.Star,
                accent = appColors.warning,
                caption = if (me.plate == null) "dodaj numer przy rejestracji" else "${me.myVotes} ${votesLabel(me.myVotes)}",
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "Wystawione",
                value = "${me.reviewsGiven}",
                icon = Icons.Default.ThumbsUpDown,
                accent = appColors.info,
                caption = "opinii",
                modifier = Modifier.weight(1f)
            )
        }
        me.plate?.let {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Twój pojazd: ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LicensePlate(it)
            }
        }
    }

    AppCard {
        Text("Zasady oceniania", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(RULES, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp))
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        TextButton(onClick = actions.logout, modifier = Modifier.testTag("drivers_logout")) { Text("Wyloguj") }
        TextButton(
            onClick = { confirmDelete = true },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.testTag("drivers_delete_account")
        ) { Text("Usuń konto i opinie") }
    }
    Text(
        "„Oceń kierowcę” ma osobne konto niż grupy w Dzienniku Tras.",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}
