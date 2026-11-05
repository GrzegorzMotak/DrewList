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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import pl.motak.zamowienia.data.PalType
import pl.motak.zamowienia.data.StockId
import pl.motak.zamowienia.data.StockRow
import pl.motak.zamowienia.data.Warehouse

/** v1.68–1.72: Magazyn – karty Suche / Mokre, mokre gatunki + mokre 25/33 ustawialne. */
@Composable
fun WarehouseScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val open by vm.allOpen.collectAsStateWithLifecycle()
    val done by vm.allDone.collectAsStateWithLifecycle()
    var ver by remember { mutableIntStateOf(0) }
    val synced by Warehouse.version.collectAsStateWithLifecycle()
    val stock = remember(ver, synced) { Warehouse.load(ctx) }
    val rows = remember(open, done, stock) { Warehouse.rows(open + done, stock) }
    val other = remember(open, done, stock) { Warehouse.otherOpen(open + done, stock) }
    var dialog by remember { mutableStateOf<Pair<StockRow, Boolean>?>(null) }
    var addWood by remember { mutableStateOf(false) }
    var transferFrom by remember { mutableStateOf<StockRow?>(null) }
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
    WarehouseContent(
        rows, other, onBack = { vm.screen.value = Screen.List },
        onSet = { dialog = it to true }, onAdd = { dialog = it to false },
        onAddWood = { addWood = true },
        onTransferWet = { transferFrom = it },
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
        else -> "9"
    }
    is StockId.Wood -> "2:${id.norm}"
}

private fun enteredTotal(rows: List<StockRow>): Double? {
    val with = rows.filter { it.since > 0 }
    if (with.isEmpty()) return null
    return with.sumOf { it.available }
}

@Composable
fun WarehouseContent(
    rows: List<StockRow>, otherOpen: Double, onBack: () -> Unit,
    onSet: (StockRow) -> Unit, onAdd: (StockRow) -> Unit, onAddWood: () -> Unit = {},
    onTransferWet: (StockRow) -> Unit = {},
) {
    val dryRows = remember(rows) { rows.filter { !it.id.isWet }.sortedBy { dryOrderKey(it.id) } }
    val wetRows = remember(rows) { rows.filter { it.id.isWet }.sortedBy { wetOrderKey(it.id) } }
    val dryTotal = remember(dryRows) { enteredTotal(dryRows) }
    val wetTotal = remember(wetRows) { enteredTotal(wetRows) }
    var dryOpen by remember { mutableStateOf(true) }
    var wetOpen by remember { mutableStateOf(true) }
    Scaffold(topBar = { GlassTopBar("Magazyn", onBack, "Suche / mokre 25 i 33 cm, ścinki, inne drewno") }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Zamówione (niezrealizowane)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        rows.forEach { r -> SRow(r.id.label, "${Warehouse.fmt(r.ordered)} pal (${r.orderedN} zam.)") }
                        if (otherOpen > 0) SRow("Inne palety (nierozpoznane)", "${Warehouse.fmt(otherOpen)} pal")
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
                )
            }
            item {
                OutlinedButton(onClick = onAddWood, Modifier.fillMaxWidth()) { Text("＋ Dodaj rodzaj drewna") }
            }
            item {
                Text(
                    "Karty Suche / Mokre: suma = stan po zamówieniach (tylko wpisane pule). " +
                        "Rozwiń kartę, by ustawić stan 25 cm / 33 cm / ścinki / gatunku. " +
                        "Mokre: długość + „Mokre” w formularzu; gatunek dodajesz jako mokre, " +
                        "po wyschnięciu „Przenieś na suche” (mokre 25→25 cm, mokre 33→33 cm, gatunek→ten sam suchy). " +
                        "Tytuł: „5pal olcha mokre” → „5pal olcha”.",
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
                        StockSubtypeBlock(r, onSet, onAdd, onTransferWet?.takeIf { Warehouse.isWetStock(r.id) })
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
) {
    val err = MaterialTheme.colorScheme.error
    val fmtTime = remember { java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm") }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(r.id.short.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
private fun SRow(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) }
}
