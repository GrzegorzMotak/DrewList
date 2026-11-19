@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package pl.motak.zamowienia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.motak.zamowienia.data.PalType
import pl.motak.zamowienia.data.StockId
import pl.motak.zamowienia.data.StockRow
import pl.motak.zamowienia.data.Warehouse
import pl.motak.zamowienia.data.rowName

private const val HINT =
    "Liczby to wolne palety. Nowe zamówienie odejmuje je samo, anulowanie oddaje. Dotknij liczby, żeby wpisać stan."

@Composable
fun WarehouseScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val open by vm.allOpen.collectAsStateWithLifecycle()
    val done by vm.allDone.collectAsStateWithLifecycle()
    var ver by remember { mutableIntStateOf(0) }
    val synced by Warehouse.version.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        Warehouse.ensureLedger(ctx)
        ver++
    }
    val stock = remember(ver, synced) { Warehouse.load(ctx) }
    val rows = remember(stock) { Warehouse.displayRows(stock) }
    var setRow by remember { mutableStateOf<StockRow?>(null) }
    var addKind by remember { mutableStateOf(false) }
    var transferFrom by remember { mutableStateOf<StockRow?>(null) }
    var renameRow by remember { mutableStateOf<StockRow?>(null) }
    var deleteRow by remember { mutableStateOf<StockRow?>(null) }
    var menuErr by remember { mutableStateOf<String?>(null) }

    setRow?.let { r ->
        SetFreeDialog(r, onSave = { v ->
            scope.launch {
                Warehouse.setFree(ctx, r.id, v, open + done)
                setRow = null
                ver++
            }
        }, onDismiss = { setRow = null })
    }
    if (addKind) AddKindDialog(
        existing = stock.filter { it.value.since > 0 }.keys,
        onSave = { id, qty ->
            scope.launch {
                Warehouse.setFree(ctx, id, qty, open + done)
                addKind = false
                ver++
            }
        },
        onDismiss = { addKind = false },
    )
    transferFrom?.let { wetRow ->
        val avail = (wetRow.free ?: 0.0).coerceAtLeast(0.0)
        val targets = Warehouse.dryTransferTargets(wetRow.id, stock)
        TransferWetDialog(
            fromLabel = wetRow.id.rowName(),
            available = avail,
            targets = targets,
            onSave = { qty, to ->
                val err = Warehouse.transferWetToDry(ctx, wetRow.id, qty, avail, to)
                if (err == null) { transferFrom = null; ver++ }
                err
            },
            onDismiss = { transferFrom = null },
        )
    }
    renameRow?.let { r ->
        RenameWoodDialog(
            current = (r.id as? StockId.Wood)?.name.orEmpty(),
            onSave = { name ->
                val err = Warehouse.renameWoodType(ctx, r.id, name)
                if (err == null) { renameRow = null; ver++ } else menuErr = err
                err
            },
            onDismiss = { renameRow = null },
        )
    }
    deleteRow?.let { r ->
        AlertDialog(
            onDismissRequest = { deleteRow = null },
            title = { Text("Usunąć z magazynu?") },
            text = { Text("„${r.id.rowName()}” zniknie z listy. Możesz dodać ten rodzaj ponownie przyciskiem „+ Dodaj rodzaj”.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        Warehouse.removeRow(ctx, r.id)
                        deleteRow = null
                        ver++
                    }
                }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { deleteRow = null }) { Text("Anuluj") } },
        )
    }
    menuErr?.let { msg ->
        AlertDialog(
            onDismissRequest = { menuErr = null },
            title = { Text("Magazyn") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { menuErr = null }) { Text("OK") } },
        )
    }

    WarehouseContent(
        rows = rows,
        onBack = { vm.screen.value = Screen.List },
        onSet = { setRow = it },
        onDelta = { r, n -> Warehouse.addDelivery(ctx, r.id, n); ver++ },
        onAddKind = { addKind = true },
        onTransferWet = { transferFrom = it },
        onRename = { renameRow = it },
        onDelete = { deleteRow = it },
    )
}

