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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.draggable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.filled.DateRange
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
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message(null) } }
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }

    androidx.compose.runtime.CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }, LocalOnPayLater provides { o -> vm.togglePayLater(o) }) {
    OrderListContent(
        orders = orders, query = query, showDone = showDone, syncing = syncing, prefs = p, snack = snack,
        onQuery = { vm.query.value = it },
        onToggleShowDone = { vm.openDone(vm.prefs.lastList) },
        onUnpaid = { vm.screen.value = Screen.Unpaid },
        onUndo = { vm.undo(it) },
        hasDone = hasDone,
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
    onUndo: (Order) -> Unit = {},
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
    // obliczenia list zapamiętane – nie powtarzane przy każdej rekompozycji
    val pageSplit = remember(orders, pages) { List(pageCount) { ordersOf(it) } }
    val doneSplit = remember(doneOrders, pages) { List(pageCount) { doneOfPage(it) } }
    val tabInfo = remember(pageSplit) {
        pageSplit.map { l -> l.filter { !it.isCompleted }.let { o -> o.size to pl.motak.zamowienia.data.Stats.mpSuffix(o) } }
    }
    val (open, openMp) = tabInfo.getOrElse(pager.currentPage.coerceIn(0, pageCount - 1)) { 0 to "" }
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
                                // jeden wskaźnik synchronizacji pod nazwą listy (dotknięcie = synchronizuj teraz)
                                SyncIndicator(prefs, syncing, onSync)
                                Text(
                                    "$open do realizacji$openMp",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        if (scroll.state.collapsedFraction >= 0.5f) {
                            if (syncing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else if (prefs.lastError != null) IconButton(onClick = onSync) { Icon(Icons.Default.Warning, "Błąd synchronizacji", tint = MaterialTheme.colorScheme.error) }
                        }
                        IconButton(onClick = onStats) { Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_stats), "Statystyki") }
                        IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Ustawienia") }
                    },
                    expandedHeight = 140.dp,
                    scrollBehavior = scroll,
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surface,
                        actionIconContentColor = MaterialTheme.colorScheme.secondary,
                    ),
                )
                if (pages.size > 1) {
                    androidx.compose.material3.PrimaryScrollableTabRow(
                        selectedTabIndex = pager.currentPage,
                        edgePadding = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.primary,
                        divider = { androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) },
                    ) {
                        pages.forEachIndexed { i, (_, name) ->
                            val (openN, openMpI) = tabInfo.getOrElse(i) { 0 to "" }
                            // mp w zakładce tylko gdy jest miejsce (do 3 list), inaczej sama liczba
                            val n = "$openN" + if (pages.size <= 3) openMpI else ""
                            androidx.compose.material3.Tab(
                                selected = pager.currentPage == i,
                                onClick = { scope.launch { pager.animateScrollToPage(i) } },
                                selectedContentColor = MaterialTheme.colorScheme.primary,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = {
                                    Row(verticalAlignment = Alignment.Bottom) {
                                        Text(name, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                                        Spacer(Modifier.width(5.dp))
                                        Text(n, maxLines = 1, style = MaterialTheme.typography.labelMedium,
                                            color = androidx.compose.ui.graphics.Color.Unspecified.takeIf { pager.currentPage == i } ?: MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                            )
                        }
                    }
                }
                TextField(
                    value = query,
                    onValueChange = onQuery,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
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
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.TextButton(onClick = onToggleShowDone) { Text("Zrealizowane ›") }
                    androidx.compose.material3.TextButton(onClick = onUnpaid) { Text("Niezapłacone ›") }
                }
            }
        },
        floatingActionButton = {
            val pal = LocalAppPalette.current
            androidx.compose.material3.FloatingActionButton(
                onClick = { onAdd(currentId) },
                shape = RoundedCornerShape(16.dp),
                containerColor = if (pal.fabFilled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = if (pal.fabFilled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            ) { Icon(Icons.Default.Add, "Nowe zamówienie", Modifier.size(28.dp)) }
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
                val groups = remember(pageOrders) { OrderGroups.group(pageOrders) }
                val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = listPadding(104.dp),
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
                    groups.forEach { g ->
                      stickyHeader(key = "h_${g.key}") { GroupHeader(g.title, g.overdue, g.orders.size, pl.motak.zamowienia.data.Stats.mpSuffix(g.orders)) }
                      itemsIndexed(g.orders, key = { _, it -> it.localId }) { i, o ->
                        SwipeableOrderCard(
                            o,
                            first = i == 0, last = i == g.orders.lastIndex,
                            listName = null,
                            onClick = { onOpen(o) },
                            onToggle = {
                                onToggleDone(o)
                                scope.launch { showUndo(snack, (if (o.isCompleted) "Przywrócono: " else "Zrealizowano: ") + o.title.ifBlank { "zamówienie" }) { onUndo(o) } }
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

/** Odstępy listy: płaskie wiersze od krawędzi do krawędzi, w stylu A4 grupy z marginesem. */
@Composable
internal fun listPadding(bottom: androidx.compose.ui.unit.Dp) =
    if (LocalAppPalette.current.grouped) PaddingValues(12.dp, 0.dp, 12.dp, bottom) else PaddingValues(0.dp, 0.dp, 0.dp, bottom)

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
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (LocalAppPalette.current.grouped) 0.dp else 16.dp, vertical = 8.dp)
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val offset = remember { androidx.compose.animation.core.Animatable(0f) }
    var width by remember { androidx.compose.runtime.mutableIntStateOf(1) }
    var armed by remember { mutableStateOf(false) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val threshold = width * SWIPE_THRESHOLD
    val c = LocalStatusColors.current
    val shape = rowShape(first, last)
    Box(modifier.clip(shape).onSizeChanged { width = it.width.coerceAtLeast(1) }) {
        val v = offset.value
        if (v != 0f) {
            val progress = (kotlin.math.abs(v) / threshold).coerceIn(0f, 1f)
            val right = v > 0
            val bg = when {
                !armed -> MaterialTheme.colorScheme.surfaceContainer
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
                .offset { androidx.compose.ui.unit.IntOffset(offset.value.roundToInt(), 0) }
                .draggable(
                    orientation = androidx.compose.foundation.gestures.Orientation.Horizontal,
                    state = androidx.compose.foundation.gestures.rememberDraggableState { d ->
                        val nv = (offset.value + d).coerceIn(-width.toFloat(), width.toFloat())
                        scope.launch { offset.snapTo(nv) }
                        val nowArmed = kotlin.math.abs(nv) >= threshold
                        if (nowArmed != armed) {
                            armed = nowArmed
                            if (nowArmed) haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        }
                    },
                    onDragStopped = { _ -> // prędkość celowo pomijana
                        val end = offset.value
                        armed = false
                        when {
                            end >= threshold -> onToggle()
                            end <= -threshold -> onClick() // w lewo = edycja
                        }
                        offset.animateTo(0f, androidx.compose.animation.core.spring(stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow))
                    },
                ),
        ) {
            OrderCard(o, listName, onClick, onToggle, onCall, onCancel, onDelete, onStar, startExpanded, last = last)
        }
    }
}

/** Próg przesunięcia karty (część szerokości). */
const val SWIPE_THRESHOLD = 0.6f

/** Snackbar "Cofnij" przez ok. 5 s po oznaczeniu jako zrealizowane. */
suspend fun showUndo(snack: SnackbarHostState, text: String, onUndo: () -> Unit) {
    snack.currentSnackbarData?.dismiss()
    val r = kotlinx.coroutines.withTimeoutOrNull(5_000) {
        snack.showSnackbar(text, actionLabel = "Cofnij", duration = androidx.compose.material3.SnackbarDuration.Indefinite)
    }
    if (r == null) snack.currentSnackbarData?.dismiss()
    if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) onUndo()
}

/** Kształt wiersza: płaski (A1–A3) albo część zaokrąglonej grupy (A4). */
@Composable
internal fun rowShape(first: Boolean, last: Boolean): androidx.compose.ui.graphics.Shape {
    if (!LocalAppPalette.current.grouped) return androidx.compose.ui.graphics.RectangleShape
    val r = 16.dp
    return RoundedCornerShape(if (first) r else 0.dp, if (first) r else 0.dp, if (last) r else 0.dp, if (last) r else 0.dp)
}

/** Kółko jak w Google Tasks: puste = do realizacji, wypełnione ✓ = zrealizowane, ✕ = rezygnacja. Dotknięcie = przełącz. */
@Composable
internal fun CheckCircle(o: Order, onToggle: () -> Unit) {
    val big = LocalAppPalette.current.large || LocalTileSize.current == TileSize.LARGE
    val d = if (big) 24.dp else 20.dp
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .clickable(onClickLabel = if (o.isCompleted) "Przywróć" else "Oznacz jako zrealizowane", onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        when {
            o.isCancelled -> Box(Modifier.size(d).border(2.dp, MaterialTheme.colorScheme.error, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, null, Modifier.size(d * 0.7f), tint = MaterialTheme.colorScheme.error)
            }
            o.isCompleted -> Box(Modifier.size(d).background(primary, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Check, null, Modifier.size(d * 0.75f), tint = MaterialTheme.colorScheme.onPrimary)
            }
            else -> Box(Modifier.size(d).border(2.dp, MaterialTheme.colorScheme.onSurfaceVariant, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderCard(o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit, onCancel: (Boolean) -> Unit = {}, onDelete: () -> Unit = {}, onStar: () -> Unit = {}, startExpanded: Boolean = false, last: Boolean = true) {
    // dotknięcie wiersza = rozwiń / zwiń (edycja: przesunięcie w lewo albo menu ⋮); kółko = zrealizowane
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(o.localId) { mutableStateOf(startExpanded) }
    val toggleExpand = { expanded = !expanded }
    val due = Format.dueDate(o.due)
    val overdue = due != null && !o.isCompleted && due.isBefore(LocalDate.now())
    val pal = LocalAppPalette.current
    val ts = LocalTileSize.current
    val big = pal.large
    val rowBg = if (pal.grouped) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background
    Column(Modifier.fillMaxWidth().background(rowBg).clickable(onClick = toggleExpand)) {
        val vpad = when (ts) { TileSize.COMPACT -> 0.dp; TileSize.NORMAL -> 4.dp; TileSize.LARGE -> 10.dp } + if (big) 4.dp else 0.dp
        Row(Modifier.animateContentSize().padding(start = 2.dp, top = vpad, bottom = vpad), verticalAlignment = Alignment.Top) {
            CheckCircle(o, onToggle)
            Column(Modifier.weight(1f).padding(top = 12.dp, bottom = if (ts == TileSize.COMPACT) 8.dp else 10.dp)) {
                Text(
                    o.title.ifBlank { "(bez tytułu)" },
                    style = when {
                        ts == TileSize.LARGE -> MaterialTheme.typography.titleLarge
                        ts == TileSize.COMPACT && !big -> MaterialTheme.typography.bodyLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(15f, androidx.compose.ui.unit.TextUnitType.Sp))
                        big -> MaterialTheme.typography.bodyLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp))
                        else -> MaterialTheme.typography.bodyLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(16.5f, androidx.compose.ui.unit.TextUnitType.Sp))
                    },
                    color = if (o.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (o.isCompleted) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                )
                // rozwinięty: cała treść uwag (także linia, z której zgadnięto adres), bez skracania
                val preview = if (expanded) pl.motak.zamowienia.data.NotesFields.fullText(o.notes) else Format.notesPreview(o.notes)
                if (preview.isNotBlank() && (ts != TileSize.COMPACT || expanded)) {
                    Text(
                        preview, maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = if (expanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                        style = if (ts == TileSize.LARGE || big) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                val phone = o.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }
                val address = pl.motak.zamowienia.data.NotesFields.address(o.notes)
                if (phone != null || address != null) {
                    ContactRow(phone, address, Modifier.padding(top = if (ts == TileSize.COMPACT) 2.dp else 4.dp))
                }
                // plakietki: bez "Do realizacji" (oczywiste)
                val payLater = o.isPayLater && !o.isCancelled
                val doneAt = if (o.isCompleted) (pl.motak.zamowienia.data.NotesFields.completed(o.notes)
                    ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }) else null
                if (payLater || o.isCancelled || o.dirty || overdue || doneAt != null || listName != null) {
                    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (overdue) OutlineChip(Format.due(o.due)!!, MaterialTheme.colorScheme.error, icon = Icons.Default.DateRange)
                        if (o.isCancelled) StatusBadge(true, cancelled = true)
                        else doneAt?.let { OutlineChip("✓ " + pl.motak.zamowienia.data.NotesFields.formatStamp(it), MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.outlineVariant) }
                        if (payLater) PayLaterBadge()
                        if (o.dirty) OutlineChip("niezsynchronizowane", MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.outlineVariant, icon = Icons.Default.Refresh)
                        listName?.let { OutlineChip(it, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.outlineVariant) }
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
                        DetailLine("Termin", Format.due(o.due) ?: "brak")
                        doneAt?.let { DetailLine(if (o.isCancelled) "Rezygnacja" else "Zrealizowano", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                        if (o.isPayLater) DetailLine("Płatność", "zapłaci później")
                        else pl.motak.zamowienia.data.NotesFields.paidAt(o.notes)?.let { DetailLine("Zapłacono", pl.motak.zamowienia.data.NotesFields.formatStamp(it)) }
                    }
                }
            }
            StarButton(o.starred, onStar)
            OrderMenu(o, onClick, onToggle, onCancel, onDelete, onStar)
        }
        if (!pal.grouped || !last) androidx.compose.material3.HorizontalDivider(
            Modifier.padding(start = if (pal.grouped) 50.dp else 0.dp), color = pc(pal.line2))
    }
}

@Composable
private fun OrderMenu(o: Order, onClick: () -> Unit, onToggle: () -> Unit, onCancel: (Boolean) -> Unit, onDelete: () -> Unit, onStar: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Icon(Icons.Default.MoreVert, "Więcej", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Edytuj") }, leadingIcon = { Icon(Icons.Default.Edit, null) },
                onClick = { menu = false; onClick() })
            val onHistory = LocalOnHistory.current
            if (onHistory != null && o.phones.isNotBlank()) androidx.compose.material3.DropdownMenuItem(
                text = { Text("Historia klienta") }, leadingIcon = { Icon(Icons.Default.AccountCircle, null) },
                onClick = { menu = false; onHistory(o) })
            val onPay = LocalOnPayLater.current
            if (onPay != null && !o.isCancelled) androidx.compose.material3.DropdownMenuItem(
                text = { Text(if (o.isPayLater) "Zapłacono" else "Zapłaci później") },
                leadingIcon = { Icon(if (o.isPayLater) Icons.Default.Check else Icons.Default.DateRange, null) },
                onClick = { menu = false; onPay(o) })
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
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Usuń", color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menu = false; onDelete() })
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

/** Link "Zrealizowane ›" na końcu listy – otwiera osobny ekran. */
@Composable
private fun DoneRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 88.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Zrealizowane ›", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** Nagłówek grupy dnia (przyklejony u góry przy przewijaniu): nazwa po lewej, liczba • mp po prawej. */
@Composable
internal fun GroupHeader(title: String, overdue: Boolean, count: Int, mp: String = "") {
    val pal = LocalAppPalette.current
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(top = if (pal.large) 20.dp else 16.dp, bottom = 6.dp, start = if (pal.grouped) 12.dp else 16.dp, end = if (pal.grouped) 12.dp else 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title, style = if (pal.large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                modifier = Modifier.weight(1f),
            )
            Text("$count$mp", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
