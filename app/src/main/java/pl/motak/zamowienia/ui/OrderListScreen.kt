package pl.motak.zamowienia.ui

import androidx.compose.ui.text.withStyle
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Phone
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Blacklist
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.isPayLater
import java.time.LocalDate

@Composable
fun OrderListScreen(vm: MainViewModel) {
    val orders by vm.orders.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val showDone = false
    val hasDone by vm.hasDone.collectAsStateWithLifecycle()
    val doneCount by vm.doneCount.collectAsStateWithLifecycle()
    val unpaidList by vm.unpaidOrders.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val unpaidAmount = remember(unpaidList, p) {
        val pr = pl.motak.zamowienia.data.Prices.from(vm.prefs)
        unpaidList.sumOf { pl.motak.zamowienia.data.Installments.remaining(pl.motak.zamowienia.data.Stats.amount(it, pr), it.notes) }
    }
    val msg by vm.message.collectAsStateWithLifecycle()
    val vehicles by vm.vehicles.collectAsStateWithLifecycle()
    val dismissed by vm.dismissedReminders.collectAsStateWithLifecycle()
    val alerts = remember(vehicles, dismissed) { pl.motak.zamowienia.data.Reminders.banner(pl.motak.zamowienia.data.Reminders.items(vehicles), dismissed) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message(null) } }
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }

    androidx.compose.runtime.CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }, LocalOnPayLater provides { o -> vm.togglePayLater(o) }, LocalOnNote provides { o, n -> vm.setNote(o, n) }, LocalOnOffice provides { o -> vm.toggleOffice(o) }, LocalOnPartial provides { o, q, m -> vm.partialDelivery(o, q, m) }, LocalOnInstallment provides { o, a, c, n -> vm.addInstallment(o, a, c, n) }, LocalPrices provides pl.motak.zamowienia.data.Prices.from(vm.prefs)) {
    OrderListContent(
        orders = orders, query = query, showDone = showDone, syncing = syncing, prefs = p, snack = snack,
        onQuery = { vm.query.value = it },
        onToggleShowDone = { vm.openDone(vm.prefs.lastList) },
        onUnpaid = { vm.screen.value = Screen.Unpaid },
        onSettlement = { vm.screen.value = Screen.Settlement },
        onCalls = { vm.screen.value = Screen.Calls },
        onVehicles = { vm.screen.value = Screen.Vehicles },
        onBlacklist = { vm.screen.value = Screen.Blacklist },
        onWarehouse = { vm.screen.value = Screen.Warehouse },
        onCalendar = { vm.screen.value = Screen.Calendar },
        alerts = alerts,
        onAlertDismiss = { vm.dismissReminder(it.key) },
        onUndo = { vm.undo(it) },
        hasDone = hasDone,
        doneCount = doneCount,
        unpaidCount = unpaidList.size,
        unpaidAmount = unpaidAmount,
        onSync = { vm.syncNow() },
        onSettings = { vm.screen.value = Screen.Settings },
        onAdd = { l -> vm.openEdit(null, listId = l) },
        initialListId = vm.prefs.lastList,
        onListChanged = { vm.prefs.lastList = it },
        onOpen = { vm.openEdit(it.localId) },
        onToggleDone = { vm.toggleDone(it) },
        onCancel = { o, c -> vm.setCancelled(o, c) },
        onDelete = { vm.deleteFromList(it) },
        onStar = { vm.toggleStar(it) },
        onCall = { n -> pl.motak.zamowienia.call.Actions.dial(ctx, n) },
        onStats = { vm.screen.value = Screen.Stats },
    )
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun OrderListContent(
    orders: List<Order>, query: String, showDone: Boolean, syncing: Boolean, prefs: PrefsState,
    snack: SnackbarHostState,
    onQuery: (String) -> Unit, onToggleShowDone: () -> Unit, onSync: () -> Unit, onSettings: () -> Unit,
    onAdd: (String?) -> Unit, onOpen: (Order) -> Unit, onToggleDone: (Order) -> Unit, onCall: (String) -> Unit,
    onStats: () -> Unit = {},
    onCancel: (Order, Boolean) -> Unit = { _, _ -> },
    onDelete: (Order) -> Unit = {},
    onStar: (Order) -> Unit = {},
    initialListId: String? = null,
    onListChanged: (String) -> Unit = {},
    initiallyExpanded: Long? = null,
    /** Zrealizowane (osobny ekran) – tu tylko licznik i przycisk "Zrealizowane (N) ›". */
    doneOrders: List<Order> = emptyList(),
    hasDone: Boolean = doneOrders.isNotEmpty(),
    onUnpaid: () -> Unit = {},
    /** v1.70: liczniki na przycisku dzielonym „Zrealizowane (N) | ▾”. */
    doneCount: Int = doneOrders.size,
    unpaidCount: Int = 0,
    unpaidAmount: Double = 0.0,
    onSettlement: () -> Unit = {},
    onCalls: () -> Unit = {},
    onVehicles: () -> Unit = {},
    onBlacklist: () -> Unit = {},
    onWarehouse: () -> Unit = {},
    onCalendar: () -> Unit = {},
    menuInitiallyOpen: Boolean = false,
    alerts: List<pl.motak.zamowienia.data.Reminders.Item> = emptyList(),
    onAlertDismiss: (pl.motak.zamowienia.data.Reminders.Item) -> Unit = {},
    onUndo: (Order) -> Unit = {},
    /** Nowe zamówienie z wypełnionym numerem (pasek numerów). */
    /** Wyszukanie zamówień (także zrealizowanych) dla numeru; domyślnie – tylko bieżąca lista. */
) {
    // strony = wybrane listy Google Tasks (posortowane wg nazwy)
    val pages: List<Pair<String, String>> = remember(prefs.selectedLists, prefs.listNames) {
        prefs.selectedLists.map { it to (prefs.listNames[it] ?: "Lista") }.sortedBy { it.second.lowercase() }
    }
    val pageCount = pages.size.coerceAtLeast(1)
    val startPage = pages.indexOfFirst { it.first == initialListId }.coerceAtLeast(0)
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = startPage) { pageCount }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(pager.currentPage, pages) { pages.getOrNull(pager.currentPage)?.let { onListChanged(it.first) } }
    val known = pages.map { it.first }.toSet()
    fun ordersOf(page: Int): List<Order> {
        if (pages.size <= 1) return orders
        val id = pages[page].first
        // zamówienia bez znanej listy trafiają na pierwszą stronę
        return orders.filter { o -> o.listId == id || (page == 0 && o.listId !in known) }
    }
    fun doneOfPage(page: Int): List<Order> {
        if (pages.size <= 1) return doneOrders
        val id = pages[page.coerceIn(0, pages.size - 1)].first
        return doneOrders.filter { o -> o.listId == id || (page == 0 && o.listId !in known) }
    }
    val currentId = pages.getOrNull(pager.currentPage)?.first
    var cancelTarget by remember { mutableStateOf<Order?>(null) }
    var deleteTarget by remember { mutableStateOf<Order?>(null) }
    deleteTarget?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon = { Icon(Icons.Default.Delete, null) },
            title = { Text("Usunąć zamówienie?") },
            text = { Text("„${t.title.ifBlank { "zamówienie" }}” zostanie też usunięte z Google Tasks. Statystyki zostają.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { deleteTarget = null; onDelete(t) }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { deleteTarget = null }) { Text("Anuluj") } },
        )
    }
    cancelTarget?.let { t ->
        CancelDialog(t.title, onConfirm = { cancelTarget = null; onCancel(t, true) }, onDismiss = { cancelTarget = null })
    }
    // v1.78: opcjonalna paleta stylu klasycznego tylko na liście (akcent globalny bez zmian)
    val classicPal = if (prefs.classicView) ClassicListStyles.palette(prefs.classicListStyle) else null
    val listUi: @Composable (@Composable () -> Unit) -> Unit = { content ->
        if (classicPal != null) ClassicThemed(classicPal, content) else content()
    }
    listUi {
    androidx.compose.runtime.CompositionLocalProvider(LocalLabelsBottom provides prefs.labelsBottom, LocalTileSize provides TileSize.of(prefs.tileSize), LocalDoneMode provides prefs.doneMode, LocalHaptics provides prefs.haptics, LocalClassicView provides prefs.classicView, LocalClassicListStyle provides prefs.classicListStyle) {
    val buzzUndo = rememberBuzz(undo = true)
    // obliczenia list zapamiętane – nie powtarzane przy każdej rekompozycji
    val pageSplit = remember(orders, pages) { List(pageCount) { ordersOf(it) } }
    val doneSplit = remember(doneOrders, pages) { List(pageCount) { doneOfPage(it) } }
    val tabInfo = remember(pageSplit) {
        pageSplit.map { l -> l.filter { !it.isCompleted }.let { o -> o.size to pl.motak.zamowienia.data.Stats.qtySum(o) } }
    }
    val (open, openMp) = tabInfo.getOrElse(pager.currentPage.coerceIn(0, pageCount - 1)) { 0 to pl.motak.zamowienia.data.Qty() }
    val title = pages.getOrNull(pager.currentPage)?.second ?: "DrewList"
    val swipeThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    val overdueN = remember(pageSplit, pager.currentPage) {
        val today = LocalDate.now()
        pageSplit.getOrElse(pager.currentPage.coerceIn(0, pageCount - 1)) { emptyList() }
            .count { o -> !o.isCompleted && Format.dueDate(o.due)?.isBefore(today) == true }
    }
    // stan przewijania każdej strony – nagłówek zwija kafelki statystyk po przewinięciu listy
    val listStates = remember(pageCount) { List(pageCount) { androidx.compose.foundation.lazy.LazyListState() } }
    val curList = listStates[pager.currentPage.coerceIn(0, pageCount - 1)]
    val collapsed by remember(curList) { androidx.compose.runtime.derivedStateOf { curList.firstVisibleItemIndex > 0 || curList.firstVisibleItemScrollOffset > 60 } }
    val pal = LocalAppPalette.current
    // skrót „Bez terminu”: licznik kliknięć; strona listy przewija do nagłówka grupy (tylko jeśli takie zamówienia istnieją)
    var jumpNoDue by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val hasNoDue = remember(pageSplit, pager.currentPage) { OrderGroups.hasNoDue(pageSplit.getOrElse(pager.currentPage.coerceIn(0, pageCount - 1)) { emptyList() }) }
    // pasek numerów telefonów: dotknięcie numeru pokazuje zamówienia albo proponuje nowe
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(
                Modifier.background(MaterialTheme.colorScheme.background).statusBarsPadding()
                    // przesunięcie palcem w poziomie po nagłówku (tytuł, karty list, wyszukiwarka) = zmiana listy
                    .pointerInput(pageCount) {
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                val start = down.changes.firstOrNull() ?: continue
                                if (!start.pressed) continue
                                val x0 = start.position.x; val y0 = start.position.y
                                var dx = 0f; var dy = 0f
                                while (true) {
                                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    val c = e.changes.firstOrNull() ?: break
                                    dx = c.position.x - x0; dy = c.position.y - y0
                                    if (!c.pressed) break
                                }
                                if (pageCount > 1 && kotlin.math.abs(dx) > swipeThreshold && kotlin.math.abs(dx) > 2 * kotlin.math.abs(dy)) {
                                    val target = (pager.currentPage + if (dx < 0) 1 else -1).coerceIn(0, pageCount - 1)
                                    scope.launch { pager.animateScrollToPage(target) }
                                }
                            }
                        }
                    }
            ) {
                // nagłówek: panel "szkło" – nazwa listy, synchronizacja, statystyki/ustawienia, kafelki liczb
                GlassPanel(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.padding(start = 16.dp, end = 12.dp, top = if (collapsed) 8.dp else 12.dp, bottom = if (collapsed) 8.dp else 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = if (collapsed) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                                SyncIndicator(prefs, syncing, onSync)
                            }
                            GlassIconButton(onCalendar, "Kalendarz") { Icon(Icons.Default.DateRange, "Kalendarz", Modifier.size(20.dp)) }
                            Spacer(Modifier.width(8.dp))
                            var menuOpen by remember { mutableStateOf(menuInitiallyOpen) }
                            var pauseAsk by remember { mutableStateOf(false) }
                            if (pauseAsk) {
                                val pctx = androidx.compose.ui.platform.LocalContext.current
                                androidx.compose.material3.AlertDialog(onDismissRequest = { pauseAsk = false },
                                    title = { Text("Wyłączyć aplikację?") },
                                    text = { Text("Zatrzymam pływającą ikonkę, informacje przy połączeniach, synchronizację, kopie i przypomnienia. Wszystko wróci samo po ponownym otwarciu DrewList.") },
                                    confirmButton = { androidx.compose.material3.TextButton(onClick = { pauseAsk = false; pl.motak.zamowienia.AppControl.pause(pctx) }) { Text("Wyłącz") } },
                                    dismissButton = { androidx.compose.material3.TextButton(onClick = { pauseAsk = false }) { Text("Anuluj") } })
                            }
                            Box {
                                GlassIconButton({ menuOpen = true }, "Menu") { Icon(Icons.Default.MoreVert, "Menu", Modifier.size(20.dp)) }
                                androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    @Composable fun item(label: String, icon: @Composable () -> Unit, onClick: () -> Unit) = androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(label) }, leadingIcon = icon, onClick = { menuOpen = false; onClick() })
                                    if (hasNoDue) item("Bez terminu", { Icon(Icons.Default.KeyboardArrowDown, null) }, { jumpNoDue++ })
                                    item("Dzisiejsze połączenia", { Icon(Icons.Default.Phone, null) }, onCalls)
                                    item("Kasa", { Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_coin), null) }, onSettlement)
                                    item("Statystyki", { Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_stats), null) }, onStats)
                                    item("Magazyn", { Icon(Icons.Default.Home, null) }, { onWarehouse() })
                                    item("Samochody", { Icon(Icons.Default.Build, null) }, onVehicles)
                                    item("Ostrzeżenia", { Icon(Icons.Default.Warning, null, tint = BlacklistRed) }, { onBlacklist() })
                                    item("Ustawienia", { Icon(Icons.Default.Settings, null) }, onSettings)
                                    item("Wyłącz aplikację", { Icon(Icons.Default.Close, null) }, { pauseAsk = true })
                                }
                            }
                        }
                        if (!collapsed) {
                            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatTile("$open", "do realizacji", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                                StatTile(pl.motak.zamowienia.data.Stats.fmtNum(openMp.mp), listOfNotNull("mp", openMp.pal.takeIf { it > 0 }?.let { pl.motak.zamowienia.data.Stats.fmtNum(it) + " pal" },
                                    openMp.scinki.takeIf { it > 0 }?.let { pl.motak.zamowienia.data.Stats.fmtNum(it) + " ścinki" }, openMp.inne.takeIf { it > 0 }?.let { "$it inne" }).joinToString(" • "), pc(pal.accentText), Modifier.weight(1f))
                                StatTile("$overdueN", "zaległe", if (overdueN > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (pages.size > 1) {
                    val tabScroll = androidx.compose.foundation.rememberScrollState()
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(tabScroll).padding(start = 12.dp, end = 12.dp, top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pages.forEachIndexed { i, (_, name) ->
                            val (openN, _) = tabInfo.getOrElse(i) { 0 to pl.motak.zamowienia.data.Qty() }
                            ListTab(name, openN, pager.currentPage == i) { scope.launch { pager.animateScrollToPage(i) } }
                        }
                    }
                }
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp).border(1.dp, pc(pal.glassBorder), RoundedCornerShape(14.dp)),
                    placeholder = { FitText("Szukaj: tytuł, notatka, telefon", MaterialTheme.typography.bodyLarge, minScale = 0.8f) },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Clear, "Wyczyść") }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        focusedContainerColor = pc(pal.glass),
                        unfocusedContainerColor = pc(pal.glass),
                        unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
                // v1.70: przycisk na całą szerokość (te same marginesy co wyszukiwarka)
                if (!collapsed) Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp)) {
                    val noDueN = remember(pageSplit, pager.currentPage) { OrderGroups.noDueCount(pageSplit.getOrElse(pager.currentPage.coerceIn(0, pageCount - 1)) { emptyList() }) }
                    DoneSplitButton(
                        doneCount = doneCount, noDueCount = noDueN, unpaidCount = unpaidCount, unpaidAmount = unpaidAmount,
                        onDone = onToggleShowDone, onNoDue = { jumpNoDue++ }, onUnpaid = onUnpaid,
                    )
                }
            }
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // v1.62: dwa małe przyciski jeden nad drugim: ⬆ na początek, ⬇ na koniec; widoczny tylko ten, który ma sens
            if (curList.canScrollForward || curList.canScrollBackward) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (curList.canScrollBackward) JumpFab(Icons.Default.KeyboardArrowUp, "Na początek listy") { scope.launch { curList.animateScrollToItem(0) } }
                    if (curList.canScrollForward) JumpFab(Icons.Default.KeyboardArrowDown, "Na koniec listy") { scope.launch { curList.animateScrollToItem((curList.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) } }
                }
            }
            ExtendedFloatingActionButton(
                onClick = { onAdd(currentId) },
                shape = RoundedCornerShape(20.dp),
                containerColor = pc(pal.accent),
                contentColor = pc(pal.onAccent),
                icon = { Icon(Icons.Default.Add, null, Modifier.size(26.dp)) },
                text = { Text("Nowe", style = MaterialTheme.typography.titleMedium) },
                modifier = Modifier.semantics { contentDescription = "Nowe zamówienie" },
            )
            }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        PullToRefreshBox(
            isRefreshing = syncing,
            onRefresh = onSync,
            modifier = Modifier.padding(pad).fillMaxSize(),
        ) {
            // przewijanie stron tylko przez karty list / nagłówek – karty zamówień zachowują swoje gesty
            androidx.compose.foundation.pager.HorizontalPager(
                state = pager, userScrollEnabled = false, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1,
                key = { pages.getOrNull(it)?.first ?: "all" },
            ) { page ->
                val pageOrders = pageSplit.getOrElse(page) { emptyList() }
                val pageDone = doneSplit.getOrElse(page) { emptyList() }
                // grupy i obciążenie dni: pierwszy raz od razu, kolejne przeliczenia w tle (Dispatchers.Default) – bez pracy na wątku UI przy przewijaniu
                val firstPage = remember(page, prefs.limit) { PageModel.build(pageOrders, prefs.limit) }
                val model by androidx.compose.runtime.produceState(firstPage, pageOrders, prefs.limit) {
                    val m = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        PageModel.build(pageOrders, prefs.limit)
                    }
                    if (m != value) value = m
                }
                val groups = model.groups
                val listState = listStates[page.coerceIn(0, listStates.size - 1)]
                // Lista zakotwicza widok na kluczu pierwszej widocznej pozycji – gdy po synchronizacji pojawi się „★ Ważne” / „Zaległe” nad nią,
                // widok zostawał na innej grupie. Jeśli użytkownik jest na samej górze, po zmianie danych wracamy na górę (bez animacji).
                var userAtTop by remember { mutableStateOf(true) }
                LaunchedEffect(listState) {
                    snapshotFlow { listState.isScrollInProgress }.collect { moving ->
                        if (!moving) userAtTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                    }
                }
                LaunchedEffect(groups) { if (userAtTop && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) listState.scrollToItem(0) }
                val leading = alerts.size + (if (!prefs.signedIn) 1 else 0) + (if (pageOrders.isEmpty()) 1 else 0)
                LaunchedEffect(jumpNoDue) {
                    if (jumpNoDue > 0 && page == pager.currentPage) {
                        val idx = OrderGroups.headerIndex(groups, OrderGroups.NODUE_KEY, leading)
                        if (idx >= 0) { userAtTop = false; listState.animateScrollToItem(idx) }
                    }
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = listPadding(104.dp, top = 4.dp),
                ) {
                    // terminy samochodów (przegląd / tachograf / OC) – w ciągu 30 dni lub po terminie
                    items(alerts, key = { "veh_" + it.key }) { a -> VehicleAlertBanner(a, onOpen = onVehicles, onDismiss = { onAlertDismiss(a) }) }
                    if (!prefs.signedIn) {
                        item(key = "signin") { SignInBanner(onSettings) }
                    }
                    if (pageOrders.isEmpty()) {
                        item(key = "empty") {
                            if (query.isBlank()) EmptyState("Brak zamówień", "Dodaj pierwsze zamówienie przyciskiem poniżej\nalbo pociągnij w dół, aby zsynchronizować.")
                            else EmptyState("Nic nie znaleziono", "Brak zamówień pasujących do „$query”.")
                        }
                    }
                    groups.forEach { g ->
                      stickyHeader(key = "h_${g.key}", contentType = "header") {
                          val extra = model.headers[g.key]
                          val dayMp = extra?.dayMp ?: 0.0
                          GroupHeader(g.title, g.overdue, g.orders.size,
                              extra?.suffix ?: "",
                              loadColor = if (dayMp > 0) LoadColors.of(dayMp, prefs.limit, true) else null)
                      }
                      itemsIndexed(g.orders, key = { _, it -> it.localId }, contentType = { _, _ -> "order" }) { i, o ->
                        SwipeableOrderCard(
                            o,
                            first = i == 0, last = i == g.orders.lastIndex,
                            listName = null,
                            onClick = { onOpen(o) },
                            onToggle = {
                                onToggleDone(o)
                                scope.launch { showUndo(snack, onHaptic = buzzUndo, text = (if (o.isCompleted) "Przywrócono: " else "Zrealizowano: ") + o.title.ifBlank { "zamówienie" }) { onUndo(o) } }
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
                    // kompaktowy wiersz zamiast długiej listy zrealizowanych
                    val doneN = pageDone.size
                    if (query.isBlank() && (doneN > 0 || hasDone)) {
                        item(key = "done_row") { DoneRow(onToggleShowDone) }
                    }
                }
            }
        }
    }
    }
    }
}

