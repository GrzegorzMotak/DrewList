package pl.motak.zamowienia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Capacity
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.Qty
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.data.isCancelled
import java.time.LocalDate
import java.time.YearMonth

/** Dane kalendarza: obciążenie dni (planowane + zrealizowane mp) i zamówienia na dany dzień. */
class CalData(val dayLoad: Map<LocalDate, Double>, val openByDay: Map<LocalDate, List<Order>>, val doneByDay: Map<LocalDate, List<Order>>, val dayLengths: Map<LocalDate, Map<String, Double>> = emptyMap()) {
    companion object {
        fun build(open: List<Order>, done: List<Order>): CalData {
            val openBy = open.filter { !it.isCompleted && !it.deleted }
                .mapNotNull { o -> Format.dueDate(o.due)?.let { it to o } }.groupBy({ it.first }, { it.second })
            val doneBy = done.filter { it.isCompleted && !it.deleted && !it.isCancelled }
                .mapNotNull { o -> OrderGroups.completedAt(o)?.let { it to o } }.groupBy({ it.first }, { it.second })
            val load = HashMap<LocalDate, Double>(Capacity.loadByDay(open))
            // v1.63: obciążenie tylko z otwartych zamówień – zrealizowane (także przed terminem) zwalniają dzień
            return CalData(load, openBy, doneBy, Capacity.lengthsByDay(open))
        }
    }
}

fun qtyText(q: Qty): String = listOfNotNull(
    (Stats.fmtNum(q.mp) + " mp").takeIf { q.mp > 0 || (q.pal <= 0 && q.scinki <= 0 && q.inne <= 0) },
    q.pal.takeIf { it > 0 }?.let { Stats.fmtNum(it) + " pal" },
    q.scinki.takeIf { it > 0 }?.let { Stats.fmtNum(it) + " mp ścinek" },
    q.inne.takeIf { it > 0 }?.let { "$it inne" },
).joinToString(" • ")

@Composable
fun CalendarScreen(vm: MainViewModel) {
    val open by vm.allOpen.collectAsStateWithLifecycle()
    val done by vm.allDone.collectAsStateWithLifecycle()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var historyFor by remember { mutableStateOf<Order?>(null) }
    historyFor?.let { ClientHistorySheet(vm, it) { historyFor = null } }
    CompositionLocalProvider(LocalOnHistory provides { o -> historyFor = o }, LocalOnPayLater provides { o -> vm.togglePayLater(o) }, LocalOnNote provides { o, n -> vm.setNote(o, n) }, LocalOnOffice provides { o -> vm.toggleOffice(o) }, LocalOnPartial provides { o, q, m -> vm.partialDelivery(o, q, m) }, LocalOnInstallment provides { o, a, c, n -> vm.addInstallment(o, a, c, n) }, LocalPrices provides pl.motak.zamowienia.data.Prices.from(vm.prefs)) {
        CalendarContent(
            open, done, p,
            onBack = { vm.screen.value = Screen.List },
            onOpen = { vm.openEdit(it.localId, from = Screen.Calendar) },
            onToggleDone = { vm.toggleDone(it) },
            onCancel = { o, c -> vm.setCancelled(o, c) },
            onDelete = { vm.deleteFromList(it) },
            onStar = { vm.toggleStar(it) },
            onCall = { n -> pl.motak.zamowienia.call.Actions.dial(ctx, n) },
            onToggleWorking = { vm.toggleWorkingDay(it) },
        )
    }
}