@Composable
fun WarehouseContent(
    rows: List<StockRow>,
    onBack: () -> Unit,
    onSet: (StockRow) -> Unit,
    onDelta: (StockRow, Double) -> Unit,
    onAddKind: () -> Unit,
    onTransferWet: (StockRow) -> Unit,
    onRename: (StockRow) -> Unit,
    onDelete: (StockRow) -> Unit,
) {
    val p = LocalAppPalette.current
    val dry = rows.filter { !it.id.isWet }
    val wet = rows.filter { it.id.isWet }
    fun totalLabel(list: List<StockRow>): String {
        val n = list.sumOf { (it.free ?: 0.0).coerceAtLeast(0.0) }
        return "${Warehouse.fmt(n)} szt. wolnych"
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            GlassTopBar(title = "Magazyn", onBack = onBack)
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (dry.isNotEmpty()) {
                    item { SectionHeader("SUCHE", totalLabel(dry)) }
                    items(dry, key = { it.id.key }) { r ->
                        StockLine(r, onSet, onDelta, onTransferWet, onRename, onDelete)
                    }
                }
                if (wet.isNotEmpty()) {
                    item { SectionHeader("MOKRE", totalLabel(wet), Modifier.padding(top = if (dry.isNotEmpty()) 10.dp else 0.dp)) }
                    items(wet, key = { it.id.key }) { r ->
                        StockLine(r, onSet, onDelta, onTransferWet, onRename, onDelete)
                    }
                }
                item {
                    OutlinedButton(
                        onClick = onAddKind,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(2.dp, pc(p.accent)),
                        contentPadding = PaddingValues(vertical = 16.dp),
                    ) {
                        Text("+ Dodaj rodzaj", color = pc(p.accentText), style = MaterialTheme.typography.titleMedium)
                    }
                }
                item {
                    Text(
                        HINT,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, total: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            total,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun StockLine(
    r: StockRow,
    onSet: (StockRow) -> Unit,
    onDelta: (StockRow, Double) -> Unit,
    onTransferWet: (StockRow) -> Unit,
    onRename: (StockRow) -> Unit,
    onDelete: (StockRow) -> Unit,
) {
    val pal = LocalAppPalette.current
    var menu by remember { mutableStateOf(false) }
    val raw = r.free ?: 0.0
    val shown = raw.coerceAtLeast(0.0)
    val lvl = Warehouse.level(raw)
    val (pillFg, pillBg) = when (lvl) {
        2 -> pc(pal.error) to pc(pal.errorBg)
        1 -> pc(pal.accentText) to pc(pal.accentSoft)
        else -> MaterialTheme.colorScheme.onSurfaceVariant to pc(pal.tile)
    }
    val shape = RoundedCornerShape(16.dp)
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .glass(shape)
                .combinedClickable(onClick = {}, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                r.id.rowName(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            StepBtn("−") { if (shown > 0) onDelta(r, -1.0) }
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(pillBg)
                    .clickable { onSet(r) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("${Warehouse.fmt(shown)} szt.", color = pillFg, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.width(6.dp))
            StepBtn("+") { onDelta(r, 1.0) }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (r.id.isWet) {
                DropdownMenuItem(
                    text = { Text("Przenieś na suche") },
                    onClick = { menu = false; onTransferWet(r) },
                )
            }
            if (Warehouse.canRenameStock(r.id)) {
                DropdownMenuItem(
                    text = { Text("Zmień nazwę") },
                    onClick = { menu = false; onRename(r) },
                )
            }
            DropdownMenuItem(
                text = { Text("Usuń") },
                onClick = { menu = false; onDelete(r) },
            )
        }
    }
}

@Composable
private fun StepBtn(label: String, onClick: () -> Unit) {
    val pal = LocalAppPalette.current
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier
            .size(40.dp)
            .clip(shape)
            .border(1.5.dp, pc(pal.line), shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun TransferWetDialog(
    fromLabel: String,
    available: Double,
    targets: List<StockId>,
    onSave: (Double, StockId) -> String?,
    onDismiss: () -> Unit,
) {
    var qty by remember { mutableStateOf("") }
    var to by remember { mutableStateOf(targets.firstOrNull() ?: StockId.builtin(PalType.P25)) }
    var err by remember { mutableStateOf<String?>(null) }
    val v = qty.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    val over = v != null && v > available + 1e-9
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Przenieś na suche") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Po wyschnięciu palety z „$fromLabel” trafiają do odpowiadającej puli suchej. " +
                        "Na stanie: ${Warehouse.fmt(available)} pal.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    qty, { qty = it.filter { c -> c.isDigit() || c == ',' || c == '.' }; err = null },
                    Modifier.fillMaxWidth(),
                    label = { Text("Ile palet przenieść") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = over || err != null,
                    supportingText = when {
                        over -> ({ Text("Za dużo – dostępne ${Warehouse.fmt(available)} pal") })
                        err != null -> ({ Text(err!!) })
                        else -> null
                    },
                )
                if (targets.size > 1) {
                    Text("Do puli:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        targets.forEach { t ->
                            FilterChip(
                                selected = to.key == t.key,
                                onClick = { to = t; err = null },
                                label = { Text(t.rowName()) },
                            )
                        }
                    }
                } else if (targets.size == 1) {
                    Text("Cel: ${targets.first().rowName()}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = v != null && !over && targets.any { it.key == to.key },
                onClick = { v?.let { val e = onSave(it, to); if (e != null) err = e } },
            ) { Text("Przenieś") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun AddKindDialog(
    existing: Set<StockId>,
    onSave: (StockId, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var wet by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf("25") }
    var custom by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("0") }
    val woodName = custom.trim().ifBlank {
        if (kind in Warehouse.SUGGESTED_WOODS) kind else ""
    }
    val id: StockId? = when (kind) {
        "25" -> StockId.builtin(if (wet) PalType.MOKRE25 else PalType.P25)
        "33" -> StockId.builtin(if (wet) PalType.MOKRE33 else PalType.P33)
        "scinki" -> StockId.builtin(if (wet) PalType.MOKRE_SCINKI else PalType.SCINKI)
        else -> woodName.takeIf { it.isNotEmpty() }?.let { StockId.wood(it, wet) }
    }
    val v = qty.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    val dup = id != null && existing.any { it.key == id.key }
    val chips = listOf("25" to "Buk 25 cm", "33" to "Buk 33 cm", "scinki" to "Ścinki") +
        Warehouse.SUGGESTED_WOODS.map { it to StockId.Wood.title(it) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj rodzaj") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = !wet, onClick = { wet = false }, label = { Text("Suche") })
                    FilterChip(selected = wet, onClick = { wet = true }, label = { Text("Mokre") })
                }
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    chips.forEach { (key, label) ->
                        FilterChip(
                            selected = kind == key,
                            onClick = { kind = key; if (key in Warehouse.SUGGESTED_WOODS) custom = key },
                            label = { Text(label) },
                        )
                    }
                }
                OutlinedTextField(
                    custom,
                    { custom = it; kind = "custom" },
                    Modifier.fillMaxWidth(),
                    label = { Text("Inny gatunek") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    qty,
                    { qty = it.filter { c -> c.isDigit() || c == ',' || c == '.' } },
                    Modifier.fillMaxWidth(),
                    label = { Text("Wolne palety") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = dup,
                    supportingText = if (dup) ({ Text("Ten rodzaj już jest na liście") }) else null,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = id != null && !dup && v != null, onClick = { if (id != null && v != null) onSave(id, v) }) { Text("Dodaj") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun SetFreeDialog(r: StockRow, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    var txt by remember {
        mutableStateOf((r.free ?: 0.0).let { if (r.since > 0) Warehouse.fmt(it.coerceAtLeast(0.0)).replace(Regex("[\\s\\u00a0\\u202f]"), "") else "" })
    }
    val v = txt.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(r.id.rowName()) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Wpisz, ile palet jest teraz wolnych (po otwartych zamówieniach).",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    txt, { txt = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                    label = { Text("Wolne palety") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = { TextButton(enabled = v != null, onClick = { v?.let(onSave) }) { Text("Zapisz") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun RenameWoodDialog(current: String, onSave: (String) -> String?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(current) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zmień nazwę gatunku") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name, { name = it; err = null }, Modifier.fillMaxWidth(),
                    label = { Text("Nowa nazwa") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    isError = err != null,
                    supportingText = err?.let { { Text(it) } },
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.trim().isNotEmpty(), onClick = {
                val e = onSave(name.trim()); if (e != null) err = e
            }) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
