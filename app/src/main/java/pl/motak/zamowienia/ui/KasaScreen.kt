package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Settlement
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.data.StatsResult

/** Kasa: DUŻA kwota gotówki z dziś; niżej mniejsza – gotówka od ostatniego rozliczenia; zaległości. */
@Composable
fun ColumnScope.KasaEarnings(vm: MainViewModel, all: List<Order>, prices: Prices, sinceTotal: Double, sinceMs: Long) {
    val st by vm.stats.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadStats() }
    val s = st ?: return
    val effSince = if (sinceMs == 0L) System.currentTimeMillis() - 7 * 86_400_000L else sinceMs
    val work = androidx.compose.runtime.remember(all, effSince) { Settlement.workLines(all, effSince) }
    KasaEarningsContent(s, sinceTotal, sinceMs, work)
}

fun sinceLabel(sinceMs: Long): String =
    if (sinceMs == 0L) "od 7 dni (jeszcze nie było rozliczenia)"
    else "od rozliczenia " + java.time.Instant.ofEpochMilli(sinceMs).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy HH:mm"))

@Composable
fun ColumnScope.KasaEarningsContent(s: StatsResult, sinceTotal: Double, sinceMs: Long, work: List<Settlement.Work> = emptyList()) {
    val pal = LocalAppPalette.current
    GlassPanel(Modifier.fillMaxWidth(), border = pc(pal.accentBorder).copy(alpha = 0.5f)) {
        Column(Modifier.padding(20.dp)) {
            Text("DZISIAJ", style = MaterialTheme.typography.labelLarge, color = pc(pal.accentText))
            Text(Stats.fmtMoney(s.today.money), style = MaterialTheme.typography.displayMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = pc(pal.accentText))
            Text("gotówka • ${dostawy(s.today.count)} zrealizowanych", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
            work.firstOrNull { it.date == java.time.LocalDate.now() }?.let { w ->
                Text("Dziś: " + Settlement.workText(w), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            if (s.today.office > 0) Text("Biuro: ${Stats.fmtMoney(s.today.office)} (poza gotówką)", style = MaterialTheme.typography.bodyMedium, color = pc(pal.infoFg))
            androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 10.dp))
            Text("Razem między rozliczeniami", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Settlement.fmtZl(sinceTotal), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
            Text(sinceLabel(sinceMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (work.isNotEmpty()) {
                androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 6.dp))
                work.forEach { w ->
                    Text(Settlement.dayLabel(w.date) + ": " + Settlement.workText(w), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                }
                Settlement.sumWork(work)?.let { t ->
                    Text("Razem: " + Settlement.workText(t), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
    if (s.unpaid.count > 0) FlatCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PayLaterBadge()
            Text("Do zapłaty: ${Stats.fmtMoney(s.unpaid.money)} (${dostawy(s.unpaid.count)})", style = MaterialTheme.typography.titleMedium)
            Text("Nie liczone w zarobku – po „Zapłacono” kwota wpada do gotówki w dniu zapłaty.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