/** Duży kalendarz: miesiące w przód i w tył, kolor dnia wg obciążenia (także zrealizowane mp), dotknięcie dnia = lista zamówień. */
@Composable
fun CalendarContent(
    open: List<Order>, done: List<Order>, prefs: PrefsState,
    onBack: () -> Unit, onOpen: (Order) -> Unit, onToggleDone: (Order) -> Unit, onCancel: (Order, Boolean) -> Unit,
    onDelete: (Order) -> Unit, onStar: (Order) -> Unit, onCall: (String) -> Unit, onToggleWorking: (LocalDate) -> Unit,
    initialMonth: YearMonth = YearMonth.now(), initialDay: LocalDate? = LocalDate.now(),
) {
    BackHandler(onBack = onBack)
    var month by remember { mutableStateOf(initialMonth) }
    var day by remember { mutableStateOf(initialDay) }
    val first = remember(open, done) { CalData.build(open, done) }
    val data by produceState(first, open, done) { value = withContext(Dispatchers.Default) { CalData.build(open, done) } }
    var cancelTarget by remember { mutableStateOf<Order?>(null) }
    var deleteTarget by remember { mutableStateOf<Order?>(null) }
    cancelTarget?.let { t -> CancelDialog(t.title, onConfirm = { cancelTarget = null; onCancel(t, true) }, onDismiss = { cancelTarget = null }) }
    deleteTarget?.let { t ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Usunąć zamówienie?") },
            text = { Text("„${t.title.ifBlank { "zamówienie" }}” zostanie też usunięte z Google Tasks.") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { deleteTarget = null; onDelete(t) }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { deleteTarget = null }) { Text("Anuluj") } },
        )
    }
    val today = LocalDate.now()
    // podsumowanie miesiąca: zaplanowane (otwarte z terminem w miesiącu) i zrealizowane (wg daty realizacji)
    val planned = remember(data, month) { data.openByDay.filterKeys { YearMonth.from(it) == month }.values.flatten() }
    val delivered = remember(data, month) { data.doneByDay.filterKeys { YearMonth.from(it) == month }.values.flatten() }
    val dayOrders = day?.let { data.openByDay[it] ?: emptyList() } ?: emptyList()
    val dayDone = day?.let { data.doneByDay[it] ?: emptyList() } ?: emptyList()
    var doneOpen by remember(day) { mutableStateOf(false) }

    CompositionLocalProvider(LocalLabelsBottom provides prefs.labelsBottom, LocalTileSize provides TileSize.of(prefs.tileSize), LocalDoneMode provides prefs.doneMode, LocalHaptics provides prefs.haptics, LocalClassicView provides prefs.classicView, LocalClassicListStyle provides prefs.classicListStyle) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    IconButton(onClick = onBack, Modifier.size(52.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", Modifier.size(28.dp)) }
                    Text("Kalendarz", Modifier.weight(1f), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    androidx.compose.material3.FilledTonalButton(onClick = { month = YearMonth.now(); day = today }, Modifier.height(48.dp)) { Text("Dziś", fontSize = 17.sp) }
                }
                MonthHeader(month, { month = it })
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).swipeMonths(month) { month = it }) {
                    Spacer(Modifier.height(6.dp))
                    MonthGrid(month, day, emptyList(), null, prefs.limit, { prefs.isWorking(it) },
                        onTap = { day = it }, onLong = onToggleWorking, loadOverride = data.dayLoad, holiday = { prefs.holidayName(it) }, lengthsOverride = data.dayLengths, doneDays = remember(data) { data.doneByDay.keys - data.openByDay.keys })
                    Spacer(Modifier.height(12.dp))
                    LoadLegend()
                    Text("Liczba w kratce = mp zaplanowane (tylko niezrealizowane) (limit ${Stats.fmtNum(prefs.limit)}) • przytrzymaj dzień = praca / wolne",
                        Modifier.padding(top = 6.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // podsumowanie miesiąca
                    Surface(Modifier.fillMaxWidth().padding(top = 12.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(14.dp)) {
                            Text(monthTitle(month), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text("Zrealizowane: " + qtyText(Stats.qtySum(delivered)) + " (${delivered.size} zam.)", fontSize = 16.sp, modifier = Modifier.padding(top = 4.dp))
                            Text("Zaplanowane: " + qtyText(Stats.qtySum(planned)) + " (${planned.size} zam.)", fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    // zamówienia wybranego dnia
                    val d = day
                    if (d != null) {
                        Text(OrderGroups.dayLabel(d) + " • " + qtyText(Stats.qtySum(dayOrders)) + " (${dayOrders.size})",
                            Modifier.padding(top = 16.dp, bottom = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Capacity.lengthBreakdown(data.dayLengths[d])?.let { Text("Długości: $it", Modifier.padding(bottom = 6.dp), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (dayOrders.isEmpty()) Text(if (dayDone.isEmpty()) "Brak zamówień tego dnia." else "Brak zamówień do realizacji.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        dayOrders.forEachIndexed { i, o ->
                            androidx.compose.runtime.key(o.localId) {
                                SwipeableOrderCard(
                                    o, first = i == 0, last = i == dayOrders.lastIndex, listName = null,
                                    onClick = { onOpen(o) }, onToggle = { onToggleDone(o) }, onCall = onCall,
                                    onCancel = { c -> if (c) cancelTarget = o else onCancel(o, false) },
                                    onDelete = { deleteTarget = o }, onStar = { onStar(o) },
                                )
                            }
                        }
                        // v1.63: zrealizowane w zwijanej sekcji (domyślnie zwinięta)
                        if (dayDone.isNotEmpty()) {
                            androidx.compose.material3.TextButton(onClick = { doneOpen = !doneOpen }, modifier = Modifier.padding(top = 8.dp)) {
                                Text((if (doneOpen) "▾ " else "▸ ") + "Zrealizowane (${dayDone.size})", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (doneOpen) dayDone.forEachIndexed { i, o ->
                                androidx.compose.runtime.key("done", o.localId) {
                                    SwipeableOrderCard(
                                        o, first = i == 0, last = i == dayDone.lastIndex, listName = null,
                                        onClick = { onOpen(o) }, onToggle = { onToggleDone(o) }, onCall = onCall,
                                        onCancel = { c -> if (c) cancelTarget = o else onCancel(o, false) },
                                        onDelete = { deleteTarget = o }, onStar = { onStar(o) },
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }
}
