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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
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
import pl.motak.zamowienia.data.ArrearsSettled
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prices
import kotlinx.coroutines.launch
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.Stats

@Composable
fun DoneScreen(vm: MainViewModel, listId: String?) {
    val done by vm.doneOrders.collectAsStateWithLifecycle()
    val paidNotes by vm.paidNotesOrders.collectAsStateWithLifecycle()
    val days by vm.doneDays.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var names by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    LaunchedEffect(done, paidNotes) {
        val ids = (done + paidNotes).distinctBy { it.localId }
        val next = names.toMutableMap()
        var changed = false
        for (o in ids) {
            if (next[o.localId] != null) continue
            val ph = PhoneUtils.fromColumn(o.phones).firstOrNull()
            next[o.localId] = ph?.let { vm.contactName(it) } ?: ArrearsSettled.defaultWho(o)
            changed = true
        }
        if (changed) names = next
    }
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }
    CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }, LocalOnPayLater provides { o -> vm.togglePayLater(o) }, LocalOnOffice provides { o -> vm.toggleOffice(o) }, LocalOnInstallment provides { o, a, c, n -> vm.addInstallment(o, a, c, n) }, LocalPrices provides Prices.from(vm.prefs)) {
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
            paidNotes = paidNotes,
            names = names,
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
    paidNotes: List<Order> = emptyList(),
    names: Map<Long, String> = emptyMap(),
) {
    val pages = remember(prefs.selectedLists, prefs.listNames) {
        prefs.selectedLists.map { it to (prefs.listNames[it] ?: "Lista") }.sortedBy { it.second.lowercase() }
    }
    val known = pages.map { it.first }.toSet()
    val current = listId?.takeIf { it in known } ?: pages.firstOrNull()?.first
    fun onList(o: Order) = pages.size <= 1 || o.listId == current || (current == pages.first().first && o.listId !in known)
    val orders = remember(done, pages, current) { done.filter(::onList) }
    val paidOnList = remember(paidNotes, pages, current) { paidNotes.filter(::onList) }
    val today = remember { java.time.LocalDate.now() }
    val prices = LocalPrices.current ?: Prices.from(prefs)
    val firstModel = remember(orders, paidOnList, prices, names, days, today) { DoneListModel.build(orders, paidOnList, prices, names, days, today) }
    val model by androidx.compose.runtime.produceState(firstModel, orders, paidOnList, prices, names, days, today) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            DoneListModel.build(orders, paidOnList, prices, names, days, today)
        }
    }
    val byId = model.byId
    val daysList = model.daysList
    val totalMp = model.totalMp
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
            if (orders.isEmpty() && daysList.all { it.arrears.isEmpty() }) item(key = "empty") {
                EmptyState("Brak zrealizowanych", if (days != null) "Brak zrealizowanych z ostatnich $days dni na tej liście." else "Zrealizowane zamówienia z tej listy pojawią się tutaj.")
            }
            daysList.forEach { g ->
                stickyHeader(key = "h_${g.key}", contentType = "header") {
                    GroupHeader(g.title.removePrefix("Zrealizowane – ").replaceFirstChar { it.uppercase() }, false, g.orders.size, model.headerMp[g.key].orEmpty())
                }
                itemsIndexed(g.arrears, key = { i, it -> "arr_${it.orderId}_${it.paidOn}_${it.amount}_${it.cash}_$i" }, contentType = { _, _ -> "arrears" }) { _, e ->
                    ArrearsSettledRow(e, onClick = { byId[e.orderId]?.let(onOpen) })
                }
                itemsIndexed(g.orders, key = { _, it -> it.localId }, contentType = { _, _ -> "order" }) { i, o ->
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

/** Wyróżniony wiersz wpłaty zaległości – turkus, nie kolor VIP i nie zwykły kafelek. */
@Composable
internal fun ArrearsSettledRow(e: ArrearsSettled, onClick: () -> Unit) {
    val dark = LocalAppPalette.current.dark
    val classic = LocalClassicView.current
    val border = Color(if (dark) 0xFF2EC4B6 else 0xFF00796B)
    val fg = Color(if (dark) 0xFFB2FFF4 else 0xFF004D40)
    val bg = Color(if (dark) 0xFF143D3A else 0xFFE0F2F1)
    val shape = RoundedCornerShape(12.dp)
    val pad = if (classic) Modifier.padding(horizontal = 8.dp, vertical = 4.dp) else Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
    androidx.compose.foundation.layout.Row(
        pad.then(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = 48.dp)
                .clip(shape).background(bg)
                .border(1.dp, border.copy(alpha = 0.55f), shape)
                .clickable(onClick = onClick)
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(Modifier.width(5.dp).heightIn(min = 48.dp).fillMaxHeight().background(border))
        androidx.compose.foundation.layout.Box(
            Modifier.padding(start = 10.dp, end = 8.dp).size(28.dp).clip(CircleShape).background(border.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("zł", color = border, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
        androidx.compose.foundation.layout.Column(Modifier.weight(1f).padding(end = 12.dp, top = 8.dp, bottom = 8.dp)) {
            Text(e.line(), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = fg)
            Text(e.orderDateLabel(), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
        }
    }
}

@androidx.compose.runtime.Immutable
private data class DoneListModel(
    val byId: Map<Long, Order>,
    val daysList: List<ArrearsSettled.Companion.Day>,
    val totalMp: String,
    val headerMp: Map<String, String>,
) {
    companion object {
        fun build(
            orders: List<Order>,
            paidOnList: List<Order>,
            prices: Prices,
            names: Map<Long, String>,
            days: Int?,
            today: java.time.LocalDate,
        ): DoneListModel {
            val groups = OrderGroups.group(orders, today)
            val all = (paidOnList + orders).distinctBy { it.remoteId ?: "local:${it.localId}" }
            val arrears = ArrearsSettled.inWindow(
                ArrearsSettled.list(all, prices, nameOf = { names[it.localId] ?: ArrearsSettled.defaultWho(it) }),
                today,
                days,
            )
            val byId = (paidOnList + orders).associateBy { it.localId }
            val daysList = ArrearsSettled.mergeDays(groups, arrears, today)
            val totalMp = Stats.mpSuffix(orders)
            val headerMp = daysList.associate { it.key to Stats.mpSuffix(it.orders) }
            return DoneListModel(byId, daysList, totalMp, headerMp)
        }
    }
}
