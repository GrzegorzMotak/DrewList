package pl.motak.zamowienia.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.Period
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.data.StatsResult
import java.time.LocalDate

@Composable
fun StatsScreen(vm: MainViewModel) {
    val st by vm.stats.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.loadStats() }
    val s = st ?: run {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    StatsContent(s, onBack = { vm.screen.value = Screen.List }, onSettings = { vm.screen.value = Screen.Settings })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsContent(s: StatsResult, onBack: () -> Unit, onSettings: () -> Unit, today: LocalDate = LocalDate.now()) {
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Statystyki") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ---- Dzisiaj (wyróżnione)
            val dark = isDarkTheme()
            Surface(shape = MaterialTheme.shapes.large, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                Column(
                    Modifier
                        .background(Brush.linearGradient(if (dark) listOf(Color(0xFF1E1E22), Color(0xFF34343A)) else listOf(Wood.BarkDark, Wood.Oak)), MaterialTheme.shapes.large)
                        .padding(20.dp)
                ) {
                    Text("DZISIAJ", style = MaterialTheme.typography.labelLarge, color = if (dark) Color(0xFFB4B4BA) else Wood.AmberSoft)
                    Text(Stats.fmtMp(s.today.mp), style = MaterialTheme.typography.displaySmall, color = Color.White)
                    Text(Stats.fmtMoney(s.today.money), style = MaterialTheme.typography.headlineSmall, color = if (dark) Anthracite.Accent else Wood.Amber)
                    Spacer(Modifier.height(4.dp))
                    Text("${dostawy(s.today.count)} zrealizowanych", style = MaterialTheme.typography.bodyMedium, color = if (dark) Color(0xFFD0D0D4) else Wood.Sand)
                    Spacer(Modifier.height(12.dp))
                    Surface(shape = MaterialTheme.shapes.small, color = Color(0x33FFFFFF), contentColor = Color.White) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DateRange, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("Zaplanowane na dziś (${s.plannedToday.count})", style = MaterialTheme.typography.labelMedium)
                                Text("${Stats.fmtMp(s.plannedToday.mp)} • ${Stats.fmtMoney(s.plannedToday.money)}",
                                    style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PeriodCard("Ten tydzień", s.week, Modifier.weight(1f))
                PeriodCard("Ten miesiąc", s.month, Modifier.weight(1f))
            }
            PeriodCard("Rok ${today.year}", s.year, Modifier.fillMaxWidth())
            if (s.unpaid.count > 0) UnpaidCard(s)
            if (s.cancelledMonth > 0) {
                Text(
                    "Rezygnacje w tym miesiącu: ${s.cancelledMonth} (nie są liczone w statystykach)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // ---- wykres
            var tab by remember { mutableIntStateOf(0) }
            ElevatedCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        listOf("Tydzień", "Rok").forEachIndexed { i, label ->
                            SegmentedButton(
                                selected = tab == i, onClick = { tab = i },
                                shape = SegmentedButtonDefaults.itemShape(i, 2),
                            ) { Text(label) }
                        }
                    }
                    if (tab == 0) BarChart(s.weekDays, listOf("pn", "wt", "śr", "cz", "pt", "sb", "nd"), today.dayOfWeek.value - 1)
                    else BarChart(s.yearMonths, listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru"), today.monthValue - 1)
                    Text("mp zrealizowanych dostaw • dane zapisane tylko w telefonie",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = onSettings) { Text("Zmień ceny w Ustawieniach") }
        }
    }
}

@Composable
private fun PeriodCard(title: String, p: Period, modifier: Modifier = Modifier) {
    ElevatedCard(shape = MaterialTheme.shapes.large, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(Stats.fmtMp(p.mp), style = MaterialTheme.typography.headlineSmall)
            Text(Stats.fmtMoney(p.money), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.tertiary)
            Text(dostawy(p.count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (p.unpaidMp > 0) Text("w tym ${Stats.fmtMp(p.unpaidMp)} do zapłaty (bez kwoty)", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun BarChart(values: List<Double>, labels: List<String>, highlight: Int) {
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val dark = isDarkTheme()
    val barColor = if (dark) Color(0xFF6E6E76) else MaterialTheme.colorScheme.primary
    val hiColor = if (dark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Column {
        Row(Modifier.fillMaxWidth()) {
            values.forEach { v ->
                Text(
                    if (v > 0) Stats.fmtMp(v).removeSuffix(" mp") else "",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1,
                )
            }
        }
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val n = values.size
            val slot = size.width / n
            val bw = slot * 0.6f
            values.forEachIndexed { i, v ->
                val x = i * slot + (slot - bw) / 2
                drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 3))
                val h = (v / max * size.height).toFloat()
                if (h > 0f) drawRoundRect(
                    if (i == highlight) hiColor else barColor,
                    Offset(x, size.height - h), Size(bw, h), CornerRadius(bw / 3)
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEachIndexed { i, l ->
                Text(
                    l, style = MaterialTheme.typography.labelSmall,
                    color = if (i == highlight) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1,
                )
            }
        }
    }
}

/** Polska odmiana: 1 dostawa, 2–4 dostawy, 5+ dostaw (12–14 dostaw). */
fun dostawy(n: Int): String {
    val word = when {
        n == 1 -> "dostawa"
        n % 10 in 2..4 && n % 100 !in 12..14 -> "dostawy"
        else -> "dostaw"
    }
    return "$n $word"
}

/** "Do zapłaty" – zrealizowane z "Zapłaci później"; po rozwinięciu lista. Zarobek liczony dopiero po "Zapłacono". */
@Composable
private fun UnpaidCard(s: StatsResult) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    ElevatedCard(onClick = { open = !open }, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PayLaterBadge()
                Spacer(Modifier.width(8.dp))
                Text(if (open) "▴" else "▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Do zapłaty: ${Stats.fmtMp(s.unpaid.mp)} • ${Stats.fmtMoney(s.unpaid.money)} (${dostawy(s.unpaid.count)})",
                style = MaterialTheme.typography.titleMedium)
            Text("Nie liczone w zarobku. Po „Zapłacono” zarobek liczy się w dniu zapłaty.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (open) s.unpaidOrders.forEach { o ->
                val date = Stats.completionDateOrNull(o)?.let { pl.motak.zamowienia.data.ClientHistory.fmt(it) } ?: "bez daty"
                val phone = o.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }?.let { pl.motak.zamowienia.data.PhoneUtils.short(it) }
                Text(listOfNotNull(date, o.title.ifBlank { "(bez tytułu)" }, phone).joinToString(" • "), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
