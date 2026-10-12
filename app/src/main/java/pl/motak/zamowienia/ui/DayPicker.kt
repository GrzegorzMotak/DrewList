package pl.motak.zamowienia.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.motak.zamowienia.data.Capacity
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Stats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Kolory obciążenia dnia: zielony < 50%, pomarańczowy 50–99%, czerwony ≥ 100%, szary = dzień wolny. */
object LoadColors {
    val green = Color(0xFF2E9E3F)
    val orange = Color(0xFFFFA000)
    val red = Color(0xFFD32F2F)
    val gray = Color(0xFF7A7A7A)
    /** Pełne (nieprzezroczyste) tło komórki kalendarza – mocne, wyraźnie różne kolory w jasnym i ciemnym motywie. */
    fun cellBg(c: Color, dark: Boolean): Color = when (c) {
        green -> if (dark) Color(0xFF237A31) else Color(0xFF43B055)
        orange -> if (dark) Color(0xFFE08A00) else Color(0xFFFFB300)
        red -> if (dark) Color(0xFFC62828) else Color(0xFFE53935)
        else -> if (dark) Color(0xFF2A2A2A) else Color(0xFFE2E2E2)
    }
    /** Kolor cyfry na danym tle: biały na zielonym/czerwonym, czarny na pomarańczowym, przygaszony na dniu wolnym. */
    fun cellFg(c: Color, dark: Boolean): Color = when (c) {
        green, red -> Color.White
        orange -> Color(0xFF111111)
        else -> if (dark) Color(0xFF9A9A9A) else Color(0xFF5A5A5A)
    }
    fun of(load: Double, limit: Double, working: Boolean): Color = when {
        !working -> gray
        load >= limit - 1e-9 && load > 0 -> red
        load >= limit * 0.5 -> orange
        else -> green
    }
}

/** Mała kropka koloru obciążenia (chip „Wolny termin”, nagłówki dni). */
@Composable
fun LoadDot(color: Color, size: androidx.compose.ui.unit.Dp = 9.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

private val plLocale = java.util.Locale.forLanguageTag("pl-PL")

fun monthTitle(m: YearMonth): String =
    m.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, plLocale).replaceFirstChar { it.uppercase() } + " " + m.year

/** Nagłówek miesiąca z dużymi strzałkami (poprzedni / następny) – cel dotyku 56 dp. */
@Composable
fun MonthHeader(month: YearMonth, onMonth: (YearMonth) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }, Modifier.size(56.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Poprzedni miesiąc", Modifier.size(36.dp))
        }
        Text(monthTitle(month), Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        IconButton(onClick = { onMonth(month.plusMonths(1)) }, Modifier.size(56.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Następny miesiąc", Modifier.size(36.dp))
        }
    }
}

/** Przesunięcie palcem w poziomie = poprzedni / następny miesiąc. */
fun Modifier.swipeMonths(month: YearMonth, onMonth: (YearMonth) -> Unit): Modifier = pointerInput(month) {
    var dx = 0f
    detectHorizontalDragGestures(
        onDragStart = { dx = 0f },
        onDragEnd = { if (dx > 90f) onMonth(month.minusMonths(1)) else if (dx < -90f) onMonth(month.plusMonths(1)); dx = 0f },
        onDragCancel = { dx = 0f },
        onHorizontalDrag = { _, d -> dx += d },
    )
}

