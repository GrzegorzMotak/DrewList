package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.Order
import kotlinx.coroutines.launch
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Stats

@Composable
fun UnpaidScreen(vm: MainViewModel) {
    val unpaid by vm.unpaidOrders.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    var deleteTarget by remember { mutableStateOf<Order?>(null) }
    var cancelTarget by remember { mutableStateOf<Order?>(null) }
    deleteTarget?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Usunąć zamówienie?") },
            text = { Text("„${t.title.ifBlank { "zamówienie" }}” zostanie też usunięte z Google Tasks.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { deleteTarget = null; vm.deleteFromList(t) }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { deleteTarget = null }) { Text("Anuluj") } },
        )
    }
    cancelTarget?.let { t -> CancelDialog(t.title, onConfirm = { cancelTarget = null; vm.setCancelled(t, true) }, onDismiss = { cancelTarget = null }) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }
    CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }, LocalOnPayLater provides { o -> vm.togglePayLater(o) }, LocalOnOffice provides { o -> vm.toggleOffice(o) }, LocalOnInstallment provides { o, a, c, n -> vm.addInstallment(o, a, c, n) }, LocalPrices provides pl.motak.zamowienia.data.Prices.from(vm.prefs)) {
        UnpaidContent(
            unpaid, p, Prices.from(vm.prefs),
            onBack = { vm.screen.value = Screen.List },
            onOpen = { vm.openEdit(it.localId, from = Screen.Unpaid) },
            onRestore = { vm.toggleDone(it) },
            onStar = { vm.toggleStar(it) },
            onCall = { n -> pl.motak.zamowienia.call.Actions.dial(ctx, n) },
            onUndo = { vm.undo(it) },
            onDelete = { deleteTarget = it },
            onCancel = { o, c -> if (c) cancelTarget = o else vm.setCancelled(o, false) },
        )
    }
}

/** "Niezapłacone": wszystkie zrealizowane z "Zapłaci później" (wszystkie listy i daty). */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun UnpaidContent(
    unpaid: List<Order>, prefs: PrefsState, prices: Prices,
    onBack: () -> Unit, onOpen: (Order) -> Unit, onRestore: (Order) -> Unit, onStar: (Order) -> Unit, onCall: (String) -> Unit,
    onDelete: (Order) -> Unit = {}, onCancel: (Order, Boolean) -> Unit = { _, _ -> },
    onUndo: (Order) -> Unit = {},
) {
    val groups = remember(unpaid) { OrderGroups.group(unpaid) }
    val qty = remember(unpaid) { Stats.qtySum(unpaid) }
    val amount = remember(unpaid, prices) { unpaid.sumOf { pl.motak.zamowienia.data.Installments.remaining(Stats.amount(it, prices), it.notes) } }
    androidx.compose.runtime.CompositionLocalProvider(LocalLabelsBottom provides prefs.labelsBottom, LocalTileSize provides TileSize.of(prefs.tileSize), LocalDoneMode provides prefs.doneMode, LocalHaptics provides prefs.haptics, LocalClassicView provides prefs.classicView, LocalClassicListStyle provides prefs.classicListStyle) {
    val buzzUndo = rememberBuzz(undo = true)
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    val undoScope = androidx.compose.runtime.rememberCoroutineScope()
    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snack) },
        topBar = {
            GlassTopBar(
                "Niezapłacone", onBack,
                ClientHistory.plural(unpaid.size, "zamówienie", "zamówienia", "zamówień") +
                    (if (!qty.isZero) " • " + qty.label() else "") + (if (amount > 0) " • " + Stats.fmtMoney(amount) else ""),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = listPadding(32.dp),
        ) {
            if (unpaid.isEmpty()) item(key = "empty") { EmptyState("Wszystko zapłacone", "Zamówienia oznaczone „Zapłaci później” pojawią się tutaj.") }
            else item(key = "hint") {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    FlatCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("DO ZAPŁATY", style = MaterialTheme.typography.labelLarge, color = pc(LocalAppPalette.current.payFg))
                            Text(Stats.fmtMoney(amount), style = MaterialTheme.typography.headlineMedium, color = pc(LocalAppPalette.current.payFg))
                            Text(ClientHistory.plural(unpaid.size, "zamówienie", "zamówienia", "zamówień") + (if (!qty.isZero) " • " + qty.label() else ""),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    Text("Kwota wg bieżących cen. „Zapłacono” w menu ⋮ zapisuje datę zapłaty – wtedy zarobek liczy się w statystykach.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
            }
            groups.forEach { g ->
                stickyHeader(key = "h_${g.key}") {
                    GroupHeader(g.title.removePrefix("Zrealizowane – ").replaceFirstChar { it.uppercase() }, false, g.orders.size, Stats.mpSuffix(g.orders))
                }
                itemsIndexed(g.orders, key = { _, it -> it.localId }) { i, o ->
                    SwipeableOrderCard(
                        o, first = i == 0, last = i == g.orders.lastIndex, listName = prefs.listNames[o.listId],
                        onClick = { onOpen(o) }, onToggle = {
                            onRestore(o)
                            undoScope.launch { showUndo(snack, onHaptic = buzzUndo, text = (if (o.isCompleted) "Przywrócono: " else "Zrealizowano: ") + o.title.ifBlank { "zamówienie" }) { onUndo(o) } }
                        }, onCall = onCall,
                        onCancel = { c -> onCancel(o, c) }, onDelete = { onDelete(o) }, onStar = { onStar(o) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
    }
}
