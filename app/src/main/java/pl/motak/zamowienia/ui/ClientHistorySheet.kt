package pl.motak.zamowienia.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.HistoryEntry
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils

/** Akcja "Historia klienta" z menu ⋮ karty (null = brak pozycji w menu). */
val LocalOnHistory = staticCompositionLocalOf<((Order) -> Unit)?> { null }

/** Akcja "Zapłaci później" / "Zapłacono" z menu ⋮ karty. */
val LocalOnPartial = staticCompositionLocalOf<((Order, Double, pl.motak.zamowienia.data.PayMode) -> Unit)?> { null }
val LocalOnOffice = staticCompositionLocalOf<((Order) -> Unit)?> { null }

val LocalOnPayLater = staticCompositionLocalOf<((Order) -> Unit)?> { null }
/** Szybka notatka z kafelka: (zamówienie, tekst albo null = usuń). */
val LocalOnNote = staticCompositionLocalOf<((Order, String?) -> Unit)?> { null }
/** v1.67: „Wpłata / rata”: (zamówienie, kwota, gotówka?, notatka). */
val LocalOnInstallment = staticCompositionLocalOf<((Order, Double, Boolean, String) -> Unit)?> { null }
/** v1.67: ceny z Ustawień (kwota zamówienia na kafelku). */
val LocalPrices = staticCompositionLocalOf<pl.motak.zamowienia.data.Prices?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientHistorySheet(vm: MainViewModel, order: Order, onDismiss: () -> Unit) {
    val phone = order.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }
    var history by remember { mutableStateOf<ClientHistory?>(null) }
    var name by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(phone) {
        if (phone != null) { history = vm.clientHistory(phone); name = vm.contactName(phone) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        androidx.compose.runtime.CompositionLocalProvider(LocalLabelsBottom provides vm.prefsState.value.labelsBottom) { ClientHistoryContent(phone, name, history) }
    }
}

@Composable
fun ClientHistoryContent(phone: String?, name: String?, history: ClientHistory?, startExpanded: Boolean = false) {
    val lblBottom = LocalLabelsBottom.current
    var expanded by remember { mutableStateOf(startExpanded) }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Historia klienta", style = MaterialTheme.typography.titleLarge)
            if (history?.entries?.any { it.vip } == true) { Spacer(Modifier.width(10.dp)); VipBadge(desc = history.entries.firstNotNullOfOrNull { it.vipDesc }, color = history.entries.firstOrNull { it.vip }?.vipColor ?: pl.motak.zamowienia.data.VipColor.ORANGE) }
        }
        rememberBlacklistEntry(PhoneUtils.splitNumbers(phone).ifEmpty { listOfNotNull(phone) })?.let { BlacklistBanner(it) }
        Text(listOfNotNull(name, phone?.let { PhoneUtils.pretty(it) }).joinToString(" • ").ifBlank { "Brak numeru telefonu" },
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val h = history
        if (h == null || h.isEmpty) {
            Text("Brak wcześniejszych zamówień.", style = MaterialTheme.typography.bodyLarge)
            return@Column
        }
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(h.summary(), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            androidx.compose.material3.Icon(
                if (expanded) androidx.compose.material.icons.Icons.Default.KeyboardArrowUp else androidx.compose.material.icons.Icons.Default.KeyboardArrowDown,
                if (expanded) "Zwiń historię" else "Rozwiń historię",
            )
        }
        if (!expanded) return@Column
        h.unpaidLabel()?.let { Row { PayLaterBadge(); Spacer(Modifier.width(8.dp)); Text(it.removePrefix("Do zapłaty: "), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) } }
        h.lastLabel()?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        h.entries.take(20).forEach { e ->
            Row {
                Text(
                    when (e.kind) { HistoryEntry.Kind.DONE -> "✓"; HistoryEntry.Kind.CANCELLED -> "✕"; HistoryEntry.Kind.OPEN -> "●" },
                    color = when (e.kind) {
                        HistoryEntry.Kind.DONE -> MaterialTheme.colorScheme.primary
                        HistoryEntry.Kind.CANCELLED -> MaterialTheme.colorScheme.error
                        HistoryEntry.Kind.OPEN -> MaterialTheme.colorScheme.secondary
                    },
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    if (!lblBottom) VipPriceRow(e.vip, e.ownPrice, Modifier.padding(bottom = 4.dp), e.doc, vipDesc = e.vipDesc, vipColor = e.vipColor)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(e.title.ifBlank { "(bez tytułu)" } + (if (e.kind == HistoryEntry.Kind.CANCELLED) " – rezygnacja" else "") +
                            (if (e.payLater && e.kind != HistoryEntry.Kind.CANCELLED) " – do zapłaty" else ""),
                            style = MaterialTheme.typography.bodyLarge)
                    }
                    if (e.office || (lblBottom && (e.vip || e.ownPrice != null || e.doc != null))) Row(Modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (lblBottom) { if (e.vip) VipBadge(desc = e.vipDesc, color = e.vipColor); e.ownPrice?.let { PriceChip(it) }; e.doc?.let { DocChip(it) } }
                        if (e.office) OfficeBadge()
                    }
                    Text(listOfNotNull((e.date?.let { "zrealizowano " + ClientHistory.fmt(it) } ?: "bez daty"),
                        e.paidDate?.let { "zapłacono " + ClientHistory.fmt(it) }, e.address).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