/** Siatka miesiąca z kolorowaniem obciążenia. [onTap] – wybór dnia, [onLong] – przełączenie dzień pracy / wolny. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MonthGrid(
    month: YearMonth, selected: LocalDate?, orders: List<Order>, excludeId: Long?, limit: Double,
    isWorking: (LocalDate) -> Boolean, onTap: (LocalDate) -> Unit, onLong: (LocalDate) -> Unit,
    cellHeight: androidx.compose.ui.unit.Dp = 66.dp,
    /** Gotowe obciążenie dni (np. kalendarz z mp zrealizowanymi); null = liczone z [orders]. */
    loadOverride: Map<LocalDate, Double>? = null,
    /** Nazwa święta dla dnia (null = brak) – czerwona kropka w komórce i lista świąt pod siatką. */
    holiday: (LocalDate) -> String? = { null },
    /** Długości drewna na dzień (null = liczone z [orders]). */
    lengthsOverride: Map<LocalDate, Map<String, Double>>? = null,
    /** Dni, w których wszystkie zamówienia są zrealizowane (były, żadne nie jest otwarte) – przygaszone jak przed 1.43. */
    doneDays: Set<LocalDate> = emptySet(),
) {
    val today = LocalDate.now()
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value - 1
    // obciążenie wszystkich dni liczone raz na miesiąc / zmianę listy (nie osobno dla każdej komórki przy każdej rekompozycji)
    val loads = loadOverride ?: remember(orders, excludeId) { Capacity.loadByDay(if (excludeId == null) orders else orders.filter { it.localId != excludeId }) }
    val lengths = lengthsOverride ?: remember(orders, excludeId) { Capacity.lengthsByDay(if (excludeId == null) orders else orders.filter { it.localId != excludeId }) }
    Row(Modifier.fillMaxWidth()) {
        listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd").forEach {
            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val cells = lead + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    for (r in 0 until rows) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (c in 0 until 7) {
                val n = r * 7 + c - lead + 1
                if (n < 1 || n > month.lengthOfMonth()) { Spacer(Modifier.weight(1f).height(cellHeight)); continue }
                val d = month.atDay(n)
                val working = isWorking(d)
                val load = loads[d] ?: 0.0
                val col = LoadColors.of(load, limit, working)
                val shape = RoundedCornerShape(10.dp)
                val isSel = d == selected
                val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                val allDone = d in doneDays
                // dzień tylko ze zrealizowanymi: dawny styl – półprzezroczysty kolor i przygaszona cyfra
                val bg = if (allDone) col.copy(alpha = 0.28f) else LoadColors.cellBg(col, dark)
                val fg = if (allDone) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f) else LoadColors.cellFg(col, dark)
                val isHoliday = holiday(d) != null
                Box(
                    Modifier.weight(1f).height(cellHeight).clip(shape)
                        .background(bg)
                        .then(if (isSel) Modifier.border(4.dp, MaterialTheme.colorScheme.primary, shape)
                              else if (d == today) Modifier.border(2.5.dp, if (dark) Color.White else Color.Black, shape) else Modifier)
                        .combinedClickable(onClick = { onTap(d) }, onLongClick = { onLong(d) }),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isHoliday) Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(12.dp).clip(CircleShape).background(HolidayRed).border(1.5.dp, Color.White, CircleShape))
                    if (d == today) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).width(14.dp).height(3.dp).clip(CircleShape).background(fg))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$n", fontSize = 20.sp, fontWeight = if (isSel || d == today || working) FontWeight.ExtraBold else FontWeight.Normal,
                            textDecoration = if (isHoliday) androidx.compose.ui.text.style.TextDecoration.Underline else null,
                            color = fg)
                        if (load > 0) Text(Stats.fmtNum(load), fontSize = 12.sp, lineHeight = 13.sp, color = fg.copy(alpha = 0.95f), softWrap = false)
                        // przeważająca długość drewna (np. „33cm”, remis „25/33”)
                        Capacity.dominantLength(lengths[d])?.let { L ->
                            Text(L, fontSize = 10.sp, lineHeight = 11.sp, fontWeight = FontWeight.SemiBold, color = fg, softWrap = false)
                        }
                    }
                }
            }
        }
    }
    // święta miesiąca pod siatką (wybrany dzień pogrubiony)
    val hs = month.let { m -> (1..m.lengthOfMonth()).mapNotNull { n -> m.atDay(n).let { d -> holiday(d)?.let { d to it } } } }
    hs.forEach { (d, name) ->
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadDot(HolidayRed, 9.dp); Spacer(Modifier.width(8.dp))
            Text("${d.dayOfMonth}.${"%02d".format(d.monthValue)} – $name", fontSize = 15.sp, fontWeight = if (d == selected) FontWeight.Bold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Święto: fioletowy znaczek z białą obwódką + podkreślona cyfra (czerwień zostaje dla „pełnego” dnia). */
val HolidayRed = Color(0xFF8E24AA)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun LoadLegend(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(LoadColors.green to "lekko (<50%)", LoadColors.orange to "≥50%", LoadColors.red to "pełny", LoadColors.gray to "wolne", HolidayRed to "święto (podkreślone)").forEach { (c, t) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadDot(c, 16.dp); Spacer(Modifier.width(6.dp))
                Text(t, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, softWrap = false, maxLines = 1)
            }
        }
    }
}

/** Wybór terminu: prawie pełnoekranowy kalendarz z obciążeniem dni; dotknięcie = wybór, długie przytrzymanie = dzień pracy / wolny. */
@Composable
fun DayPickerDialog(
    initial: LocalDate?, orders: List<Order>, excludeId: Long?, limit: Double,
    isWorking: (LocalDate) -> Boolean, onPick: (LocalDate) -> Unit, onToggleWorking: (LocalDate) -> Unit, onDismiss: () -> Unit,
    holiday: (LocalDate) -> String? = { null },
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) { DayPickerContent(initial, orders, excludeId, limit, isWorking, onPick, onToggleWorking, onDismiss, holiday) }
}

@Composable
fun DayPickerContent(
    initial: LocalDate?, orders: List<Order>, excludeId: Long?, limit: Double,
    isWorking: (LocalDate) -> Boolean, onPick: (LocalDate) -> Unit, onToggleWorking: (LocalDate) -> Unit, onDismiss: () -> Unit,
    holiday: (LocalDate) -> String? = { null },
) {
    var month by remember { mutableStateOf(YearMonth.from(initial ?: LocalDate.now())) }
    androidx.compose.material3.Surface(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 24.dp), shape = RoundedCornerShape(24.dp), tonalElevation = 6.dp) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            MonthHeader(month, { month = it })
            Spacer(Modifier.size(8.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).swipeMonths(month) { month = it }) {
                MonthGrid(month, initial, orders, excludeId, limit, isWorking, onTap = { onPick(it) }, onLong = onToggleWorking, holiday = holiday)
                Spacer(Modifier.size(14.dp))
                LoadLegend()
                Text("Dotknij dzień = wybierz • przytrzymaj = dzień pracy / wolny • przesuń palcem = inny miesiąc • liczba = zaplanowane mp (limit ${Stats.fmtNum(limit)})",
                    Modifier.padding(top = 8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onDismiss, Modifier.height(52.dp)) { Text("Zamknij", fontSize = 18.sp) }
                androidx.compose.material3.FilledTonalButton(onClick = { month = YearMonth.now(); onPick(LocalDate.now()) }, Modifier.height(52.dp)) { Text("Dziś", fontSize = 18.sp) }
            }
        }
    }
}
