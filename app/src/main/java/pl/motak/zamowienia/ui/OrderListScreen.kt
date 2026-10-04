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
import androidx.compose.material3.IconToggleButton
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
) {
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
    modifier: Modifier = Modifier,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == SwipeToDismissBoxValue.StartToEnd) onToggle()
            false // karta wraca na miejsce, zmienia się tylko status
        },
        positionalThreshold = { it * 0.35f },
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromEndToStart = false,
        modifier = modifier,
        backgroundContent = {
            val c = LocalStatusColors.current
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
        OrderCard(o, listName, onClick, onToggle, onCall)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrderCard(o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit, onCall: (String) -> Unit) {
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
                        StatusBadge(o.isCompleted)
                        if (o.dirty) Text("• oczekuje na sync", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary)
                    }
                }
                IconToggleButton(checked = o.isCompleted, onCheckedChange = { onToggle() }) {
                    val c = LocalStatusColors.current
                    val bg by animateColorAsState(if (o.isCompleted) c.doneFg else androidx.compose.ui.graphics.Color.Transparent, label = "chk")
                    Box(
                        Modifier.size(32.dp).background(bg, RoundedCornerShape(50))
                            .border(2.dp, if (o.isCompleted) bg else MaterialTheme.colorScheme.outline, RoundedCornerShape(50)),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.animation.AnimatedVisibility(visible = o.isCompleted, enter = androidx.compose.animation.scaleIn(), exit = androidx.compose.animation.scaleOut()) {
                            Icon(Icons.Default.Check, "Zrealizowane", tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(20.dp))
                        }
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
            if (due != null || listName != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (due != null) DueChip(Format.due(o.due)!!, overdue, onClick)
                    listName?.let {
                        androidx.compose.material3.SuggestionChip(onClick = onClick, label = { Text(it) })
                    }
                }
            }
        }
    }
}
