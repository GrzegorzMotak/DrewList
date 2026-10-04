package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditOrderScreen(vm: MainViewModel, id: Long?, initialPhone: String?) {
    val p by vm.prefsState.collectAsStateWithLifecycle()
    var loaded by remember { mutableStateOf<Order?>(null) }
    var ready by remember { mutableStateOf(id == null) }

    var title by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf(initialPhone?.let { PhoneUtils.pretty(it) } ?: "") }
    var notes by rememberSaveable { mutableStateOf("") }
    var due by rememberSaveable { mutableStateOf<String?>(null) }
    var done by rememberSaveable { mutableStateOf(false) }
    var listId by rememberSaveable { mutableStateOf(p.defaultList ?: "") }
    var showDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (id != null) {
            vm.repo.get(id)?.let { o ->
                loaded = o
                title = o.title; notes = o.notes; due = o.due; done = o.isCompleted; listId = o.listId
                phone = PhoneUtils.extractAll(o.notes).firstOrNull()?.let { PhoneUtils.pretty(it) } ?: ""
            }
            ready = true
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (id == null) "Nowe zamówienie" else "Edycja zamówienia") },
            navigationIcon = { IconButton(onClick = { vm.screen.value = Screen.List }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") } },
            actions = {
                if (loaded != null) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Usuń") }
            }
        )
    }) { pad ->
        if (!ready) return@Scaffold
        Column(
            Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(),
                label = { Text("Tytuł (np. 10mp 25cm)") }, singleLine = true)
            OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(),
                label = { Text("Telefon") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                supportingText = { Text("Zostanie dopisany do notatek zadania, jeśli go tam nie ma") })
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(),
                label = { Text("Notatki (adres, cena, uwagi…)") }, minLines = 3)

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { showDate = true }) { Text("Termin: " + (Format.due(due) ?: "brak")) }
                if (due != null) TextButton(onClick = { due = null }) { Text("Usuń termin") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, { done = it })
                Text("Zrealizowane")
            }

            val lists = p.selectedLists.toList()
            if (lists.size > 1 && loaded?.remoteId == null) {
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = p.listNames[listId] ?: listId, onValueChange = {}, readOnly = true,
                        label = { Text("Lista") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        lists.forEach { l ->
                            DropdownMenuItem(text = { Text(p.listNames[l] ?: l) }, onClick = { listId = l; expanded = false })
                        }
                    }
                }
            }

            Spacer(Modifier.width(1.dp))
            Button(
                onClick = {
                    val base = loaded ?: Order()
                    vm.save(
                        base.copy(
                            title = title.trim(),
                            notes = notes.trim(),
                            due = due,
                            status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN,
                            listId = if (base.remoteId == null) listId else base.listId,
                        ),
                        phone.takeIf { it.isNotBlank() }
                    )
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Zapisz") }
            if (!p.signedIn) Text("Zamówienie zostanie zapisane lokalnie i wysłane do Google Tasks po zalogowaniu.")
        }
    }

    if (showDate) {
        val initial = Format.dueDate(due)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        due = Format.dueToRfc(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                    }
                    showDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Anuluj") } }
        ) { DatePicker(state) }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Usunąć zamówienie?") },
            text = { Text("Zadanie zostanie też usunięte z Google Tasks.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; loaded?.let { vm.delete(it) } }) { Text("Usuń") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }
}

@Suppress("unused")
private fun today(): LocalDate = LocalDate.now()
