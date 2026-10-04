package pl.motak.zamowienia.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.isCancelled
import java.time.LocalDate

@Composable
fun OrderListScreen(vm: MainViewModel) {
    val orders by vm.orders.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val showDone = false
    val doneOrders by vm.doneOrders.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message(null) } }
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }

    androidx.compose.runtime.CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }) {
    OrderListContent(
        orders = orders, query = query, showDone = showDone, syncing = syncing, prefs = p, snack = snack,
        onQuery = { vm.query.value = it },
        onToggleShowDone = { vm.screen.value = Screen.Done(vm.prefs.lastList) },
        doneOrders = doneOrders,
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
    androidx.compose.runtime.CompositionLocalProvider(LocalTileSize provides TileSize.of(prefs.tileSize)) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val openOrders = ordersOf(pager.currentPage.coerceIn(0, pageCount - 1)).filter { !it.isCompleted }
    val open = openOrders.size
    val openMp = pl.motak.zamowienia.data.Stats.mpSuffix(openOrders)
    val title = pages.getOrNull(pager.currentPage)?.second ?: "DrewList"
    val swipeThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            Column(
                Modifier.background(MaterialTheme.colorScheme.surface)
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
                LargeTopAppBar(
                    title = {
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (scroll.state.collapsedFraction < 0.5f) {
                                Text(
                                    "$open do realizacji$openMp",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (syncing) CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), strokeWidth = 2.dp)
                        else IconButton(onClick = onSync) { Icon(Icons.Default.Refresh, "Synchronizuj") }
                        IconButton(onClick = onStats) { Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_stats), "Statystyki") }
                        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Ustawienia") }
                    },
                    scrollBehavior = scroll,
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = { Text("Szukaj: tytuł, notatka, telefon") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Clear, "Wyczyść") }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val doneHere = doneOfPage(pager.currentPage).size
                    androidx.compose.material3.AssistChip(
                        onClick = onToggleShowDone,
                        label = { Text("Zrealizowane ($doneHere) ›") },
                        leadingIcon = { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) },
                    )
                    SyncStatusChip(prefs, syncing, onSync)
                }
                if (pages.size > 1) {
                    androidx.compose.material3.PrimaryScrollableTabRow(
                        selectedTabIndex = pager.currentPage,
                        edgePadding = 12.dp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        divider = {},
                    ) {
                        pages.forEachIndexed { i, (_, name) ->
                            val openI = ordersOf(i).filter { !it.isCompleted }
                            // mp w zakładce tylko gdy jest miejsce (do 3 list), inaczej sama liczba
                            val n = "${openI.size}" + if (pages.size <= 3) pl.motak.zamowienia.data.Stats.mpSuffix(openI) else ""
                            androidx.compose.material3.Tab(
                                selected = pager.currentPage == i,
                                onClick = { scope.launch { pager.animateScrollToPage(i) } },
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(name, maxLines = 1)
                                        Spacer(Modifier.width(6.dp))
                                        androidx.compose.material3.Badge(
                                            containerColor = if (pager.currentPage == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                            contentColor = if (pager.currentPage == i) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        ) { Text("$n") }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onAdd(currentId) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Nowe zamówienie") },
                expanded = scroll.state.collapsedFraction < 0.5f,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            )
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
                val pageOrders = ordersOf(page)
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 104.dp),
                    verticalArrangement = Arrangement.spacedBy(if (LocalTileSize.current == TileSize.COMPACT) 8.dp else 12.dp)
                ) {
                    if (!prefs.signedIn) {
                        item(key = "signin") { SignInBanner(onSettings) }
                    }
                    if (pageOrders.isEmpty()) {
                        item(key = "empty") {
                            if (query.isBlank()) EmptyState("Brak zamówień", "Dodaj pierwsze zamówienie przyciskiem poniżej\nalbo pociągnij w dół, aby zsynchronizować.")
                            else EmptyState("Nic nie znaleziono", "Brak zamówień pasujących do „$query”.")
                        }
                    }
                    OrderGroups.group(pageOrders).forEach { g ->
                      stickyHeader(key = "h_${g.key}") { GroupHeader(g.title, g.overdue, g.orders.size, pl.motak.zamowienia.data.Stats.mpSuffix(g.orders)) }
                      items(g.orders, key = { it.localId }) { o ->
                        SwipeableOrderCard(
                            o,
                            listName = null,
                            onClick = { onOpen(o) },
                            onToggle = { onToggleDone(o) },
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
                    val doneN = doneOfPage(page).size
                    if (query.isBlank() && doneN > 0) {
                        item(key = "done_row") { DoneRow(doneN, pl.motak.zamowienia.data.Stats.mpSuffix(doneOfPage(page)), onToggleShowDone) }
                    }
                }
            }
        }
    }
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
        modifier = Modifier.fillMaxWidth()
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
    o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit,
    onCancel: (Boolean) -> Unit, onDelete: () -> Unit = {}, onStar: () -> Unit = {}, startExpanded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == SwipeToDismissBoxValue.StartToEnd) onToggle()
            if (v == SwipeToDismissBoxValue.EndToStart) onClick() // w lewo = edycja
            false // karta wraca na miejsce, zmienia się tylko status
        },
        positionalThreshold = { it * 0.35f },
    )
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        backgroundContent = {
            val c = LocalStatusColors.current
            if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                val bgL by animateColorAsState(
                    if (state.targetValue == SwipeToDismissBoxValue.EndToStart) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer, label = "swipeBgL"
                )
                Box(
                    Modifier.fillMaxSize().background(bgL, MaterialTheme.shapes.large).padding(horizontal = 24.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Edytuj", style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
                return@SwipeToDismissBox
            }
            val bg by animateColorAsState(
                if (state.targetValue == SwipeToDismissBoxValue.StartToEnd) (if (o.isCompleted) c.openBg else c.doneBg)
                else MaterialTheme.colorScheme.surfaceContainer, label = "swipeBg"
            )
            Box(
                Modifier.fillMaxSize().background(bg, MaterialTheme.shapes.large).padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (o.isCompleted) Icons.Default.Refresh else Icons.Default.Check, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (o.isCompleted) "Przywróć" else "Zrealizowane", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    ) {
        OrderCard(o, listName, onClick, onToggle, onCall, onCancel, onDelete, onStar, startExpanded)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderCard(o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit, onCancel: (Boolean) -> Unit = {}, onDelete: () -> Unit = {}, onStar: () -> Unit = {}, startExpanded: Boolean = false) {
    // dotknięcie karty = rozwiń / zwiń (edycja: przesunięcie w lewo albo menu ⋮)
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(o.localId) { mutableStateOf(startExpanded) }
    val toggleExpand = { expanded = !expanded }
    val due = Format.dueDate(o.due)
    val overdue = due != null && !o.isCompleted && due.isBefore(LocalDate.now())
    ElevatedCard(
        onClick = toggleExpand,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (o.isCompleted) MaterialTheme.colorScheme.surfaceContainer
            else MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (o.isCompleted) 0.dp else 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        val ts = LocalTileSize.current
        val vpad = when (ts) { TileSize.COMPACT -> 6.dp; TileSize.NORMAL -> 12.dp; TileSize.LARGE -> 16.dp }
        Column(Modifier.animateContentSize().padding(start = if (ts == TileSize.COMPACT) 12.dp else 16.dp, end = 8.dp, top = vpad, bottom = vpad)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        o.title.ifBlank { "(bez tytułu)" },
                        style = when (ts) {
                            TileSize.COMPACT -> MaterialTheme.typography.titleMedium
                            TileSize.NORMAL -> MaterialTheme.typography.titleLarge
                            TileSize.LARGE -> MaterialTheme.typography.headlineSmall
                        },
                        color = if (o.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.size(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge(o.isCompleted, cancelled = o.isCancelled)
                        if (o.dirty) Text("• oczekuje na sync", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary)
                    }
                }
                StarButton(o.starred, onStar)
                var menu by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, "Więcej", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Edytuj") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { menu = false; onClick() })
                        val onHistory = LocalOnHistory.current
                        if (onHistory != null && o.phones.isNotBlank()) androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Historia klienta") }, leadingIcon = { Icon(Icons.Default.AccountCircle, null) },
                            onClick = { menu = false; onHistory(o) })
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
                        androidx.compose.material3.HorizontalDivider()
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("Usuń", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { menu = false; onDelete() })
                    }
                }
            }
            // rozwinięta: cała treść uwag (także linia, z której zgadnięto adres), bez skracania
            val preview = if (expanded) pl.motak.zamowienia.data.NotesFields.fullText(o.notes) else Format.notesPreview(o.notes)
            if (preview.isNotBlank() && (ts != TileSize.COMPACT || expanded)) {
                Spacer(Modifier.size(8.dp))
                Text(
                    preview, maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                    style = if (ts == TileSize.LARGE) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            val phone = o.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }
            val address = pl.motak.zamowienia.data.NotesFields.address(o.notes)
            if (phone != null || address != null) {
                Spacer(Modifier.size(if (ts == TileSize.COMPACT) 6.dp else 10.dp))
                ContactRow(phone, address, Modifier.padding(end = 8.dp))
            }
            val doneAt = if (o.isCompleted) (pl.motak.zamowienia.data.NotesFields.completed(o.notes)
                ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }) else null
            if (due != null || listName != null || doneAt != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                    if (due != null) {
                        if (ts == TileSize.COMPACT) Text(
                            "Termin: " + Format.due(o.due)!!, style = MaterialTheme.typography.labelMedium,
                            color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically).padding(top = 6.dp),
                        ) else DueChip(Format.due(o.due)!!, overdue, toggleExpand)
                    }
                    doneAt?.let {
                        Text(
                            (if (o.isCancelled) "✕ " else "✓ ") + pl.motak.zamowienia.data.NotesFields.formatStamp(it),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically).padding(vertical = if (ts == TileSize.COMPACT) 6.dp else 12.dp),
                        )
                    }
                    listName?.let {
                        androidx.compose.material3.SuggestionChip(onClick = toggleExpand, label = { Text(it) })
                    }
                }
            }
            if (expanded) {
                // pełne szczegóły: adres w całości + daty
                val created = pl.motak.zamowienia.data.NotesFields.created(o.notes)
                    ?: o.createdAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }
                androidx.compose.material3.HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp, end = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant)
                Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    address?.let { DetailLine("Adres", it) } // pełny adres (przycisk adresu bywa skrócony)
                    phone?.let { DetailLine("Telefon", pl.motak.zamowienia.data.PhoneUtils.pretty(it)) }
                    created?.let { DetailLine("Dodano", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                    DetailLine("Termin", Format.due(o.due) ?: "brak")
                    doneAt?.let { DetailLine(if (o.isCancelled) "Rezygnacja" else "Zrealizowano", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                }
            }
        }
    }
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

/** Wiersz "Zrealizowane (N) ›" na końcu listy – otwiera osobny ekran. */
@Composable
private fun DoneRow(count: Int, mp: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Zrealizowane ($count)", style = MaterialTheme.typography.titleMedium)
                if (mp.isNotEmpty()) Text(mp.removePrefix(" • "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Nagłówek sekcji (przyklejony u góry przy przewijaniu). */
@Composable
internal fun GroupHeader(title: String, overdue: Boolean, count: Int, mp: String = "") {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(top = 10.dp, bottom = 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(8.dp))
            Text("$count$mp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
