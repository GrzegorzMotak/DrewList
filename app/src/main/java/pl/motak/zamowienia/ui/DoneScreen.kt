package pl.motak.zamowienia.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.Order
import kotlinx.coroutines.launch
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.Stats

@Composable
fun DoneScreen(vm: MainViewModel, listId: String?) {
    val done by vm.doneOrders.collectAsStateWithLifecycle()
    val days by vm.doneDays.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }
    CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }, LocalOnPayLater provides { o -> vm.togglePayLater(o) }, LocalOnOffice provides { o -> vm.toggleOffice(o) }, LocalOnInstallment provides { o, a, c, n -> vm.addInstallment(o, a, c, n) }, LocalPrices provides pl.motak.zamowienia.data.Prices.from(vm.prefs)) {
        DoneContent(
            done, p, listId,
            onBack = { vm.screen.value = Screen.List },
            onSelectList = { vm.screen.value = Screen.Done(it) },
            onOpen = { vm.openEdit(it.localId, from = Screen.Done(listId)) },
            onRestore = { vm.toggleDone(it) },
            onCancel = { o, c -> vm.setCancelled(o, c) },
            onDelete = { vm.deleteFromList(it) },
            onStar = { vm.toggleStar(it) },
            onCall = { n -> pl.motak.zamowienia.call.Actions.dial(ctx, n) },
            onUndo = { vm.undo(it) },
            days = days,
            onShowOlder = { vm.showOlderDone() },
        )
    }
}

/** Ekran "Zrealizowane": tylko zrealizowane danej listy, najnowsze najpierw, grupy wg daty realizacji z sumą mp. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun DoneContent(
    done: List<Order>, prefs: PrefsState, listId: String?,
    onBack: () -> Unit, onSelectList: (String) -> Unit, onOpen: (Order) -> Unit, onRestore: (Order) -> Unit,
    onCancel: (Order, Boolean) -> Unit, onDelete: (Order) -> Unit, onStar: (Order) -> Unit, onCall: (String) -> Unit,
    initiallyExpanded: Long? = null,
    /** Zakres: 7, 37 dni albo null = wszystkie. */
    days: Int? = 7,
    onShowOlder: () -> Unit = {},
    onUndo: (Order) -> Unit = {},
) {
    val pages = remember(prefs.selectedLists, prefs.listNames) {
        prefs.selectedLists.map { it to (prefs.listNames[it] ?: "Lista") }.sortedBy { it.second.lowercase() }
    }
    val known = pages.map { it.first }.toSet()
    val current = listId?.takeIf { it in known } ?: pages.firstOrNull()?.first
    val orders = remember(done, pages, current) {
        if (pages.size <= 1) done else done.filter { o ->
            o.listId == current || (current == pages.first().first && o.listId !in known)
        }
    }
    val groups = remember(orders) { OrderGroups.group(orders) }
    val totalMp = remember(orders) { Stats.mpSuffix(orders) }
    val title = pages.firstOrNull { it.first == current }?.second
    var deleteTarget by remember { mutableStateOf<Order?>(null) }
    deleteTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon = { Icon(Icons.Default.Delete, null) },
            title = { Text("Usunąć zamówienie?") },
            text = { Text("„${t.title.ifBlank { "zamówienie" }}” zostanie też usunięte z Google Tasks. Statystyki zostają.") },
            confirmButton = { TextButton(onClick = { deleteTarget = null; onDelete(t) }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Anuluj") } },
        )
    }
    var cancelTarget by remember { mutableStateOf<Order?>(null) }
    cancelTarget?.let { t -> CancelDialog(t.title, onConfirm = { cancelTarget = null; onCancel(t, true) }, onDismiss = { cancelTarget = null }) }

    androidx.compose.runtime.CompositionLocalProvider(LocalLabelsBottom provides prefs.labelsBottom, LocalTileSize provides TileSize.of(prefs.tileSize), LocalDoneMode provides prefs.doneMode, LocalHaptics provides prefs.haptics, LocalClassicView provides prefs.classicView, LocalClassicListStyle provides prefs.classicListStyle) {
    val buzzUndo = rememberBuzz(undo = true)
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    val undoScope = androidx.compose.runtime.rememberCoroutineScope()
    Scaffold(
        snackbarHost = { androidx.compose.material3.SnackbarHost(snack) },
        topBar = {
            GlassTopBar(
                "Zrealizowane", onBack,
                (title?.let { "$it • " } ?: "") + (if (days != null) "$days dni: " else "Wszystkie: ") + ClientHistoryCount(orders.size) + totalMp,
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = listPadding(32.dp),
        ) {
            if (pages.size > 1) {
                item(key = "lists") {
                    // zakładki list jak na ekranie głównym (podkreślenie)
                    // zakładki list jako osobne panele (jak na ekranie głównym)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pages.forEach { (id, name) ->
                            DoneListTab(name, id == current) { onSelectList(id) }
                        }
                    }
                }
            }
            if (orders.isEmpty()) item(key = "empty") {
                EmptyState("Brak zrealizowanych", if (days != null) "Brak zrealizowanych z ostatnich $days dni na tej liście." else "Zrealizowane zamówienia z tej listy pojawią się tutaj.")
            }
            groups.forEach { g ->
                stickyHeader(key = "h_${g.key}") {
                    GroupHeader(g.title.removePrefix("Zrealizowane – ").replaceFirstChar { it.uppercase() }, false, g.orders.size, Stats.mpSuffix(g.orders))
                }
                itemsIndexed(g.orders, key = { _, it -> it.localId }) { i, o ->
                    SwipeableOrderCard(
                        o, first = i == 0, last = i == g.orders.lastIndex, listName = null,
                        onClick = { onOpen(o) },
                        onToggle = {
                            onRestore(o)
                            undoScope.launch { showUndo(snack, onHaptic = buzzUndo, text = (if (o.isCompleted) "Przywrócono: " else "Zrealizowano: ") + o.title.ifBlank { "zamówienie" }) { onUndo(o) } }
                        },
                        onCall = onCall,
                        onCancel = { c -> if (c) cancelTarget = o else onCancel(o, false) },
                        onDelete = { deleteTarget = o },
                        onStar = { onStar(o) },
                        startExpanded = o.localId == initiallyExpanded,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (days != null) item(key = "older") {
                androidx.compose.material3.OutlinedButton(onClick = onShowOlder, modifier = Modifier.fillMaxWidth().padding(16.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, pc(LocalAppPalette.current.accentBorder))) {
                    Text(if (days < 37) "Pokaż starsze (+30 dni)" else "Pokaż wszystkie")
                }
            }
        }
    }
    }
}

private fun ClientHistoryCount(n: Int) = pl.motak.zamowienia.data.ClientHistory.plural(n, "zamówienie", "zamówienia", "zamówień")

@Composable
private fun DoneListTab(name: String, selected: Boolean, onClick: () -> Unit) {
    val p = LocalAppPalette.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    androidx.compose.foundation.layout.Box(
        Modifier.clip(shape).background(pc(if (selected) p.accentSoft else p.glass))
            .border(1.dp, pc(if (selected) p.accentBorder else p.glassBorder), shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
            color = if (selected) pc(p.accentText) else MaterialTheme.colorScheme.onSurface)
    }
}
