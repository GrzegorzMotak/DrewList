package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.StockId
import pl.motak.zamowienia.data.StockRow
import pl.motak.zamowienia.data.Warehouse

/** v1.68–1.71: Magazyn palet – 25/33/ścinki/mokre + własne gatunki drewna. */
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
    dialog?.let { (r, set) ->
        StockDialog(r, set, onSave = { v ->
            if (set) Warehouse.setStock(ctx, r.id, v) else Warehouse.addDelivery(ctx, r.id, v)
            dialog = null; ver++
        }, onDismiss = { dialog = null })
    }
    if (addWood) AddWoodDialog(
        existing = rows.mapNotNull { (it.id as? StockId.Wood)?.norm }.toSet(),
        onSave = { name, qty -> Warehouse.addWoodType(ctx, name, qty); addWood = false; ver++ },
        onDismiss = { addWood = false },
    )
    WarehouseContent(rows, other, onBack = { vm.screen.value = Screen.List },
        onSet = { dialog = it to true }, onAdd = { dialog = it to false }, onAddWood = { addWood = true })
}

@Composable
private fun AddWoodDialog(existing: Set<String>, onSave: (String, Double) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("") }
    val n = name.trim()
    val norm = if (n.isNotEmpty()) StockId.Wood.normalize(n) else ""
    val v = qty.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    val dup = norm.isNotEmpty() && norm in existing
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dodaj rodzaj drewna") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nazwa gatunku (np. olcha, czereśnia). Stan – ile palet tego drewna jest teraz na placu.",
                    style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Warehouse.SUGGESTED_WOODS.filter { StockId.Wood.normalize(it) !in existing }.forEach { s ->
                        FilterChip(selected = StockId.Wood.normalize(name) == StockId.Wood.normalize(s),
                            onClick = { name = s }, label = { Text(s) })
                    }
                }
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(),
                    label = { Text("Nazwa") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    isError = dup, supportingText = if (dup) ({ Text("Ten rodzaj już jest na liście") }) else null)
                OutlinedTextField(qty, { qty = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                    label = { Text("Stan początkowy (palety)") }, singleLine = true,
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

@Composable
fun WarehouseContent(
    rows: List<StockRow>, otherOpen: Double, onBack: () -> Unit,
    onSet: (StockRow) -> Unit, onAdd: (StockRow) -> Unit, onAddWood: () -> Unit = {},
) {
    val fmtTime = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    Scaffold(topBar = { GlassTopBar("Magazyn", onBack, "Palety 25/33, ścinki, mokre i inne drewno") }) { pad ->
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
            items(rows, key = { it.id.key }) { r ->
                val err = MaterialTheme.colorScheme.error
                GlassPanel(Modifier.fillMaxWidth(), border = if (r.negative) err else null) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(r.id.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        if (r.since <= 0) Text("Stan nie wpisany – dotknij „Ustaw stan”.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else {
                            val at = java.time.Instant.ofEpochMilli(r.since).atZone(java.time.ZoneId.systemDefault()).format(fmtTime)
                            SRow("Wpisany stan ($at)", "${Warehouse.fmt(r.entered)} pal")
                            SRow("Odjęte (zamówienia od tej chwili)", "−${Warehouse.fmt(r.deducted)} pal")
                            Row {
                                Text("Stan po zamówieniach", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                Text("${Warehouse.fmt(r.available)} pal", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = if (r.negative) err else MaterialTheme.colorScheme.onSurface)
                            }
                            if (r.negative) Text("⚠ Zamówiono więcej palet niż jest na stanie (brakuje ${Warehouse.fmt(-r.available)}).", color = err, style = MaterialTheme.typography.bodyMedium)
                        }
                        SRow("Zamówione (niezrealizowane)", "${Warehouse.fmt(r.ordered)} pal")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { onSet(r) }, Modifier.weight(1f)) { Text("Ustaw stan") }
                            OutlinedButton(onClick = { onAdd(r) }, Modifier.weight(1f)) { Text("+ Dostawa") }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = onAddWood, Modifier.fillMaxWidth()) { Text("＋ Dodaj rodzaj drewna") }
            }
            item {
                Text("Stan po zamówieniach = wpisany stan − palety z zamówień dodanych po wpisaniu stanu. " +
                    "Palety mokre: w formularzu palet wybierz „Mokre” (odejmuje się od stanu mokrych, nie od 25/33 cm). " +
                    "Własny gatunek (olcha, czereśnia…): w panelu drewna albo palet wybierz chip gatunku – tytuł np. „5pal olcha”.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}

@Composable
private fun SRow(label: String, value: String) {
    Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium); Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium) }
}
