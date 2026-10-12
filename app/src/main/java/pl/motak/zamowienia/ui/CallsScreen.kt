package pl.motak.zamowienia.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.CallEntry
import pl.motak.zamowienia.data.CallRow
import pl.motak.zamowienia.data.CallsToday
import pl.motak.zamowienia.data.PhoneUtils
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** „Dzisiejsze połączenia”: dziennik połączeń + status zamówienia dla każdego numeru. */
@Composable
fun CallsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val all by vm.repo.observeAll().collectAsStateWithLifecycle(emptyList())
    var granted by remember { mutableStateOf(CallsToday.hasPermission(ctx)) }
    var day by remember { mutableStateOf(0) } // 0 = dziś, 1 = wczoraj
    var calls by remember { mutableStateOf<List<CallEntry>>(emptyList()) }
    val names = remember { mutableStateMapOf<String, String>() }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(granted, day) {
        calls = if (granted) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { 
            val sel = vm.prefs.simFilter
            val sims = pl.motak.zamowienia.call.SimSupport.lite(ctx)
            val unk = vm.prefs.simUnknownShow
            // filtr kart SIM: połączenia na niewybranej karcie nie są wyróżniane (nieznana karta – wg ustawienia)
            CallsToday.read(ctx, LocalDate.now().minusDays(day.toLong()))
                .filter { pl.motak.zamowienia.data.SimFilter.allowsAccount(sel, sims, it.accountId, unk) }
                .map { if (sims.size > 1) it.copy(sim = pl.motak.zamowienia.data.SimFilter.shortLabel(sims, it.accountId)) else it } } else emptyList()
    }
    val rows = remember(calls, all) { CallsToday.group(calls, all) }
    LaunchedEffect(rows) {
        rows.forEach { r -> if (r.name == null && names[r.number] == null) vm.contactName(r.number)?.let { names[r.number] = it } }
    }
    var lookup by remember { mutableStateOf<String?>(null) }
    lookup?.let { n ->
        PhoneLookupDialog(n, all.filter { !it.deleted }, null,
            onOpen = { lookup = null; vm.openEdit(it.localId, from = Screen.Calls) },
            onNew = { lookup = null; vm.screen.value = Screen.Edit(null, PhoneUtils.pretty(n), vm.prefs.lastList) },
            onCall = { pl.motak.zamowienia.call.Actions.dial(ctx, it) }, onDismiss = { lookup = null })
    }
    CallsContent(
        rows = rows, names = names, granted = granted, day = day, onDay = { day = it },
        onAsk = { perm.launch(Manifest.permission.READ_CALL_LOG) },
        onBack = { vm.screen.value = Screen.List },
        onOpenRow = { r ->
            if (r.openOrders.size == 1) vm.openEdit(r.openOrders[0].localId, from = Screen.Calls) else lookup = r.number
        },
        onAdd = { r -> vm.screen.value = Screen.Edit(null, PhoneUtils.pretty(r.number), vm.prefs.lastList) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallsContent(
    rows: List<CallRow>, names: Map<String, String>, granted: Boolean, day: Int, onDay: (Int) -> Unit,
    onAsk: () -> Unit, onBack: () -> Unit, onOpenRow: (CallRow) -> Unit, onAdd: (CallRow) -> Unit,
) {
    Scaffold(topBar = { GlassTopBar(if (day == 0) "Dzisiejsze połączenia" else "Wczorajsze połączenia", onBack, "Z dziennika połączeń telefonu") }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = day == 0, onClick = { onDay(0) }, label = { Text("Dziś") })
                FilterChip(selected = day == 1, onClick = { onDay(1) }, label = { Text("Wczoraj") })
            }
            when {
                !granted -> Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Aby pokazać połączenia, aplikacja potrzebuje zgody na odczyt dziennika połączeń.", style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = onAsk) { Text("Zezwól na dziennik połączeń") }
                }
                rows.isEmpty() -> Text("Brak połączeń.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge)
                else -> LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(rows, key = { it.number }) { r -> CallRowCard(r, r.name ?: names[r.number], onOpenRow, onAdd) }
                }
            }
        }
    }
}

@Composable
private fun CallRowCard(r: CallRow, name: String?, onOpen: (CallRow) -> Unit, onAdd: (CallRow) -> Unit) {
    val pal = LocalAppPalette.current
    val (glyph, gcol) = when (r.last.type) {
        CallEntry.Type.INCOMING -> "↙" to pc(pal.okFg)
        CallEntry.Type.OUTGOING -> "↗" to pc(pal.accentText)
        CallEntry.Type.MISSED -> "✕" to MaterialTheme.colorScheme.error
    }
    val time = java.time.Instant.ofEpochMilli(r.last.atMs).atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))
    GlassPanel(Modifier.fillMaxWidth().clickable(enabled = r.status != CallRow.Status.NONE) { onOpen(r) }) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(glyph, color = gcol, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(name ?: PhoneUtils.pretty(r.number), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    if (name != null) Text(PhoneUtils.pretty(r.number), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(time, style = MaterialTheme.typography.titleSmall)
                    r.last.sim?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (r.count > 1) Text("×${r.count}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val blE = rememberBlacklistEntry(listOf(r.number))
            if (blE != null) { BlacklistBanner(blE) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (r.status) {
                    CallRow.Status.OPEN -> {
                        TonalChip("Jest zamówienie" + if (r.openOrders.size > 1) " (${r.openOrders.size})" else "", pc(pal.okFg), pc(pal.okBg))
                        Spacer(Modifier.width(8.dp))
                        Text(r.openOrders.first().title.ifBlank { "(bez tytułu)" }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                    CallRow.Status.HISTORY -> TonalChip("Tylko historia", pc(pal.infoFg), pc(pal.infoBg))
                    CallRow.Status.NONE -> {
                        TonalChip("Brak zamówienia", MaterialTheme.colorScheme.onSurfaceVariant, pc(pal.glass))
                        Spacer(Modifier.weight(1f))
                        FilledTonalButton(onClick = { onAdd(r) }) { Text("Dodaj zamówienie") }
                    }
                }
            }
        }
    }
}
