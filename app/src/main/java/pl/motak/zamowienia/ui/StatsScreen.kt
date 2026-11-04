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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.Period
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.data.StatsResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.rotate
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableStateOf
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.QtyStats
import pl.motak.zamowienia.data.isCancelled
import java.time.LocalDate

@Composable
fun StatsScreen(vm: MainViewModel) {
    val all by vm.repo.observeAll().collectAsStateWithLifecycle(emptyList())
    val items = remember(all) { QtyStats.items(all) }
    val cancelled = remember(all) { all.count { it.isCompleted && !it.deleted && it.isCancelled && Stats.completionDateOrNull(it)?.let { d -> d.month == LocalDate.now().month && d.year == LocalDate.now().year } == true } }
    val prices = remember(all) { pl.motak.zamowienia.data.Prices.from(vm.prefs) }
    StatsContent(items, cancelled, onBack = { vm.screen.value = Screen.List },
        breakdown = { f, t -> pl.motak.zamowienia.data.StatsBreakdown.compute(all, prices, f, t) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsContent(
    items: List<QtyStats.Item>, cancelledMonth: Int, onBack: () -> Unit, today: LocalDate = LocalDate.now(),
    initialMode: QtyStats.Mode = QtyStats.Mode.WEEK, initialShowList: Boolean = false,
    breakdown: ((LocalDate, LocalDate) -> pl.motak.zamowienia.data.Breakdown)? = null,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var anchor by remember { mutableStateOf(today) }
    var kind by remember { mutableStateOf(QtyStats.Kind.DREWNO) }
    var showList by remember { mutableStateOf(initialShowList) }
    val pal = LocalAppPalette.current
    val (from, to) = QtyStats.range(mode, anchor)
    val total = QtyStats.sum(items, from, to)
    val buckets = QtyStats.buckets(mode, anchor)
    val values = QtyStats.series(items, buckets, kind)
    val highlight = buckets.indexOfFirst { today in it.from..it.to }.takeIf { mode != QtyStats.Mode.DAY } ?: buckets.indexOfFirst { anchor in it.from..it.to }
    val periodLabel = when (mode) {
        QtyStats.Mode.DAY -> DateLabels.long(anchor)
        QtyStats.Mode.WEEK -> "${from.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))} – ${to.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))}"
        QtyStats.Mode.MONTH -> anchor.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.forLanguageTag("pl-PL")).replaceFirstChar { it.uppercase() } + " ${anchor.year}"
        QtyStats.Mode.YEAR -> "Rok ${anchor.year}"
    }
    val list = QtyStats.inRange(items, from, to).sortedWith(compareByDescending<QtyStats.Item> { it.date }.thenBy { it.order.title })
    Scaffold(topBar = { GlassTopBar("Statystyki", onBack, "Ilości zrealizowanych dostaw") }) { padd ->
        Column(
            Modifier.padding(padd).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                QtyStats.Mode.entries.forEachIndexed { i, m ->
                    SegmentedButton(selected = mode == m, onClick = { mode = m; showList = false },
                        shape = SegmentedButtonDefaults.itemShape(i, QtyStats.Mode.entries.size)) { Text(m.label, maxLines = 1) }
                }
            }
            GlassPanel(Modifier.fillMaxWidth(), border = pc(pal.accentBorder).copy(alpha = 0.5f)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { anchor = QtyStats.shift(mode, anchor, -1); showList = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Poprzedni okres") }
                        Text(periodLabel, Modifier.weight(1f).clickable { anchor = today; showList = false }, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.titleMedium, color = pc(pal.accentText))
                        IconButton(onClick = { anchor = QtyStats.shift(mode, anchor, 1); showList = false }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Następny okres", Modifier.rotate(180f)) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        QtyBlock(Stats.fmtNum(total.mp), "mp drewna")
                        QtyBlock(Stats.fmtNum(total.pal), "palet")
                        QtyBlock(Stats.fmtNum(total.scinki), "mp ścinek")
                    }
                    Text(dostawy(list.size) + (if (total.inne > 0) " • ${total.inne} inne" else ""), Modifier.fillMaxWidth().padding(top = 6.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (breakdown != null) BreakdownCard(remember(from, to, breakdown) { breakdown(from, to) })
            FlatCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QtyStats.Kind.entries.forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label, maxLines = 1) }) }
                    }
                    BarChart(values, buckets.map { it.label }, highlight, onBar = { i ->
                        val b = buckets[i]
                        if (mode == QtyStats.Mode.YEAR) { mode = QtyStats.Mode.MONTH; anchor = b.from } else { mode = QtyStats.Mode.DAY; anchor = b.from }
                        showList = true
                    })
                    Text("Dotknij słupka, aby zobaczyć dostawy z tego okresu • dane zapisane tylko w telefonie",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            FlatCard(onClick = { showList = !showList }, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text((if (showList) "▴ " else "▾ ") + "Dostawy w okresie (${list.size})", style = MaterialTheme.typography.titleMedium)
                    if (showList) {
                        if (list.isEmpty()) Text("Brak dostaw w tym okresie.", style = MaterialTheme.typography.bodyMedium)
                        list.forEach { i ->
                            Text(listOfNotNull(pl.motak.zamowienia.data.ClientHistory.fmt(i.date), i.order.title.ifBlank { "(bez tytułu)" },
                                NotesFields.address(i.order.notes)).joinToString(" • "), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (cancelledMonth > 0) Text("Rezygnacje w tym miesiącu: $cancelledMonth (nie są liczone w statystykach)",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun QtyBlock(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun BarChart(values: List<Double>, labels: List<String>, highlight: Int, onBar: (Int) -> Unit = {}) {
    val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)
    val barColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val hiColor = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    Column {
        Row(Modifier.fillMaxWidth()) {
            values.forEach { v ->
                Text(
                    if (v > 0 && values.size <= 12) Stats.fmtNum(v) else "",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f), maxLines = 1,
                )
            }
        }
        Canvas(Modifier.fillMaxWidth().height(150.dp).pointerInput(values.size) { detectTapGestures { o -> onBar(((o.x / size.width) * values.size).toInt().coerceIn(0, values.size - 1)) } }) {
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



/** v1.67: sprzedaż i płatności w wybranym okresie. */
@Composable
private fun BreakdownCard(b: pl.motak.zamowienia.data.Breakdown) {
    val z = { v: Double -> pl.motak.zamowienia.data.Settlement.fmtZl(v) }
    FlatCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Sprzedaż i płatności w okresie", style = MaterialTheme.typography.titleMedium)
            BRow("Drewno", "${Stats.fmtNum(b.drewnoMp)} mp (${b.drewnoN})", z(b.drewnoZl))
            BRow("Palety", "${Stats.fmtNum(b.pal)} szt. (${b.palN})", z(b.palZl))
            BRow("Ścinki", "${Stats.fmtNum(b.scinkiMp)} mp (${b.scinkiN})", z(b.scinkiZl))
            if (b.inneN > 0) BRow("Inne", "${b.inneN}", z(b.inneZl))
            BRow("Dostawy płatne", "${b.deliveryN}", z(b.deliveryZl))
            androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
            BRow("Gotówka przy odbiorze", "${b.cashN}", z(b.cashZl))
            BRow("Zapłacone w biurze", "${b.officeN}", z(b.officeZl))
            BRow("Płatność odroczona", "${b.laterN}", z(b.laterZl))
            BRow("  w tym nadal niezapłacone", "${b.stillUnpaidN}", z(b.stillUnpaidZl))
            BRow("Wpłaty / raty", "${b.instN}", z(b.instZl))
            if (b.instN > 0) BRow("  gotówka / inne", "", z(b.instCashZl) + " / " + z(b.instOtherZl))
            BRow("Razem (${b.count} zam.)", "", z(b.totalZl))
            androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 4.dp))
            BRow("Zaległości łącznie (wszystkie)", "${b.debtN}", z(b.debtZl))
        }
    }
}

@Composable
private fun BRow(label: String, qty: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (qty.isNotEmpty()) Text(qty, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}
