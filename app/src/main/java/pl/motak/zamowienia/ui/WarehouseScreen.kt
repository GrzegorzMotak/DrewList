@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package pl.motak.zamowienia.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PalType
import pl.motak.zamowienia.data.StockId
import pl.motak.zamowienia.data.StockRow
import pl.motak.zamowienia.data.Warehouse

/** v1.68–1.77: Magazyn – podsumowanie; nierozpoznane palety rozwijalne + otwórz edycję. */
@Composable
fun WarehouseScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val open by vm.allOpen.collectAsStateWithLifecycle()
    val done by vm.allDone.collectAsStateWithLifecycle()
    var ver by remember { mutableIntStateOf(0) }
    val synced by Warehouse.version.collectAsStateWithLifecycle()
    val stock = remember(ver, synced) { Warehouse.load(ctx) }
    val rows = remember(open, done, stock) { Warehouse.rows(open + done, stock) }
    val otherOrders = remember(open, done, stock) { Warehouse.otherOpenOrders(open + done, stock) }
    val other = remember(otherOrders) { otherOrders.sumOf { Warehouse.qty(it.title) } }
    var dialog by remember { mutableStateOf<Pair<StockRow, Boolean>?>(null) }
    var addWood by remember { mutableStateOf(false) }
    var transferFrom by remember { mutableStateOf<StockRow?>(null) }
    var renameRow by remember { mutableStateOf<StockRow?>(null) }
    var deleteRow by remember { mutableStateOf<StockRow?>(null) }
    var clearRow by remember { mutableStateOf<StockRow?>(null) }
    var menuErr by remember { mutableStateOf<String?>(null) }
    dialog?.let { (r, set) ->
        StockDialog(r, set, onSave = { v ->
            if (set) Warehouse.setStock(ctx, r.id, v) else Warehouse.addDelivery(ctx, r.id, v)
            dialog = null; ver++
        }, onDismiss = { dialog = null })
    }
    if (addWood) AddWoodDialog(
        // Blokuj tylko mokrą pulę – sucha nie stoi na drodze do dodania mokrego.
        existingWet = Warehouse.existingWetWoodNorms(stock),
        onSave = { name, qty -> Warehouse.addWoodType(ctx, name, qty); addWood = false; ver++ },
        onDismiss = { addWood = false },
    )
    transferFrom?.let { wetRow ->
        val targets = Warehouse.dryTransferTargets(wetRow.id, stock)
        TransferWetDialog(
            fromLabel = wetRow.id.short,
            available = wetRow.available,
            targets = targets,
            onSave = { qty, to ->
                val err = Warehouse.transferWetToDry(ctx, wetRow.id, qty, wetRow.available, to)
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
            text = {
                Text(
                    "„${r.id.label}” zniknie z listy (tylko ten asortyment – mokre i suche osobno). " +
                        "Sync zachowa usunięcie. „Przenieś na suche” bez zmian.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val err = Warehouse.removeWoodType(ctx, r.id)
                    if (err != null) menuErr = err else ver++
                    deleteRow = null
                }) { Text("Usuń") }
            },
            dismissButton = { TextButton(onClick = { deleteRow = null }) { Text("Anuluj") } },
        )
    }
    clearRow?.let { r ->
        AlertDialog(
            onDismissRequest = { clearRow = null },
            title = { Text("Wyczyścić stan?") },
            text = {
                Text(
                    if (Warehouse.isCoreStock(r.id))
                        "Stan „${r.id.label}” wróci do „nie wpisany”. Wiersz zostanie na liście."
                    else
                        "Stan „${r.id.label}” wróci do „nie wpisany” (ten wiersz)."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    Warehouse.clearStock(ctx, r.id); clearRow = null; ver++
                }) { Text("Wyczyść") }
            },
            dismissButton = { TextButton(onClick = { clearRow = null }) { Text("Anuluj") } },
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
        rows, other, otherOrders,
        onBack = { vm.screen.value = Screen.List },
        onOpenOther = { vm.openEdit(it.localId, from = Screen.Warehouse) },
        onSet = { dialog = it to true }, onAdd = { dialog = it to false },
        onAddWood = { addWood = true },
        onTransferWet = { transferFrom = it },
        onRename = { renameRow = it },
        onDelete = { deleteRow = it },
        onClear = { clearRow = it },
    )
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
                                label = { Text(t.short) },
                            )
                        }
                    }
                } else if (targets.size == 1) {
                    Text("Cel: ${targets.first().label}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = v != null && !over && targets.any { it.key == to.key },
                onClick = {
                    v?.let {
                        val e = onSave(it, to)
                        if (e != null) err = e
                    }
                },
            ) { Text("Przenieś") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun AddWoodDialog(existingWet: Set<String>, onSave: (String, Double) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    val n = name.trim()
    val norm = if (n.isNotEmpty()) StockId.Wood.normalize(n) else ""
    val v = qty.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    val dup = norm.isNotEmpty() && norm in existingWet
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj rodzaj drewna") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Nazwa gatunku (np. olcha, czereśnia). Nowy rodzaj trafia najpierw jako MOKRE (produkcja). " +
                        "Po wyschnięciu – „Przenieś na suche” na wierszu mokrym tego gatunku.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Warehouse.SUGGESTED_WOODS.filter { StockId.Wood.normalize(it) !in existingWet }.forEach { s ->
                        FilterChip(selected = StockId.Wood.normalize(name) == StockId.Wood.normalize(s),
                            onClick = { name = s }, label = { Text(s) })
                    }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
                    label = { Text("Nazwa") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    isError = dup, supportingText = if (dup) ({ Text("Mokre tego gatunku już jest – użyj „Ustaw stan” / „+ Dostawa”") }) else null)
                OutlinedTextField(qty, { qty = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                    label = { Text("Stan początkowy – mokre (palety)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            TextButton(enabled = n.isNotEmpty() && !dup && v != null, onClick = { v?.let { onSave(n, it) } }) { Text("Dodaj") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun StockDialog(r: StockRow, set: Boolean, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    var txt by remember { mutableStateOf(if (set && r.since > 0) Warehouse.fmt(r.available).replace(Regex("[\\s\\u00a0\\u202f]"), "") else "") }
    val v = txt.replace(',', '.').toDoubleOrNull()?.takeIf { if (set) it >= 0 else it > 0 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (set) "Stan: ${r.id.label}" else "Dostawa: ${r.id.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (set) "Wpisz, ile palet jest teraz na placu. Od tej chwili każde nowe zamówienie na ten rodzaj palet odejmie się od stanu."
                    else "Ile palet dojechało? Zostaną dodane do stanu.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(txt, { txt = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                    label = { Text("Liczba palet") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = { TextButton(enabled = v != null, onClick = { v?.let(onSave) }) { Text("Zapisz") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/** Kolejność wierszy w karcie Suche: 25 → 33 → ścinki → gatunki suche. */
private fun dryOrderKey(id: StockId): String = when (id) {
    is StockId.Builtin -> when (id.type) {
        PalType.P25 -> "0"
        PalType.P33 -> "1"
        PalType.SCINKI -> "2"
        else -> "9"
    }
    is StockId.Wood -> "3:${id.norm}"
}

/** Kolejność w karcie Mokre: mokre 25 → mokre 33 → gatunki mokre. */
private fun wetOrderKey(id: StockId): String = when (id) {
    is StockId.Builtin -> when (id.type) {
        PalType.MOKRE25 -> "0"
        PalType.MOKRE33 -> "1"
        PalType.MOKRE_SCINKI -> "2"
        else -> "9"
    }
    is StockId.Wood -> "3:${id.norm}"
}

private fun enteredTotal(rows: List<StockRow>): Double? = Warehouse.cardTotal(rows)

@Composable
fun WarehouseContent(
    rows: List<StockRow>, otherOpen: Double, otherOrders: List<Order> = emptyList(), onBack: () -> Unit,
    onOpenOther: (Order) -> Unit = {},
    onSet: (StockRow) -> Unit, onAdd: (StockRow) -> Unit, onAddWood: () -> Unit = {},
    onTransferWet: (StockRow) -> Unit = {},
    onRename: (StockRow) -> Unit = {},
    onDelete: (StockRow) -> Unit = {},
    onClear: (StockRow) -> Unit = {},
) {
    val dryRows = remember(rows) { rows.filter { !it.id.isWet }.sortedBy { dryOrderKey(it.id) } }
    val wetRows = remember(rows) { rows.filter { it.id.isWet }.sortedBy { wetOrderKey(it.id) } }
    val dryTotal = remember(dryRows) { enteredTotal(dryRows) }
    val wetTotal = remember(wetRows) { enteredTotal(wetRows) }
    var dryOpen by remember { mutableStateOf(true) }
    var wetOpen by remember { mutableStateOf(true) }
    var otherExpanded by remember { mutableStateOf(false) }
    Scaffold(topBar = { GlassTopBar("Magazyn", onBack, "Suche / mokre 25 i 33 cm, ścinki, inne drewno") }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                val summary = remember(rows) { Warehouse.summaryAvailable(rows) }
                GlassPanel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Dostępne palety", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (summary.isEmpty() && otherOpen <= 0) {
                            Text(
                                "Brak dostępnych (wpisz stan w kartach poniżej).",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            summary.forEach { r -> SRow(r.id.label, Warehouse.summaryLine(r)) }
                            if (otherOpen > 0) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { otherExpanded = !otherExpanded }
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "Inne palety (nierozpoznane) – zamówione",
                                        Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        "${Warehouse.fmt(otherOpen)} pal",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Icon(
                                        if (otherExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                        contentDescription = if (otherExpanded) "Zwiń" else "Rozwiń",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (otherExpanded) {
                                    otherOrders.forEach { o ->
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .clickable { onOpenOther(o) }
                                                .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(o.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                                Text(
                                                    Format.due(o.due) ?: "bez terminu",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Text(
                                                "${Warehouse.fmt(Warehouse.qty(o.title))} pal",
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        }
                                    }
                                    if (otherOrders.isEmpty()) {
                                        Text(
                                            "Brak pozycji (odśwież sync).",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                StockGroupCard(
                    title = "Palety suche",
                    total = dryTotal,
                    expanded = dryOpen,
                    onToggle = { dryOpen = !dryOpen },
                    rows = dryRows,
                    onSet = onSet,
                    onAdd = onAdd,
                    onTransferWet = null,
                    onRename = onRename,
                    onDelete = onDelete,
                    onClear = onClear,
                )
            }
            item {
                StockGroupCard(
                    title = "Palety mokre",
                    total = wetTotal,
                    expanded = wetOpen,
                    onToggle = { wetOpen = !wetOpen },
                    rows = wetRows,
                    onSet = onSet,
                    onAdd = onAdd,
                    onTransferWet = onTransferWet,
                    onRename = onRename,
                    onDelete = onDelete,
                    onClear = onClear,
                )
            }
            item {
                OutlinedButton(onClick = onAddWood, Modifier.fillMaxWidth()) { Text("＋ Dodaj rodzaj drewna") }
            }
            item {
                Text(
                    "U góry: tylko dostępne palety (stan po zamówieniach > 0) i obok ile już zamówionych. " +
                        "„Inne palety (nierozpoznane)” – rozwiń, żeby zobaczyć tytuł/termin i otworzyć zamówienie do poprawy. " +
                        "Karty Suche / Mokre: suma = stan po zamówieniach (tylko wpisane pule). " +
                        "Pełne nazwy: np. Palety Buk 25 cm, Palety Ścinki, Palety Olcha (suche/mokre). " +
                        "Przy wierszu „⋮” i przy własnym gatunku „Usuń” – usuwa tylko ten asortyment (mokre ≠ suche). " +
                        "Stałe rodzaje: wyczyść stan. Po wyschnięciu „Przenieś na suche” (mokre 25→25, 33→33, ścinki→ścinki, gatunek→suchy).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StockGroupCard(
    title: String,
    total: Double?,
    expanded: Boolean,
    onToggle: () -> Unit,
    rows: List<StockRow>,
    onSet: (StockRow) -> Unit,
    onAdd: (StockRow) -> Unit,
    onTransferWet: ((StockRow) -> Unit)?,
    onRename: (StockRow) -> Unit = {},
    onDelete: (StockRow) -> Unit = {},
    onClear: (StockRow) -> Unit = {},
) {
    val anyNeg = rows.any { it.negative }
    val err = MaterialTheme.colorScheme.error
    GlassPanel(Modifier.fillMaxWidth(), border = if (anyNeg) err else null) {
        // if+animateContentSize zamiast AnimatedVisibility – w LazyColumn treść bywa niewidoczna.
        Column(Modifier.padding(14.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (total != null) "${Warehouse.fmt(total)} szt." else "Stan nie wpisany",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (total != null && total < 0) err else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Zwiń" else "Rozwiń",
                )
            }
            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { r ->
                        StockSubtypeBlock(
                            r, onSet, onAdd,
                            onTransferWet?.takeIf { Warehouse.isWetStock(r.id) },
                            onRename = onRename.takeIf { Warehouse.canRenameStock(r.id) },
                            onDelete = onDelete.takeIf { Warehouse.canDeleteStock(r.id) },
                            onClear = onClear,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StockSubtypeBlock(
    r: StockRow,
    onSet: (StockRow) -> Unit,
    onAdd: (StockRow) -> Unit,
    onTransferWet: ((StockRow) -> Unit)?,
    onRename: ((StockRow) -> Unit)? = null,
    onDelete: ((StockRow) -> Unit)? = null,
    onClear: ((StockRow) -> Unit)? = null,
) {
    val err = MaterialTheme.colorScheme.error
    val onVar = MaterialTheme.colorScheme.onSurface
    val fmtTime = remember { java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm") }
    // Dialog zamiast DropdownMenu: Popup w LazyColumn + GlassPanel.clip bywał niewidoczny.
    var menuOpen by remember { mutableStateOf(false) }
    val hasMenu = onRename != null || onDelete != null || onClear != null
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                r.id.label,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (hasMenu) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Więcej – edycja / usuń",
                        tint = onVar,
                    )
                }
            }
        }
        if (menuOpen && hasMenu) {
            AlertDialog(
                onDismissRequest = { menuOpen = false },
                title = { Text(r.id.label) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (onRename != null) {
                            TextButton(
                                onClick = { menuOpen = false; onRename(r) },
                                Modifier.fillMaxWidth(),
                            ) { Text("Zmień nazwę", Modifier.fillMaxWidth()) }
                        }
                        if (onDelete != null) {
                            TextButton(
                                onClick = { menuOpen = false; onDelete(r) },
                                Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    "Usuń z magazynu",
                                    Modifier.fillMaxWidth(),
                                    color = err,
                                )
                            }
                        }
                        if (onClear != null) {
                            TextButton(
                                onClick = { menuOpen = false; onClear(r) },
                                Modifier.fillMaxWidth(),
                                enabled = r.since > 0,
                            ) {
                                Text(
                                    if (Warehouse.isCoreStock(r.id)) "Wyczyść stan" else "Wyczyść stan wiersza",
                                    Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { menuOpen = false }) { Text("Zamknij") }
                },
            )
        }
        if (r.since <= 0) {
            Text("Stan nie wpisany – „Ustaw stan”.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val at = java.time.Instant.ofEpochMilli(r.since).atZone(java.time.ZoneId.systemDefault()).format(fmtTime)
            SRow("Wpisany ($at)", "${Warehouse.fmt(r.entered)} pal")
            SRow("Odjęte (zam. od tej chwili)", "−${Warehouse.fmt(r.deducted)} pal")
            Row {
                Text("Po zamówieniach", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "${Warehouse.fmt(r.available)} pal",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (r.negative) err else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (r.negative) {
                Text("⚠ Brakuje ${Warehouse.fmt(-r.available)} pal.", color = err, style = MaterialTheme.typography.bodyMedium)
            }
        }
        SRow("Zamówione (otwarte)", "${Warehouse.fmt(r.ordered)} pal (${r.orderedN})")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { onSet(r) }, Modifier.weight(1f)) { Text("Ustaw stan") }
            OutlinedButton(onClick = { onAdd(r) }, Modifier.weight(1f)) { Text("+ Dostawa") }
        }
        // Widoczne „Usuń” na własnych kategoriach – bez szukania w menu.
        if (onDelete != null) {
            OutlinedButton(
                onClick = { onDelete(r) },
                Modifier.fillMaxWidth(),
            ) { Text("Usuń", color = err) }
        }
        if (onTransferWet != null && r.since > 0) {
            OutlinedButton(
                onClick = { onTransferWet(r) },
                Modifier.fillMaxWidth(),
                enabled = r.available > 0,
            ) { Text("Przenieś na suche") }
        }
    }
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

@Composable
private fun SRow(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) }
}