/** Wskaźnik synchronizacji pod nazwą listy (dotknięcie = synchronizuj teraz). Nie blokuje UI. */
@Composable
private fun SyncIndicator(p: PrefsState, syncing: Boolean, onSync: () -> Unit) {
    val error = p.lastError != null && !syncing
    // odświeżanie etykiety co 30 s
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(30_000); now = System.currentTimeMillis() } }
    LaunchedEffect(p.lastSync) { now = System.currentTimeMillis() }
    val text = when {
        syncing -> "Synchronizacja…"
        error -> "Błąd synchronizacji – dotknij, aby ponowić"
        p.lastSync == 0L -> "Synchronizacja: jeszcze nie"
        else -> "Synchronizacja: " + SyncAgo.label(now - p.lastSync)
    }
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = "Synchronizuj teraz", onClick = onSync).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            syncing -> CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.5.dp, color = color)
            error -> Icon(Icons.Default.Warning, null, Modifier.size(14.dp), tint = color)
            else -> Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = color)
        }
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Odstępy listy (karty mają własne marginesy poziome). */
internal fun listPadding(bottom: androidx.compose.ui.unit.Dp, top: androidx.compose.ui.unit.Dp = 0.dp) = PaddingValues(0.dp, top, 0.dp, bottom)

/** Okrągło-kwadratowy przycisk ikony na panelu „szkło” (statystyki, ustawienia). */
@Composable
internal fun GlassIconButton(onClick: () -> Unit, label: String, icon: @Composable () -> Unit) {
    val p = LocalAppPalette.current
    Box(
        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(pc(p.glass)).border(1.dp, pc(p.glassBorder), RoundedCornerShape(12.dp))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) { icon() } }
}

