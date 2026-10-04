package pl.motak.zamowienia.ui

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Zamówienia") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White,
                ),
                actions = {
                    if (syncing) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                    else IconButton(onClick = { vm.syncNow() }) { Icon(Icons.Default.Refresh, "Synchronizuj") }
                    IconButton(onClick = { vm.screen.value = Screen.Settings }) { Icon(Icons.Default.Settings, "Ustawienia") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { vm.screen.value = Screen.Edit(null) }) { Icon(Icons.Default.Add, "Dodaj") }
        },
        snackbarHost = { SnackbarHost(snack) },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (!p.signedIn) {
                Card(
                    Modifier.fillMaxWidth().padding(12.dp).clickable { vm.screen.value = Screen.Settings },
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))
                ) {
                    Text("Nie zalogowano do Google. Dotknij, aby przejść do Ustawień i połączyć Google Tasks.",
                        Modifier.padding(12.dp))
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { vm.query.value = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                placeholder = { Text("Szukaj: tytuł, notatka, telefon") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Default.Clear, "Wyczyść") }
                },
                singleLine = true,
            )
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = showDone, onClick = { vm.showCompleted.value = !showDone }, label = { Text("Pokaż zrealizowane") })
                Spacer(Modifier.width(12.dp))
                val last = if (p.lastSync == 0L) "nigdy" else DateUtils.getRelativeTimeSpanString(p.lastSync).toString()
                Text("Synchronizacja: $last", style = MaterialTheme.typography.bodySmall)
            }
            p.lastError?.let {
                Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp))
            }
            if (orders.isEmpty()) {
                Text(if (query.isBlank()) "Brak zamówień" else "Nic nie znaleziono",
                    Modifier.padding(24.dp), color = Color.Gray)
            }
            LazyColumn(
                contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(orders, key = { it.localId }) { o ->
                    OrderRow(o, listName = if (p.selectedLists.size > 1) p.listNames[o.listId] else null,
                        onClick = { vm.screen.value = Screen.Edit(o.localId) },
                        onToggle = { vm.toggleDone(o) })
                }
            }
        }
    }
}

@Composable
private fun OrderRow(o: Order, listName: String?, onClick: () -> Unit, onToggle: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = if (o.isCompleted) Color(0xFFEEEEEE) else Color(0xFFFFF8E1))
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.Top) {
            Checkbox(checked = o.isCompleted, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f).padding(top = 10.dp)) {
                Text(o.title.ifBlank { "(bez tytułu)" }, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (o.isCompleted) Color.Gray else Color.Unspecified)
                val meta = buildList {
                    Format.due(o.due)?.let { add("termin: $it") }
                    add(Format.status(o))
                    listName?.let { add(it) }
                    if (o.dirty) add("niezsynchronizowane")
                }.joinToString(" • ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                if (o.notes.isNotBlank()) {
                    Text(o.notes, maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun SmallTextButton(text: String, onClick: () -> Unit) = TextButton(onClick = onClick) { Text(text) }
