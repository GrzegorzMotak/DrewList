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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.isCancelled
import java.time.LocalDate

@Composable
fun OrderListScreen(vm: MainViewModel) {
    val orders by vm.orders.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val showDone by vm.showCompleted.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message(null) } }
    val ctx = LocalContext.current

    OrderListContent(
        orders = orders, query = query, showDone = showDone, syncing = syncing, prefs = p, snack = snack,
        onQuery = { vm.query.value = it },
        onToggleShowDone = { vm.showCompleted.value = !showDone },
        onSync = { vm.syncNow() },
        onSettings = { vm.screen.value = Screen.Settings },
        onAdd = { vm.screen.value = Screen.Edit(null) },
        onOpen = { vm.screen.value = Screen.Edit(it.localId) },
        onToggleDone = { vm.toggleDone(it) },
        onCancel = { o, c -> vm.setCancelled(o, c) },
        onDelete = { vm.deleteFromList(it) },
        onStar = { vm.toggleStar(it) },
        onCall = { n -> pl.motak.zamowienia.call.Actions.dial(ctx, n) },
        onStats = { vm.screen.value = Screen.Stats },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderListContent(
    orders: List<Order>, query: String, showDone: Boolean, syncing: Boolean, prefs: PrefsState,
    snack: SnackbarHostState,
    onQuery: (String) -> Unit, onToggleShowDone: () -> Unit, onSync: () -> Unit, onSettings: () -> Unit,
    onAdd: () -> Unit, onOpen: (Order) -> Unit, onToggleDone: (Order) -> Unit, onCall: (String) -> Unit,
    onStats: () -> Unit = {},
    onCancel: (Order, Boolean) -> Unit = { _, _ -> },
    onDelete: (Order) -> Unit = {},
    onStar: (Order) -> Unit = {},
) {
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
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val open = orders.count { !it.isCompleted }
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                LargeTopAppBar(
                    title = {
                        Column {
                            Text("Zamówienia")
                            if (scroll.state.collapsedFraction < 0.5f) {
                                Text(
                                    "$open do realizacji",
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
                    FilterChip(
                        selected = showDone, onClick = onToggleShowDone,
                        label = { Text("Zrealizowane") },
                        leadingIcon = if (showDone) { { Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
                    )
                    SyncStatusChip(prefs, syncing, onSync)
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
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
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!prefs.signedIn) {
                    item(key = "signin") { SignInBanner(onSettings) }
                }
                if (orders.isEmpty()) {
                    item(key = "empty") {
                        if (query.isBlank()) EmptyState("Brak zamówień", "Dodaj pierwsze zamówienie przyciskiem poniżej\nalbo pociągnij w dół, aby zsynchronizować.")
                        else EmptyState("Nic nie znaleziono", "Brak zamówień pasujących do „$query”.")
                    }
                }
                items(orders, key = { it.localId }) { o ->
                    SwipeableOrderCard(
                        o,
                        listName = if (prefs.selectedLists.size > 1) prefs.listNames[o.listId] else null,
                        onClick = { onOpen(o) },
                        onToggle = { onToggleDone(o) },
                        onCall = onCall,
                        onCancel = { c -> if (c) cancelTarget = o else onCancel(o, false) },
                        onDelete = { deleteTarget = o },
                        onStar = { onStar(o) },
                        modifier = Modifier.animateItem(),
                    )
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
private fun SwipeableOrderCard(
    o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit,
    onCancel: (Boolean) -> Unit, onDelete: () -> Unit = {}, onStar: () -> Unit = {}, modifier: Modifier = Modifier,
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
        OrderCard(o, listName, onClick, onToggle, onCall, onCancel, onDelete, onStar)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderCard(o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit, onCancel: (Boolean) -> Unit = {}, onDelete: () -> Unit = {}, onStar: () -> Unit = {}) {
    val due = Format.dueDate(o.due)
    val overdue = due != null && !o.isCompleted && due.isBefore(LocalDate.now())
    ElevatedCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (o.isCompleted) MaterialTheme.colorScheme.surfaceContainer
            else MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (o.isCompleted) 0.dp else 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        o.title.ifBlank { "(bez tytułu)" },
                        style = MaterialTheme.typography.titleLarge,
                        color = if (o.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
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
            val preview = Format.notesPreview(o.notes)
            if (preview.isNotBlank()) {
                Spacer(Modifier.size(8.dp))
                Text(
                    preview, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
            val phone = o.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }
            val address = pl.motak.zamowienia.data.NotesFields.address(o.notes)
            if (phone != null || address != null) {
                Spacer(Modifier.size(10.dp))
                ContactRow(phone, address, Modifier.padding(end = 8.dp))
            }
            val doneAt = if (o.isCompleted) (pl.motak.zamowienia.data.NotesFields.completed(o.notes)
                ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }) else null
            if (due != null || listName != null || doneAt != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                    if (due != null) DueChip(Format.due(o.due)!!, overdue, onClick)
                    doneAt?.let {
                        Text(
                            (if (o.isCancelled) "✕ " else "✓ ") + pl.motak.zamowienia.data.NotesFields.formatStamp(it),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.CenterVertically).padding(vertical = 12.dp),
                        )
                    }
                    listName?.let {
                        androidx.compose.material3.SuggestionChip(onClick = onClick, label = { Text(it) })
                    }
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