/** Kafelek liczby w nagłówku (np. 5 / do realizacji). */
@Composable
internal fun StatTile(value: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    val p = LocalAppPalette.current
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(pc(p.tile)).border(1.dp, pc(p.glassBorder), RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, maxLines = 1)
        FitText(label, MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minScale = 0.8f)
    }
}

/** Zakładka listy jako osobny zaokrąglony panel (wybrana: akcent tonalny z ramką). */
@Composable
internal fun ListTab(name: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val p = LocalAppPalette.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.clip(shape).background(pc(if (selected) p.accentSoft else p.glass))
            .border(1.dp, pc(if (selected) p.accentBorder else p.glassBorder), shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1,
            color = if (selected) pc(p.accentText) else MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(6.dp))
        Text("$count", style = MaterialTheme.typography.labelMedium,
            color = if (selected) pc(p.accentText) else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * v1.70: przycisk dzielony pod wyszukiwarką (zamiast trzech pigułek).
 * Lewa część „✓ Zrealizowane (N)” – od razu otwiera ekran zrealizowanych;
 * prawa „▾” – menu: „Bez terminu (N)” (przewija do grupy) i „Niezapłacone (N) • X zł” (ekran nieopłaconych).
 */
@Composable
internal fun DoneSplitButton(
    doneCount: Int, noDueCount: Int, unpaidCount: Int, unpaidAmount: Double,
    onDone: () -> Unit, onNoDue: () -> Unit, onUnpaid: () -> Unit,
) {
    val p = LocalAppPalette.current
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val okC = pc(p.okFg); val payC = pc(p.payFg)
    val subC = MaterialTheme.colorScheme.onSurfaceVariant
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).clip(shape).background(pc(p.glass))
                .border(1.dp, if (open) pc(p.accent) else pc(p.glassBorder), shape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // duże pole dotyku: cała szerokość poza strzałką
            Row(
                Modifier.weight(1f).fillMaxHeight().clickable(onClick = onDone).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Check, null, Modifier.size(22.dp), tint = okC); Spacer(Modifier.width(10.dp))
                Text("Zrealizowane ($doneCount)", style = MaterialTheme.typography.titleMedium, color = okC,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 12.dp).background(pc(p.glassBorder)))
            Box(
                Modifier.width(56.dp).fillMaxHeight().clickable { open = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, "Więcej: bez terminu, niezapłacone",
                    Modifier.size(28.dp), tint = pc(p.accentText))
            }
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = androidx.compose.foundation.BorderStroke(1.dp, pc(p.glassBorder)),
        ) {
            androidx.compose.material3.DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurface) },
                text = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Bez terminu", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            Text(" ($noDueCount)", style = MaterialTheme.typography.titleSmall, color = subC)
                        }
                        Text(if (noDueCount > 0) "przewija do grupy na dole" else "brak zamówień bez terminu", style = MaterialTheme.typography.bodySmall, color = subC)
                    }
                },
                enabled = noDueCount > 0,
                onClick = { open = false; onNoDue() },
            )
            androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = pc(p.glassBorder))
            androidx.compose.material3.DropdownMenuItem(
                leadingIcon = { Icon(androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_coin), null, tint = payC) },
                text = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Niezapłacone", style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = payC)
                            Text(" ($unpaidCount)", style = MaterialTheme.typography.titleSmall, color = subC)
                            if (unpaidAmount > 0) Text(" • " + pl.motak.zamowienia.data.Stats.fmtMoney(unpaidAmount), style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, color = payC)
                        }
                        Text("otwiera ekran ›", style = MaterialTheme.typography.bodySmall, color = subC)
                    }
                },
                onClick = { open = false; onUnpaid() },
            )
        }
    }
}

