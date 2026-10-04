package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.Stats

@Composable
fun DoneScreen(vm: MainViewModel, listId: String?) {
    val done by vm.doneOrders.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }
    CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }) {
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
) {
    val pages = remember(prefs.selectedLists, prefs.listNames) {
        prefs.selectedLists.map { it to (prefs.listNames[it] ?: "Lista") }.sortedBy { it.second.lowercase() }
    }
    val known = pages.map { it.first }.toSet()
    val current = listId?.takeIf { it in known } ?: pages.firstOrNull()?.first
    val orders = if (pages.size <= 1) done else done.filter { o ->
        o.listId == current || (current == pages.first().first && o.listId !in known)
    }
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

    androidx.compose.runtime.CompositionLocalProvider(LocalTileSize provides TileSize.of(prefs.tileSize)) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Zrealizowane" + (title?.let { " – $it" } ?: ""))
                        Text(
                            ClientHistoryCount(orders.size) + Stats.mpSuffix(orders),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(if (LocalTileSize.current == TileSize.COMPACT) 8.dp else 12.dp),
        ) {
            if (pages.size > 1) {
                item(key = "lists") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pages.forEach { (id, name) ->
                            FilterChip(selected = id == current, onClick = { onSelectList(id) }, label = { Text(name) })
                        }
                    }
                }
            }
            if (orders.isEmpty()) item(key = "empty") { EmptyState("Brak zrealizowanych", "Zrealizowane zamówienia z tej listy pojawią się tutaj.") }
            OrderGroups.group(orders).forEach { g ->
                stickyHeader(key = "h_${g.key}") {
                    GroupHeader(g.title.removePrefix("Zrealizowane – ").replaceFirstChar { it.uppercase() }, false, g.orders.size, Stats.mpSuffix(g.orders))
                }
                items(g.orders, key = { it.localId }) { o ->
                    SwipeableOrderCard(
                        o, listName = null,
                        onClick = { onOpen(o) },
                        onToggle = { onRestore(o) },
                        onCall = onCall,
                        onCancel = { c -> if (c) cancelTarget = o else onCancel(o, false) },
                        onDelete = { deleteTarget = o },
                        onStar = { onStar(o) },
                        startExpanded = o.localId == initiallyExpanded,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
    }
}

private fun ClientHistoryCount(n: Int) = pl.motak.zamowienia.data.ClientHistory.plural(n, "zamówienie", "zamówienia", "zamówień")
