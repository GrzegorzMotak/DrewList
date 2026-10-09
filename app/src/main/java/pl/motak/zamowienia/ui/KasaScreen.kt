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
import pl.motak.zamowienia.data.Period
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Settlement
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.data.StatsResult

/** Kasa: zarobek (gotówka / biuro / do zapłaty) – dziś, tydzień, miesiąc, rok + dzień po dniu. */
@Composable
fun ColumnScope.KasaEarnings(vm: MainViewModel, all: List<Order>, prices: Prices) {
    val st by vm.stats.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.loadStats() }
    val s = st ?: return
    val days = androidx.compose.runtime.remember(all) { remember7(all, prices) }
    KasaEarningsContent(s, days)
}

private fun remember7(all: List<Order>, prices: Prices): List<Settlement.Line> =
    Settlement.cashLines(all, System.currentTimeMillis() - 7 * 86_400_000L, prices)

@Composable
fun ColumnScope.KasaEarningsContent(s: StatsResult, days: List<Settlement.Line>) {
    val pal = LocalAppPalette.current
    GlassPanel(Modifier.fillMaxWidth(), border = pc(pal.accentBorder).copy(alpha = 0.5f)) {
        Column(Modifier.padding(20.dp)) {
            Text("DZISIAJ", style = MaterialTheme.typography.labelLarge, color = pc(pal.accentText))
            Text(Stats.fmtMoney(s.today.money), style = MaterialTheme.typography.displaySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = pc(pal.accentText))
            Text("gotówka • ${dostawy(s.today.count)} zrealizowanych", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.secondary)
            if (s.today.office > 0) Text("Biuro: ${Stats.fmtMoney(s.today.office)} (poza gotówką)", style = MaterialTheme.typography.bodyMedium, color = pc(pal.infoFg))
            Text("Zaplanowane na dziś: ${Stats.fmtMoney(s.plannedToday.money)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MoneyCard("Ten tydzień", s.week, Modifier.weight(1f))
        MoneyCard("Ten miesiąc", s.month, Modifier.weight(1f))
    }
    MoneyCard("Rok ${java.time.LocalDate.now().year}", s.year, Modifier.fillMaxWidth())
    if (s.unpaid.count > 0) FlatCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            PayLaterBadge()
            Text("Do zapłaty: ${Stats.fmtMoney(s.unpaid.money)} (${dostawy(s.unpaid.count)})", style = MaterialTheme.typography.titleMedium)
            Text("Nie liczone w zarobku – po „Zapłacono” kwota wpada do gotówki w dniu zapłaty.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (days.isNotEmpty()) FlatCard(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Gotówka dzień po dniu (7 dni)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            days.reversed().forEach { l ->
                Row { Text(DateLabels.short(l.date), Modifier.weight(1f)); Text(Settlement.fmtZl(l.amount), style = MaterialTheme.typography.titleSmall) }
            }
        }
    }
}

@Composable
private fun MoneyCard(title: String, p: Period, modifier: Modifier = Modifier) {
    FlatCard(shape = MaterialTheme.shapes.large, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Gotówka: " + Stats.fmtMoney(p.money), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (p.office > 0) Text("Biuro: " + Stats.fmtMoney(p.office), style = MaterialTheme.typography.bodyMedium, color = pc(LocalAppPalette.current.infoFg))
            Text(dostawy(p.count), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