/** Mała kolorowa „pigułka” na panelu szkła (Zrealizowane ›, Niezapłacone ›). */
@Composable
internal fun GlassPill(text: String, color: androidx.compose.ui.graphics.Color, icon: androidx.compose.ui.graphics.vector.ImageVector?, onClick: () -> Unit) {
    val p = LocalAppPalette.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.clip(shape).background(pc(p.glass)).border(1.dp, pc(p.glassBorder), shape).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(15.dp), tint = color); Spacer(Modifier.width(5.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun SyncStatusChip(p: PrefsState, syncing: Boolean, onSync: () -> Unit) {
    val error = p.lastError != null
    val text = when {
        syncing -> "Synchronizacja…"
        error -> "Błąd synchronizacji"
        p.lastSync == 0L -> "Jeszcze nie synchronizowano"
        else -> "Zsynchr. " + DateUtils.getRelativeTimeSpanString(p.lastSync, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
    }
    Surface(
        onClick = onSync,
        shape = RoundedCornerShape(50),
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (error) Icons.Default.Warning else Icons.Default.Refresh, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SignInBanner(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.AccountCircle, null, Modifier.size(32.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Połącz z Google Tasks", style = MaterialTheme.typography.titleSmall)
                Text("Dotknij, aby zalogować się w Ustawieniach", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SwipeableOrderCard(
    o: Order, listName: String?, first: Boolean = true, last: Boolean = true, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit,
    onCancel: (Boolean) -> Unit, onDelete: () -> Unit = {}, onStar: () -> Unit = {}, startExpanded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // celowe, długie przesunięcie: próg 60 % szerokości, prędkość "rzutu" ignorowana,
    // ikona rośnie podczas przeciągania, wibracja po przekroczeniu progu, puszczenie wcześniej = powrót
    // Przesuwanie trzyma przesunięcie w mutableFloatStateOf (bez coroutines na każdy ruch);
    // Animatable tylko do sprężystego powrotu po puszczeniu – ten sam próg i sprężyna.
    val onClickS = androidx.compose.runtime.rememberUpdatedState(onClick)
    val onToggleS = androidx.compose.runtime.rememberUpdatedState(onToggle)
    val onCallS = androidx.compose.runtime.rememberUpdatedState(onCall)
    val onCancelS = androidx.compose.runtime.rememberUpdatedState(onCancel)
    val onDeleteS = androidx.compose.runtime.rememberUpdatedState(onDelete)
    val onStarS = androidx.compose.runtime.rememberUpdatedState(onStar)
    val stableClick = remember { { onClickS.value() } }
    val stableToggle = remember { { onToggleS.value() } }
    val stableCall = remember { { n: String -> onCallS.value(n) } }
    val stableCancel = remember { { c: Boolean -> onCancelS.value(c) } }
    val stableDelete = remember { { onDeleteS.value() } }
    val stableStar = remember { { onStarS.value() } }
    var dragOffset by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val settle = remember { androidx.compose.animation.core.Animatable(0f) }
    var settling by remember { mutableStateOf(false) }
    var width by remember { androidx.compose.runtime.mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val hapticsOn = LocalHaptics.current
    val swipeDone = LocalDoneMode.current != "circle" // tryb "Kółko": przesunięcie w prawo wyłączone (w lewo = edycja zostaje)
    val buzz = rememberBuzz()
    val buzzS = androidx.compose.runtime.rememberUpdatedState(buzz)
    val toggle = remember { { buzzS.value(); stableToggle() } }
    val threshold = width * SWIPE_THRESHOLD
    val c = LocalStatusColors.current
    val shape = rowShape(first, last)
    val classic = LocalClassicView.current
    val shown = if (settling) settle.value else dragOffset
    Box((if (classic) modifier else modifier.padding(horizontal = 12.dp, vertical = 3.dp).clip(shape)).onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        val v = shown
        if (v != 0f) {
            val progress = (kotlin.math.abs(v) / threshold).coerceIn(0f, 1f)
            val right = v > 0
            val bg = when {
                !armed -> MaterialTheme.colorScheme.surfaceContainerHigh
                right -> if (o.isCompleted) c.openBg else c.doneBg
                else -> MaterialTheme.colorScheme.secondaryContainer
            }
            Box(
                Modifier.matchParentSize().background(bg).padding(horizontal = 24.dp),
                contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer {
                        val sc = 0.6f + 0.6f * progress
                        scaleX = sc; scaleY = sc; alpha = 0.35f + 0.65f * progress
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (right) 0f else 1f, 0.5f)
                    },
                ) {
                    if (right) {
                        Icon(if (o.isCompleted) Icons.Default.Refresh else Icons.Default.Check, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (o.isCompleted) "Przywróć" else "Zrealizowane", style = MaterialTheme.typography.labelLarge)
                    } else {
                        Text("Edytuj", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Default.Edit, null)
                    }
                }
            }
        }
        Box(
            Modifier
                .offset { androidx.compose.ui.unit.IntOffset((if (settling) settle.value else dragOffset).roundToInt(), 0) }
                .draggable(
                    orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
                    state = androidx.compose.foundation.gestures.rememberDraggableState { d ->
                        dragOffset = (dragOffset + d).coerceIn(-width.toFloat(), if (swipeDone) width.toFloat() else 0f)
                        val nowArmed = kotlin.math.abs(dragOffset) >= threshold
                        if (nowArmed != armed) {
                            armed = nowArmed
                            if (nowArmed && hapticsOn) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragStopped = { _ -> // prędkość celowo pomijana
                        val end = dragOffset
                        armed = false
                        when {
                            end >= threshold -> toggle()
                            end <= -threshold -> stableClick() // w lewo = edycja
                        }
                        settling = true
                        settle.snapTo(end)
                        settle.animateTo(0f, androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))
                        dragOffset = 0f
                        settling = false
                    },
                ),
        ) {
            OrderCard(o, listName, stableClick, toggle, stableCall, stableCancel, stableDelete, stableStar, startExpanded, last = last)
        }
    }
}

/** Widok klasyczny: wiersz Tasks; style v1.78 – czytelniejsza hierarchia (wszystkie dane i akcje zostają). */
@Composable
private fun ClassicOrderRow(
    o: Order, onClick: () -> Unit, onToggle: () -> Unit, onCancel: (Boolean) -> Unit, onDelete: () -> Unit, onStar: () -> Unit,
    onCall: (String) -> Unit = {},
) {
    val info = remember(o.notes, o.phones, o.completedAt, o.status) { TileInfo.of(o) }
    val bl = rememberBlacklistEntry(info.numbers)
    val note = if (o.isCompleted) null else pl.motak.zamowienia.data.NotesFields.note(o.notes)
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    val styleId = LocalClassicListStyle.current
    val themed = ClassicListStyles.isThemed(styleId)
    val titleMain = o.title.ifBlank { "(bez tytułu)" }
    val due = Format.due(o.due)?.let { d -> Format.dueDate(o.due)?.takeIf { !o.isCompleted }?.let { d + overdueSuffix(it) } ?: d }
    val phone = info.numbers.firstOrNull()
    val phoneShort = phone?.let { pl.motak.zamowienia.data.PhoneUtils.short(it) }
    val doc = info.doc?.takeIf { it.kind == pl.motak.zamowienia.data.DocKind.INVOICE }?.label
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(start = 2.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
            CheckCircle(o, onToggle)
            Column(Modifier.weight(1f).padding(vertical = if (themed) 10.dp else 8.dp)) {
                val alerts = listOfNotNull(
                    bl?.let { "⚠ " + it.reason.ifBlank { "ostrzeżenie" } },
                    if (info.vip) "★ VIP" + (info.vipDesc?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") else null,
                    note?.let { "📝 $it" },
                )
                if (alerts.isNotEmpty()) {
                    Text(
                        alerts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (bl != null) MaterialTheme.colorScheme.error else sub,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    if (themed) titleMain else listOf(titleMain, info.preview.replace('\n', ' ')).filter { it.isNotBlank() }.joinToString(" • "),
                    style = if (themed) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                    fontWeight = if (themed) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                    color = if (o.isCompleted) sub else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (o.isCompleted) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                )
                if (themed && info.preview.isNotBlank()) {
                    Text(info.preview.replace('\n', ' '), style = MaterialTheme.typography.bodyMedium, color = sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (themed) {
                    if (!info.address.isNullOrBlank()) {
                        Text(info.address, style = MaterialTheme.typography.bodySmall, color = sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    val meta = listOfNotNull(due, doc).joinToString(" • ")
                    if (meta.isNotEmpty()) {
                        Text(meta, style = MaterialTheme.typography.labelMedium, color = pc(LocalAppPalette.current.accentText), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (phone != null && phoneShort != null) {
                        Text(
                            "Zadzwoń · $phoneShort",
                            style = MaterialTheme.typography.labelLarge,
                            color = pc(LocalAppPalette.current.accentText),
                            modifier = Modifier.padding(top = 2.dp).clickable { onCall(phone) },
                            maxLines = 1,
                        )
                    }
                } else {
                    val second = listOfNotNull(due, info.address?.takeIf { it.isNotBlank() }, phoneShort, doc).joinToString(" • ")
                    if (second.isNotEmpty()) Text(second, style = MaterialTheme.typography.bodySmall, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            StarButton(o.starred, onStar)
            OrderMenu(o, onClick, onToggle, onCancel, onDelete, onStar)
        }
        androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Notatka do zamówienia: Zapisz / Usuń / Anuluj (null = usuń). */
@Composable
internal fun NoteDialog(initial: String, onSave: (String?) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.isBlank()) "Dodaj notatkę" else "Edytuj notatkę") },
        text = {
            androidx.compose.material3.OutlinedTextField(t, { t = it.replace('\n', ' ') }, Modifier.fillMaxWidth(),
                placeholder = { Text("np. dzwonić przed przyjazdem") }, singleLine = false, maxLines = 4)
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onSave(t.trim().ifEmpty { null }) }) { Text("Zapisz") } },
        dismissButton = {
            Row {
                if (initial.isNotBlank()) androidx.compose.material3.TextButton(onClick = { onSave(null) }) { Text("Usuń", color = MaterialTheme.colorScheme.error) }
                androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Anuluj") }
            }
        },
    )
}

/** v1.67–1.74: „Wpłata / rata” – kwota, miejsce: Saszetka (domyślnie) / Biuro, notatka. */
@Composable
internal fun InstallmentDialog(total: Double, notes: String, onSave: (Double, Boolean, String) -> Unit, onDismiss: () -> Unit) {
    val rest = pl.motak.zamowienia.data.Installments.remaining(total, notes)
    var amt by remember { mutableStateOf("") }
    var cash by remember { mutableStateOf(true) } // Saszetka = domyślnie
    var note by remember { mutableStateOf("") }
    val v = amt.replace(Regex("[\\s\\u00a0]"), "").replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val hist = pl.motak.zamowienia.data.Installments.list(notes)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wpłata / rata") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (total > 0) "Do zapłaty: " + pl.motak.zamowienia.data.Settlement.fmtZl(total) + ", zostało " + pl.motak.zamowienia.data.Settlement.fmtZl(rest)
                    else "Brak kwoty zamówienia (ustaw cenę) – wpłaty będą tylko zapisane.", style = MaterialTheme.typography.bodyMedium)
                androidx.compose.material3.OutlinedTextField(amt, { amt = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                    label = { Text("Kwota (zł)") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                if (rest > 0) androidx.compose.material3.TextButton(onClick = { amt = pl.motak.zamowienia.data.Stats.compactNum(pl.motak.zamowienia.data.Stats.fmtNum(rest)) }) { Text("Całość: " + pl.motak.zamowienia.data.Settlement.fmtZl(rest)) }
                Text("Miejsce wpłaty", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(selected = cash, onClick = { cash = true }, label = { Text("Saszetka") })
                    androidx.compose.material3.FilterChip(selected = !cash, onClick = { cash = false }, label = { Text("Biuro") })
                }
                androidx.compose.material3.OutlinedTextField(note, { note = it.replace('\n', ' ') }, Modifier.fillMaxWidth(),
                    label = { Text("Notatka (opcjonalnie)") }, singleLine = true)
                if (hist.isNotEmpty()) {
                    Text("Historia wpłat:", style = MaterialTheme.typography.labelLarge)
                    hist.forEach { Text(pl.motak.zamowienia.data.Installments.historyLine(it), style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(enabled = v != null, onClick = { v?.let { onSave(it, cash, note) } }) { Text("Zapisz") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/** Próg przesunięcia karty (część szerokości). */
const val SWIPE_THRESHOLD = 0.6f

/** Snackbar "Cofnij" przez ok. 5 s po oznaczeniu jako zrealizowane. */
suspend fun showUndo(snack: SnackbarHostState, text: String, onHaptic: (() -> Unit)? = null, onUndo: () -> Unit) {
    snack.currentSnackbarData?.dismiss()
    val r = kotlinx.coroutines.withTimeoutOrNull(5_000) {
        snack.showSnackbar(text, actionLabel = "Cofnij", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
    }
    if (r == null) snack.currentSnackbarData?.dismiss()
    if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) { onHaptic?.invoke(); onUndo() }
}

/** Kształt karty zamówienia (zaokrąglony panel). */
@Suppress("UNUSED_PARAMETER")
internal fun rowShape(first: Boolean, last: Boolean): androidx.compose.ui.graphics.Shape = RoundedCornerShape(20.dp)

/** Kółko jak w Google Tasks: puste = do realizacji, wypełnione ✓ = zrealizowane, ✕ = rezygnacja. Dotknięcie = przełącz. */
@Composable
internal fun CheckCircle(o: Order, onToggle: () -> Unit) {
    // tryb "Przesunięcie": bez kółka (oznaczanie tylko przesunięciem / menu ⋮)
    if (LocalDoneMode.current == "swipe") { Spacer(Modifier.width(14.dp)); return }
    val big = LocalTileSize.current == TileSize.LARGE
    val d = if (big) 26.dp else 22.dp
    Box(
        Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(onClickLabel = if (o.isCompleted) "Przywróć" else "Oznacz jako zrealizowane", onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        when {
            o.isCancelled -> Box(Modifier.size(d).border(2.dp, MaterialTheme.colorScheme.error, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, null, Modifier.size(d * 0.7f), tint = MaterialTheme.colorScheme.error)
            }
            o.isCompleted -> Box(Modifier.size(d).background(pc(LocalAppPalette.current.okFg), androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, null, Modifier.size(d * 0.75f), tint = MaterialTheme.colorScheme.background)
            }
            else -> Box(Modifier.size(d).border(2.dp, MaterialTheme.colorScheme.onSurfaceVariant, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderCard(o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit, onCancel: (Boolean) -> Unit = {}, onDelete: () -> Unit = {}, onStar: () -> Unit = {}, startExpanded: Boolean = false, last: Boolean = true) {
    // dotknięcie wiersza = rozwiń / zwiń (edycja: przesunięcie w lewo albo menu ⋮); kółko = zrealizowane
    if (LocalClassicView.current) { ClassicOrderRow(o, onClick, onToggle, onCancel, onDelete, onStar, onCall); return }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(o.localId) { mutableStateOf(startExpanded) }
    val toggleExpand = { expanded = !expanded }
    val due = Format.dueDate(o.due)
    val overdue = due != null && !o.isCompleted && due.isBefore(LocalDate.now())
    val pal = LocalAppPalette.current
    val ts = LocalTileSize.current
    val big = false
    // karta "szkło"; tło nieprzezroczyste pod spodem, żeby przy przesuwaniu nie prześwitywał kolor akcji
    val info = remember(o.notes, o.phones, o.completedAt, o.status) { TileInfo.of(o) }
    val vipOrder = info.vip
    val labelsBottom = LocalLabelsBottom.current
    val ownPrice = info.price
    val blEntry = rememberBlacklistEntry(info.numbers)
    // ramka: VIP = pomarańczowa (ma pierwszeństwo), cena własna = czerwona
    val outline = if (vipOrder) androidx.compose.ui.graphics.Color(info.vipColor.argb) else if (ownPrice != null) PriceRed else null
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
        .glass(RoundedCornerShape(20.dp), border = outline, borderWidth = if (outline != null) 1.5.dp else 1.dp).clickable(onClick = toggleExpand)) {
        val vpad = when (ts) { TileSize.COMPACT -> 0.dp; TileSize.NORMAL -> 1.dp; TileSize.LARGE -> 4.dp }
        Column(Modifier.animateContentSize().padding(top = vpad, bottom = vpad)) {
        // górny rząd: kółko | tytuł + uwagi | gwiazdka | menu
        Row(Modifier.fillMaxWidth().padding(start = 2.dp), verticalAlignment = Alignment.Top) {
            CheckCircle(o, onToggle)
            Column(Modifier.weight(1f).padding(top = 9.dp, bottom = 4.dp)) {
                // tytuł (pogrubiony) i uwagi (zwykłe, jaśniejsze) w jednym tekście: „5mp 25cm Uwagi”
                val preview = if (expanded) info.fullText else info.preview
                val titleStyle = when (ts) {
                    TileSize.LARGE -> MaterialTheme.typography.titleLarge
                    TileSize.COMPACT -> MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    else -> MaterialTheme.typography.titleMedium.copy(fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp), fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                val titleColor = if (o.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                val noteColor = MaterialTheme.colorScheme.onSurfaceVariant
                val inline = androidx.compose.ui.text.buildAnnotatedString {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = titleColor, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        textDecoration = if (o.isCompleted) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)) {
                        append(o.title.ifBlank { "(bez tytułu)" })
                    }
                    if (preview.isNotBlank()) withStyle(androidx.compose.ui.text.SpanStyle(color = titleColor, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)) {
                        append(" • "); append(if (expanded) preview else preview.replace('\n', ' '))
                    }
                }
                if (!o.isCompleted) pl.motak.zamowienia.data.NotesFields.note(o.notes)?.let { nt ->
                    val onNoteT = LocalOnNote.current
                    var nd by remember { mutableStateOf(false) }
                    if (nd && onNoteT != null) NoteDialog(nt, { n -> nd = false; onNoteT(o, n) }, { nd = false })
                    NoteLabel(nt, Modifier.padding(bottom = 4.dp, end = 4.dp).clip(RoundedCornerShape(16.dp)).clickable(enabled = onNoteT != null) { nd = true })
                }
                pl.motak.zamowienia.data.PartialDelivery.label(o.notes, o.title)?.let { DeliveryLogLabel(it, Modifier.padding(bottom = 4.dp, end = 4.dp)) }
                LocalPrices.current?.let { pr -> pl.motak.zamowienia.data.Installments.summary(pl.motak.zamowienia.data.Stats.amount(o, pr), o.notes) }
                    ?.let { DeliveryLogLabel("💰 $it", Modifier.padding(bottom = 4.dp, end = 4.dp)) }
                if (!labelsBottom) VipPriceRow(vipOrder, ownPrice, Modifier.padding(bottom = 4.dp, end = 4.dp), info.doc, info.delivery, blEntry, info.vipDesc, info.vipColor)
                Text(
                    inline, style = titleStyle,
                    maxLines = if (expanded) Int.MAX_VALUE else 4, // tytuł (ilość + długość) zawsze w całości; ucinane są tylko uwagi na końcu
                    overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StarButton(o.starred, onStar)
                KmLabel(o)
            }
            OrderMenu(o, onClick, onToggle, onCancel, onDelete, onStar)
        }
        // pod spodem na całą szerokość karty: telefon | adres, plakietki, szczegóły
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = if (ts == TileSize.COMPACT) 8.dp else 10.dp)) {
                val numbers = info.numbers
                val phone = numbers.firstOrNull()
                val address = info.address
                if (phone != null || address != null) {
                    ContactRow(phone, address, Modifier.padding(top = if (ts == TileSize.COMPACT) 2.dp else 4.dp), others = numbers.drop(1), allAddresses = info.addresses)
                }
                // faktura: widoczny przycisk „Wyślij fakturę” (WhatsApp do sekretarki)
                if (info.doc?.kind == pl.motak.zamowienia.data.DocKind.INVOICE && !o.isCancelled) {
                    val wctx = LocalContext.current
                    androidx.compose.material3.OutlinedButton(onClick = { pl.motak.zamowienia.call.WhatsApp.sendInvoice(wctx, o) },
                        Modifier.padding(top = 6.dp).height(40.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Wyślij fakturę")
                    }
                }
                // plakietki: bez "Do realizacji" (oczywiste)
                val payLater = o.isPayLater && !o.isCancelled
                val doneAt = info.completed
                val vip = info.vip
                val office = info.office && !o.isCancelled
                val partial = pl.motak.zamowienia.data.PartialDelivery.isMarked(o.notes)
                if (partial || payLater || (labelsBottom && (blEntry != null || vipOrder || ownPrice != null || info.doc != null || info.delivery != null)) || office || o.isCancelled || o.dirty || overdue || doneAt != null || listName != null) {
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (overdue) TonalChip(Format.due(o.due)!! + overdueSuffix(due!!), pc(pal.error), pc(pal.errorBg), Icons.Default.DateRange)
                        if (o.isCancelled) StatusBadge(true, cancelled = true)
                        else doneAt?.let { TonalChip(pl.motak.zamowienia.data.NotesFields.formatStamp(it), pc(pal.okFg), pc(pal.okBg), Icons.Default.Check) }
                        if (labelsBottom) { blEntry?.let { WarningLabel(it.reason) }; if (vipOrder) VipBadge(desc = info.vipDesc, color = info.vipColor); info.doc?.let { DocChip(it) }; ownPrice?.let { PriceChip(it) }; info.delivery?.let { d -> TonalChip(pl.motak.zamowienia.data.NotesFields.deliveryLabel(d), VipOrange, VipOrange.copy(alpha = 0.18f), null, Modifier, compact = true) } }
                        if (partial) TonalChip("częściowa", pc(pal.infoFg), pc(pal.infoBg), null, Modifier, compact = true)
                        if (payLater) PayLaterBadge()
                        if (office) OfficeBadge()
                        if (o.dirty) TonalChip("niezsynchronizowane", MaterialTheme.colorScheme.onSurfaceVariant, pc(pal.glass), Icons.Default.Refresh)
                        listName?.let { TonalChip(it, pc(pal.infoFg), pc(pal.infoBg)) }
                    }
                }
                if (expanded) {
                    // pełne szczegóły: adres w całości + daty
                    val created = pl.motak.zamowienia.data.NotesFields.created(o.notes)
                        ?: o.createdAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp, end = 8.dp),
                        color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        address?.let { DetailLine("Adres", it) }
                        phone?.let { DetailLine("Telefon", pl.motak.zamowienia.data.PhoneUtils.pretty(it)) }
                        created?.let { DetailLine("Dodano", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                        DetailLine("Termin", (Format.due(o.due) ?: "brak") + if (overdue) overdueSuffix(due!!) else "")
                        doneAt?.let { DetailLine(if (o.isCancelled) "Rezygnacja" else "Zrealizowano", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                        if (o.isPayLater) DetailLine("Płatność", "zapłaci później")
                        else pl.motak.zamowienia.data.NotesFields.paidAt(o.notes)?.let { DetailLine("Zapłacono", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                        pl.motak.zamowienia.data.Installments.list(o.notes).forEachIndexed { i, p -> DetailLine("Wpłata ${i + 1}", pl.motak.zamowienia.data.Installments.historyLine(p)) }
                    }
                    val onPartialX = LocalOnPartial.current
                    if (onPartialX != null && !o.isCompleted && pl.motak.zamowienia.data.PartialDelivery.supported(o)) {
                        var pd by remember { mutableStateOf(false) }
                        if (pd) PartialDeliveryDialog(o, { q, m -> pd = false; onPartialX(o, q, m) }, { pd = false })
                        androidx.compose.material3.OutlinedButton(onClick = { pd = true }, Modifier.padding(top = 8.dp)) {
                            Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Dostawa częściowa")
                        }
                    }
                }
        }
        }
    }
}

@Composable
private fun OrderMenu(o: Order, onClick: () -> Unit, onToggle: () -> Unit, onCancel: (Boolean) -> Unit, onDelete: () -> Unit, onStar: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val bctx = androidx.compose.ui.platform.LocalContext.current
    val numbers = pl.motak.zamowienia.data.PhoneUtils.fromColumn(o.phones)
    // numer także z notatek/tytułu, gdy kolumna phones jest pusta (stare/niezsynchronizowane zamówienia)
    val hasPhone = numbers.isNotEmpty() || pl.motak.zamowienia.data.PhoneUtils.phonesColumn(o.title, o.notes).isNotBlank()
    val bl = rememberBlacklistEntry(numbers)
    var blDialog by remember { mutableStateOf(false) }
    var partialDialog by remember { mutableStateOf(false) }
    val onPartial = LocalOnPartial.current
    val onNote = LocalOnNote.current
    var noteDialog by remember { mutableStateOf(false) }
    val curNote = pl.motak.zamowienia.data.NotesFields.note(o.notes)
    if (noteDialog && onNote != null) NoteDialog(curNote.orEmpty(), { n -> noteDialog = false; onNote(o, n) }, { noteDialog = false })
    var instDialog by remember { mutableStateOf(false) }
    val onInstD = LocalOnInstallment.current; val pricesD = LocalPrices.current
    if (instDialog && onInstD != null && pricesD != null) InstallmentDialog(pl.motak.zamowienia.data.Stats.amount(o, pricesD), o.notes,
        { a, c, n -> instDialog = false; onInstD(o, a, c, n) }, { instDialog = false })
    if (partialDialog && onPartial != null) PartialDeliveryDialog(o, { q, m -> partialDialog = false; onPartial(o, q, m) }, { partialDialog = false })
    if (blDialog) BlacklistReasonDialog("Dodaj ostrzeżenie", bl?.reason.orEmpty(),
        { r -> numbers.forEach { n -> Blacklist.put(bctx, n, r) }; blDialog = false }, { blDialog = false })
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Default.MoreVert, "Więcej", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Edytuj") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                onClick = { menu = false; onClick() })
            if (pl.motak.zamowienia.data.InvoiceMessage.isInvoice(o) && !o.isCancelled) androidx.compose.material3.DropdownMenuItem(
                text = { Text("Wyślij fakturę") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, null) },
                onClick = { menu = false; pl.motak.zamowienia.call.WhatsApp.sendInvoice(bctx, o) })
            if (onNote != null && !o.isCompleted) androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (curNote == null) "Dodaj notatkę" else "Edytuj notatkę") }, leadingIcon = { Text("📝") },
                onClick = { menu = false; noteDialog = true })
            // v1.46: „Dostawa częściowa” zaraz pod „Edytuj” (wcześniej daleko w dół długiego menu); dla każdego otwartego zamówienia
            // drewna / palet / ścinek – bez ilości w tytule pozycja jest widoczna, ale nieaktywna z podpowiedzią
            if (onPartial != null && !o.isCompleted && pl.motak.zamowienia.data.Assortment.of(o.title, o.notes) != pl.motak.zamowienia.data.Assortment.INNE) {
                val ok = pl.motak.zamowienia.data.PartialDelivery.supported(o)
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(if (ok) "Dostawa częściowa" else "Dostawa częściowa (brak ilości w tytule)") },
                    leadingIcon = { Icon(Icons.Default.Check, null) }, enabled = ok,
                    onClick = { menu = false; partialDialog = true })
            }
            val onHistory = LocalOnHistory.current
            if (onHistory != null && hasPhone) androidx.compose.material3.DropdownMenuItem(
                text = { Text("Historia klienta") }, leadingIcon = { Icon(Icons.Default.AccountCircle, null) },
                onClick = { menu = false; onHistory(o) })
            val onPay = LocalOnPayLater.current
            if (onPay != null && !o.isCancelled) androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (o.isPayLater) "Zapłacono" else "Zapłaci później") },
                leadingIcon = { Icon(if (o.isPayLater) Icons.Default.Check else Icons.Default.DateRange, null) },
                onClick = { menu = false; onPay(o) })
            val onInst = LocalOnInstallment.current
            val instPrices = LocalPrices.current
            if (onInst != null && instPrices != null && !o.isCancelled && (o.isPayLater || pl.motak.zamowienia.data.Installments.list(o.notes).isNotEmpty())) androidx.compose.material3.DropdownMenuItem(
                text = { Text("Wpłata / rata") }, leadingIcon = { Text("💰") },
                onClick = { menu = false; instDialog = true })
            val onOffice = LocalOnOffice.current
            if (onOffice != null && !o.isCancelled) androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (pl.motak.zamowienia.data.NotesFields.isOffice(o.notes)) "Cofnij: zapłacone w biurze" else "Zapłacone w biurze") },
                leadingIcon = { Icon(Icons.Default.Check, null) },
                onClick = { menu = false; onOffice(o) })
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (o.starred) "Usuń gwiazdkę" else "Dodaj gwiazdkę") },
                leadingIcon = { StarIcon(o.starred) },
                onClick = { menu = false; onStar() })
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (o.isCompleted) "Przywróć do realizacji" else "Oznacz jako zrealizowane") },
                leadingIcon = { Icon(if (o.isCompleted) Icons.Default.Refresh else Icons.Default.Check, null) },
                onClick = { menu = false; onToggle() })
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (o.isCancelled) "Cofnij rezygnację" else "Zrezygnował",
                    color = if (o.isCancelled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(if (o.isCancelled) Icons.Default.Refresh else Icons.Default.Close, null,
                    tint = if (o.isCancelled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error) },
                onClick = { menu = false; onCancel(!o.isCancelled) })
            if (numbers.isNotEmpty()) {
                if (bl == null) androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Dodaj ostrzeżenie", color = BlacklistRed) },
                    leadingIcon = { Icon(Icons.Default.Warning, null, tint = BlacklistRed) },
                    onClick = { menu = false; blDialog = true })
                else {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Edytuj ostrzeżenie") }, leadingIcon = { Icon(Icons.Default.Warning, null, tint = BlacklistRed) },
                        onClick = { menu = false; blDialog = true })
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Usuń ostrzeżenie") }, leadingIcon = { Icon(Icons.Default.Close, null) },
                        onClick = { menu = false; numbers.forEach { n -> Blacklist.remove(bctx, n) } })
                }
            }
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Usuń", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; onDelete() })
        }
    }
}

/** v1.46: dostawa częściowa – ilość zawieziona + płatność za tę część. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PartialDeliveryDialog(o: Order, onConfirm: (Double, pl.motak.zamowienia.data.PayMode) -> Unit, onDismiss: () -> Unit) {
    val pd = pl.motak.zamowienia.data.PartialDelivery
    val ordered = pl.motak.zamowienia.data.Stats.units(o.title)
    val unit = pd.unit(o.title)
    var text by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(pl.motak.zamowienia.data.NotesFields.payMode(o.notes)) }
    val q = pd.parseQty(text)
    val check = pd.check(ordered, q)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dostawa częściowa") },
        text = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zamówiono: ${pd.fmt(ordered)}$unit")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pd.chips(o.title, ordered).forEach { c ->
                        FilterChip(selected = q == c, onClick = { text = pd.fmt(c) }, label = { Text(pd.fmt(c) + unit) })
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = text, onValueChange = { v -> text = v.filter { it.isDigit() || it == ',' || it == '.' } },
                    label = { Text("Zawieziono ($unit)") }, singleLine = true,
                    isError = text.isNotEmpty() && check == pl.motak.zamowienia.data.PartialDelivery.Check.INVALID,
                    supportingText = { Text(when {
                        text.isEmpty() -> "Więcej niż 0 i mniej niż ${pd.fmt(ordered)}$unit"
                        check == pl.motak.zamowienia.data.PartialDelivery.Check.INVALID -> "Ilość musi być > 0 i ≤ ${pd.fmt(ordered)}$unit"
                        check == pl.motak.zamowienia.data.PartialDelivery.Check.FULL -> "Cała ilość – zamówienie zostanie zrealizowane"
                        else -> "Zostanie: ${pd.fmt(ordered - q!!)}$unit"
                    }) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                )
                Text("Płatność za tę część", style = MaterialTheme.typography.labelLarge)
                pl.motak.zamowienia.data.PayMode.values().forEach { m ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { mode = m }) {
                        androidx.compose.material3.RadioButton(selected = mode == m, onClick = { mode = m })
                        Text(m.label)
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(enabled = check != pl.motak.zamowienia.data.PartialDelivery.Check.INVALID, onClick = { onConfirm(q!!, mode) }) { Text("OK") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/** Potwierdzenie rezygnacji klienta (lista, edycja). */
@Composable
fun CancelDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Close, null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("Klient zrezygnował?") },
        text = { Text("„${title.ifBlank { "zamówienie" }}” zostanie odhaczone w Google Tasks z dopiskiem „Status: Rezygnacja” i nie będzie liczone w statystykach. Można to cofnąć.") },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onConfirm) { Text("Zrezygnował", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row {
        Text("$label: ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
    }
}

/** Link "Zrealizowane ›" na końcu listy – otwiera osobny ekran. */
@Composable
private fun DoneRow(onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 88.dp)) {
        GlassPill("Zrealizowane ›", pc(LocalAppPalette.current.okFg), Icons.Default.Check, onClick)
    }
}

/** Nagłówek grupy dnia (przyklejony u góry przy przewijaniu): nazwa (wersaliki) po lewej, liczba • mp po prawej. */
@Composable
internal fun GroupHeader(title: String, overdue: Boolean, count: Int, mp: String = "", loadColor: androidx.compose.ui.graphics.Color? = null) {
    val ls = androidx.compose.ui.unit.TextUnit(0.8f, androidx.compose.ui.unit.TextUnitType.Sp)
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(top = 12.dp, bottom = 5.dp, start = 18.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title.uppercase(), style = MaterialTheme.typography.labelLarge.copy(letterSpacing = ls, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
            if (loadColor != null) { LoadDot(loadColor); Spacer(Modifier.width(6.dp)) }
            if (count > 0 || mp.isNotBlank()) {
                Text(("$count$mp").uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = ls), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

object SyncAgo {
    /** "przed chwilą" (<1 min), "5 min temu", "2 godz. temu", "3 dni temu". */
    fun label(ms: Long): String {
        val min = (ms / 60_000).coerceAtLeast(0)
        return when {
            min < 1 -> "przed chwilą"
            min < 60 -> "$min min temu"
            min < 24 * 60 -> "${min / 60} godz. temu"
            else -> (min / (24 * 60)).let { d -> if (d == 1L) "1 dzień temu" else "$d dni temu" }
        }
    }
}

/** Sposób oznaczania jako zrealizowane: "both", "circle", "swipe" (Ustawienia → Lista). */
val LocalDoneMode = androidx.compose.runtime.staticCompositionLocalOf { "both" }

/** Wibracje włączone (Ustawienia → Lista → Wibracje). */
val LocalHaptics = androidx.compose.runtime.staticCompositionLocalOf { true }

/** Krótka wibracja (potwierdzenie) – przy zrealizowaniu; [undo] = inna (odrzucenie) przy „Cofnij”. */
@Composable
fun rememberBuzz(undo: Boolean = false): () -> Unit {
    val view = androidx.compose.ui.platform.LocalView.current
    val on = LocalHaptics.current
    return remember(view, on, undo) {
        {
            if (on) {
                val c = if (android.os.Build.VERSION.SDK_INT >= 30)
                    (if (undo) android.view.HapticFeedbackConstants.REJECT else android.view.HapticFeedbackConstants.CONFIRM)
                else android.view.HapticFeedbackConstants.LONG_PRESS
                view.performHapticFeedback(c)
            }
        }
    }
}

/** Mały przycisk „skocz na koniec / na początek listy”. */
@Composable
internal fun JumpFab(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val p = LocalAppPalette.current
    androidx.compose.material3.SmallFloatingActionButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = pc(p.accentText),
        modifier = Modifier.semantics { contentDescription = label },
    ) { Icon(icon, null, Modifier.size(24.dp)) }
}

/** Co wiemy o numerze: zamówienia (otwarte i zrealizowane) albo propozycja nowego zamówienia. */
@Composable
internal fun PhoneLookupDialog(
    number: String, listOrders: List<Order>, lookup: (suspend (String) -> List<Order>)?,
    onOpen: (Order) -> Unit, onNew: () -> Unit, onCall: (String) -> Unit, onDismiss: () -> Unit,
) {
    var found by remember(number) { mutableStateOf<List<Order>?>(null) }
    LaunchedEffect(number) {
        found = lookup?.invoke(number) ?: listOrders.filter { number in pl.motak.zamowienia.data.PhoneUtils.fromColumn(it.phones) }
    }
    val res = found
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(androidx.compose.material.icons.Icons.Default.Phone, null) },
        title = { Text(pl.motak.zamowienia.data.PhoneUtils.pretty(number)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    res == null -> Text("Szukam…")
                    res.isEmpty() -> Text("Brak zamówienia dla tego numeru. Możesz dodać nowe zamówienie z wpisanym numerem.")
                    else -> {
                        val open = res.count { !it.isCompleted }
                        Text(if (open > 0) "Otwarte zamówienia: $open" else "Brak otwartych zamówień (są zrealizowane: ${res.size})", fontWeight = FontWeight.Medium)
                        res.sortedBy { it.isCompleted }.take(6).forEach { o ->
                            Text(
                                (if (o.isCompleted) "✓ " else "● ") + o.title.ifBlank { "(bez tytułu)" } +
                                    (pl.motak.zamowienia.data.NotesFields.address(o.notes)?.let { " • $it" } ?: ""),
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onOpen(o) }.padding(vertical = 6.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (o.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                androidx.compose.material3.TextButton(onClick = { onCall(number) }) { Text("Zadzwoń") }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onNew) { Text(if (res.isNullOrEmpty()) "Dodaj zamówienie" else "Nowe zamówienie") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Zamknij") } },
    )
}


/** Odległość od bazy pod gwiazdką: „30 km” (z ukrytej linii „Km:”; dla starych zamówień liczona w tle – z cache, z ograniczeniem zapytań). */
@Composable
fun KmLabel(o: Order, lift: androidx.compose.ui.unit.Dp = 8.dp) {
    val ctx = LocalContext.current
    if (!remember { pl.motak.zamowienia.data.Prefs(ctx).showKm }) return
    var km by remember(o.localId, o.notes) { mutableStateOf(pl.motak.zamowienia.data.NotesFields.km(o.notes)) }
    val address = pl.motak.zamowienia.data.NotesFields.address(o.notes)
    if (km == null && !o.isCompleted && address != null) {
        LaunchedEffect(o.localId, address) {
            val svc = pl.motak.zamowienia.data.DistanceFactory.create(ctx)
            val r = svc.cached(address) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { svc.lookup(address) }
            r?.let { km = pl.motak.zamowienia.data.Dojazd.kmInt(it.km) }
        }
    }
    km?.let { Text(pl.motak.zamowienia.data.Dojazd.tileText(it), modifier = Modifier.offset(y = -lift), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
}


/** Wynik przeliczenia strony listy: grupy dni + obciążenie mp na dzień + tekst nagłówka (liczone raz, poza wątkiem UI). */
@androidx.compose.runtime.Immutable
data class PageHeader(val suffix: String, val dayMp: Double)

@androidx.compose.runtime.Immutable
data class PageModel(
    val groups: List<pl.motak.zamowienia.data.OrderGroup>,
    val dayLoad: Map<LocalDate, Double>,
    val headers: Map<String, PageHeader> = emptyMap(),
) {
    companion object {
        fun build(orders: List<Order>, limit: Double, today: LocalDate = LocalDate.now()): PageModel {
            val groups = OrderGroups.group(orders, today)
            val dayLoad = pl.motak.zamowienia.data.Capacity.loadByDay(orders)
            val headers = groups.associate { g ->
                val dated = !g.overdue && (g.key == "today" || g.key == "tomorrow" || g.key.startsWith("d"))
                val dayDate = when {
                    !dated -> null
                    g.key == "today" -> today
                    g.key == "tomorrow" -> today.plusDays(1)
                    else -> runCatching { LocalDate.parse(g.key.drop(1)) }.getOrNull()
                }
                val dayMp = dayDate?.let { dayLoad[it] } ?: 0.0
                val suffix = if (dated && dayMp > 0) {
                    " • ${pl.motak.zamowienia.data.Stats.fmtNum(dayMp)} / ${pl.motak.zamowienia.data.Stats.fmtNum(limit)} mp" +
                        pl.motak.zamowienia.data.Stats.qtySum(g.orders).let { q ->
                            listOfNotNull(q.pal.takeIf { it > 0 }?.let { " • ${pl.motak.zamowienia.data.Stats.fmtNum(it)} pal" }).joinToString("")
                        }
                } else pl.motak.zamowienia.data.Stats.mpSuffix(g.orders)
                g.key to PageHeader(suffix, if (dated && dayMp > 0) dayMp else 0.0)
            }
            return PageModel(groups, dayLoad, headers)
        }
    }
}

/** Dane kafelka wyliczone raz na zmianę zamówienia (nie przy każdej rekompozycji). */
@androidx.compose.runtime.Immutable
class TileInfo(
    val numbers: List<String>, val doc: pl.motak.zamowienia.data.DocInfo?, val address: String?, val vip: Boolean, val price: Double?, val delivery: Double?, val office: Boolean,
    val preview: String, val fullText: String, val completed: java.time.Instant?, val vipDesc: String? = null, val vipColor: pl.motak.zamowienia.data.VipColor = pl.motak.zamowienia.data.VipColor.ORANGE,
    val addresses: List<String> = emptyList(),
) {
    companion object {
        fun of(o: Order): TileInfo {
            val n = o.notes
            return TileInfo(
                pl.motak.zamowienia.data.PhoneUtils.fromColumn(o.phones),
                pl.motak.zamowienia.data.NotesFields.doc(n),
                pl.motak.zamowienia.data.NotesFields.address(n),
                pl.motak.zamowienia.data.NotesFields.isVip(n),
                pl.motak.zamowienia.data.NotesFields.price(n),
                pl.motak.zamowienia.data.NotesFields.delivery(n),
                pl.motak.zamowienia.data.NotesFields.isOffice(n),
                Format.notesPreview(n),
                pl.motak.zamowienia.data.NotesFields.fullText(n),
                if (o.isCompleted) (pl.motak.zamowienia.data.NotesFields.completed(n)
                    ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }) else null,
                pl.motak.zamowienia.data.NotesFields.vipDesc(n),
                pl.motak.zamowienia.data.NotesFields.vipColor(n),
                pl.motak.zamowienia.data.NotesFields.addresses(n),
            )
        }
    }
}

/** v1.65: „ (zaległe 3 dni)” / „ (zaległe 1 dzień)” dla terminu w przeszłości. */
internal fun overdueSuffix(due: LocalDate): String {
    val n = java.time.temporal.ChronoUnit.DAYS.between(due, LocalDate.now()).toInt()
    return if (n <= 0) "" else " (zaległe $n ${if (n == 1) "dzień" else "dni"})"
}
