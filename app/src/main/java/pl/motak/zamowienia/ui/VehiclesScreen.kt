package pl.motak.zamowienia.ui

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.Reminders
import pl.motak.zamowienia.data.Vehicle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal val ReminderOrange = Color(0xFFFF9800)
internal val ReminderRed = Color(0xFFF44336)

/** Kolor terminu: czerwony po terminie / do 7 dni, pomarańczowy do 30 dni, inaczej zwykły. */
@Composable
internal fun reminderColor(days: Long): Color = when {
    days < 0 -> ReminderRed
    days <= 7 -> ReminderRed
    days <= Reminders.BANNER_DAYS -> ReminderOrange
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun VehiclesScreen(vm: MainViewModel) {
    val list by vm.vehicles.collectAsStateWithLifecycle()
    var edit by remember { mutableStateOf<Vehicle?>(null) }
    var confirmDelete by remember { mutableStateOf<Vehicle?>(null) }
    edit?.let { v -> VehicleDialog(v, onSave = { edit = null; vm.saveVehicle(it) }, onDismiss = { edit = null }) }
    confirmDelete?.let { v ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Usunąć samochód?") }, text = { Text("„${v.name}” i jego przypomnienia zostaną usunięte.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; vm.deleteVehicle(v) }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Anuluj") } },
        )
    }
    var confirmInspection by remember { mutableStateOf<Vehicle?>(null) }
    confirmInspection?.let { v ->
        val next = Reminders.parseDate(Reminders.inspectionDone(v).inspection)!!.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        AlertDialog(
            onDismissRequest = { confirmInspection = null },
            title = { Text("Przegląd zrobiony?") },
            text = { Text("„${v.name}”: następny przegląd i przypomnienia zostaną przesunięte na $next (rok od dziś).") },
            confirmButton = { TextButton(onClick = { confirmInspection = null; vm.saveVehicle(Reminders.inspectionDone(v)) }) { Text("Tak, zrobiony") } },
            dismissButton = { TextButton(onClick = { confirmInspection = null }) { Text("Anuluj") } },
        )
    }
    var confirmTacho by remember { mutableStateOf<Vehicle?>(null) }
    confirmTacho?.let { v ->
        val next = Reminders.parseDate(Reminders.tachoDone(v).tacho)!!.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        AlertDialog(
            onDismissRequest = { confirmTacho = null },
            title = { Text("Tachograf zrobiony?") },
            text = { Text("„${v.name}”: następna legalizacja tachografu i przypomnienia zostaną przesunięte na $next (2 lata od dziś).") },
            confirmButton = { TextButton(onClick = { confirmTacho = null; vm.saveVehicle(Reminders.tachoDone(v)) }) { Text("Tak, zrobiony") } },
            dismissButton = { TextButton(onClick = { confirmTacho = null }) { Text("Anuluj") } },
        )
    }
    VehiclesContent(list, onBack = { vm.screen.value = Screen.List }, onAdd = { edit = Vehicle(name = "") }, onEdit = { edit = it }, onDelete = { confirmDelete = it }, onInspectionDone = { confirmInspection = it }, onTachoDone = { confirmTacho = it })
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun VehiclesContent(list: List<Vehicle>, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (Vehicle) -> Unit, onDelete: (Vehicle) -> Unit, onInspectionDone: (Vehicle) -> Unit = {}, onTachoDone: (Vehicle) -> Unit = {}, today: LocalDate = LocalDate.now()) {
    Scaffold(
        topBar = { GlassTopBar("Samochody", onBack, "Przegląd, tachograf, OC – z przypomnieniami") },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Dodaj samochód") }) },
    ) { pad ->
        if (list.isEmpty()) Text("Brak samochodów. Dodaj pierwszy, aby dostawać przypomnienia o przeglądzie, tachografie i OC.", Modifier.padding(pad).padding(20.dp))
        else LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp, 6.dp, 12.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list, key = { it.id }) { v ->
                GlassPanel(Modifier.fillMaxWidth().clickable { onEdit(v) }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(v.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                if (v.plate.isNotBlank() && !v.name.contains(v.plate, ignoreCase = true)) Text(v.plate, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onDelete(v) }) { Icon(Icons.Default.Close, "Usuń samochód") }
                        }
                        val items = Reminders.items(listOf(v))
                        if (items.isEmpty()) Text("Brak terminów – dotknij, aby dodać.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        items.forEach { i ->
                            val d = Reminders.daysLeft(i.date, today)
                            Row {
                                Text(i.kind.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("${i.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))} • ${Reminders.relative(d)}",
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = reminderColor(d))
                            }
                        }
                        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.OutlinedButton(onClick = { onInspectionDone(v) }) { Text("✓ Przegląd zrobiony") }
                            androidx.compose.material3.OutlinedButton(onClick = { onTachoDone(v) }) { Text("✓ Tachograf zrobiony") }
                        }
                        if (v.notes.isNotBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VehicleDialog(v: Vehicle, onSave: (Vehicle) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(v.name) }
    var plate by remember { mutableStateOf(v.plate) }
    var inspection by remember { mutableStateOf(Reminders.parseDate(v.inspection)) }
    var tacho by remember { mutableStateOf(Reminders.parseDate(v.tacho)) }
    var oc by remember { mutableStateOf(Reminders.parseDate(v.oc)) }
    var notes by remember { mutableStateOf(v.notes) }
    var picking by remember { mutableStateOf<Int?>(null) }
    picking?.let { which ->
        val cur = when (which) { 0 -> inspection; 1 -> tacho; else -> oc } ?: LocalDate.now()
        val st = rememberDatePickerState(initialSelectedDateMillis = cur.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest = { picking = null },
            confirmButton = { TextButton(onClick = {
                st.selectedDateMillis?.let { ms ->
                    val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                    when (which) { 0 -> inspection = d; 1 -> tacho = d; else -> oc = d }
                }
                picking = null
            }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Anuluj") } }) { DatePicker(st) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (v.id == 0L) "Nowy samochód" else "Edytuj samochód") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nazwa (np. MAN 12.250 – KR 12345)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(plate, { plate = it }, label = { Text("Rejestracja (opcjonalnie)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateField("Przegląd techniczny", inspection, { picking = 0 }, { inspection = null })
                DateField("Tachograf / legalizacja (opcjonalnie)", tacho, { picking = 1 }, { tacho = null })
                DateField("OC (opcjonalnie)", oc, { picking = 2 }, { oc = null })
                OutlinedTextField(notes, { notes = it }, label = { Text("Notatki") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(v.copy(name = name.trim(), plate = plate.trim(), inspection = inspection?.toString(), tacho = tacho?.toString(), oc = oc?.toString(), notes = notes.trim()))
            }) { Text("Zapisz") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
private fun DateField(label: String, date: LocalDate?, onPick: () -> Unit, onClear: () -> Unit) {
    Surface(onClick = onPick, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DateRange, null)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(date?.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")) ?: "Wybierz datę", style = MaterialTheme.typography.bodyLarge)
            }
            if (date != null) IconButton(onClick = onClear) { Icon(Icons.Default.Close, "Usuń datę") }
        }
    }
}

/** Baner na górze listy: termin w ciągu 30 dni (pomarańczowy / czerwony) albo po terminie (czerwony); X ukrywa jedno przypomnienie. */
@Composable
fun VehicleAlertBanner(item: Reminders.Item, onOpen: () -> Unit, onDismiss: () -> Unit, today: LocalDate = LocalDate.now()) {
    val d = Reminders.daysLeft(item.date, today)
    val c = if (d <= 7) ReminderRed else ReminderOrange
    Surface(
        onClick = onOpen, shape = MaterialTheme.shapes.medium, color = c.copy(alpha = 0.16f),
        border = androidx.compose.foundation.BorderStroke(1.dp, c.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (d < 0) "⚠" else "🚚", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${item.kind.label}: ${Reminders.relative(d)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = c, maxLines = 1)
                Text("${item.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))} • ${item.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Ukryj przypomnienie") }
        }
    }
}
