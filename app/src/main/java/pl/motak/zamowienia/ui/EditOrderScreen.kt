package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.TitleParts
import androidx.compose.animation.AnimatedVisibility
import java.time.Instant
import java.time.ZoneOffset

/** Stan formularza – wydzielony, żeby dało się go łatwo podglądać. */
class EditFormState(
    title: String = "", phone: String = "", notes: String = "", due: String? = null,
    done: Boolean = false, listId: String = "", address: String = "",
) {
    var amountChoice by mutableStateOf("")
    var amountCustom by mutableStateOf("")
    var lengthChoice by mutableStateOf("")
    var lengthCustom by mutableStateOf("")
    var phone by mutableStateOf(phone)
    var notes by mutableStateOf(notes)
    var due by mutableStateOf(due)
    var done by mutableStateOf(done)
    var listId by mutableStateOf(listId)
    var address by mutableStateOf(address)

    init { setTitle(title) }

    /** Rozbija tytuł na przyciski (5mp/10mp, 25cm/33cm) albo "Inne". */
    fun setTitle(t: String) {
        val p = TitleParts.parse(t)
        when {
            p.amount in TitleParts.AMOUNTS -> { amountChoice = p.amount; amountCustom = "" }
            p.amount.isNotBlank() -> { amountChoice = TitleParts.OTHER; amountCustom = p.amount }
            else -> { amountChoice = ""; amountCustom = "" }
        }
        when {
            p.length in TitleParts.LENGTHS -> { lengthChoice = p.length; lengthCustom = "" }
            p.length.isNotBlank() -> { lengthChoice = TitleParts.OTHER; lengthCustom = p.length }
            else -> { lengthChoice = ""; lengthCustom = "" }
        }
    }

    val amount: String get() = if (amountChoice == TitleParts.OTHER) TitleParts.normalizeAmount(amountCustom) else amountChoice
    val length: String get() = if (lengthChoice == TitleParts.OTHER) TitleParts.normalizeLength(lengthCustom) else lengthChoice
    val title: String get() = TitleParts(amount, length).title
}

@Composable
fun EditOrderScreen(vm: MainViewModel, id: Long?, initialPhone: String?) {
    val p by vm.prefsState.collectAsStateWithLifecycle()
    var loaded by remember { mutableStateOf<Order?>(null) }
    var ready by remember { mutableStateOf(id == null) }
    val form = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
        save = { listOf(it.title, it.phone, it.notes, it.due ?: "", it.done.toString(), it.listId, it.address) }, // title -> setTitle
        restore = { EditFormState(it[0], it[1], it[2], it[3].ifBlank { null }, it[4].toBoolean(), it[5], it[6]) }
    )) {
        EditFormState(phone = initialPhone?.let { PhoneUtils.pretty(it) } ?: "", listId = p.defaultList ?: "")
    }

    LaunchedEffect(id) {
        if (id != null) {
            vm.repo.get(id)?.let { o ->
                loaded = o
                form.setTitle(o.title)
                form.address = NotesFields.explicitAddress(o.notes).orEmpty()
                form.notes = NotesFields.withoutAddressLine(o.notes); form.due = o.due; form.done = o.isCompleted; form.listId = o.listId
                form.phone = PhoneUtils.extractAll(o.notes).firstOrNull()?.let { PhoneUtils.pretty(it) } ?: ""
            }
            ready = true
        }
    }

    EditOrderContent(
        isNew = id == null,
        ready = ready,
        form = form,
        prefs = p,
        canChooseList = loaded?.remoteId == null,
        canDelete = loaded != null,
        onBack = { vm.screen.value = Screen.List },
        onDelete = { loaded?.let { vm.delete(it) } },
        onSave = {
            val base = loaded ?: Order()
            vm.save(
                base.copy(
                    title = form.title.trim(),
                    notes = NotesFields.withAddress(form.notes.trim(), form.address),
                    due = form.due,
                    status = if (form.done) Order.STATUS_DONE else Order.STATUS_OPEN,
                    listId = if (base.remoteId == null) form.listId else base.listId,
                ),
                form.phone.takeIf { it.isNotBlank() }
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditOrderContent(
    isNew: Boolean, ready: Boolean, form: EditFormState, prefs: PrefsState,
    canChooseList: Boolean, canDelete: Boolean,
    onBack: () -> Unit, onDelete: () -> Unit, onSave: () -> Unit,
) {
    var showDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "Nowe zamówienie" else "Edycja zamówienia") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") } },
                actions = {
                    if (canDelete) IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Default.Delete, "Usuń", tint = MaterialTheme.colorScheme.error)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(16.dp)) {
                    if (!prefs.signedIn) {
                        Text("Zapisze się lokalnie i trafi do Google Tasks po zalogowaniu.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp))
                    }
                    Button(
                        onClick = onSave,
                        enabled = form.title.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(Icons.Default.Check, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (isNew) "Zapisz zamówienie" else "Zapisz zmiany", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    ) { pad ->
        if (!ready) return@Scaffold
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionCard("Zamówienie", Icons.Default.ShoppingCart) {
                Text("Ilość", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChoiceRow(TitleParts.AMOUNTS + TitleParts.OTHER, form.amountChoice, { form.amountChoice = it })
                AnimatedVisibility(form.amountChoice == TitleParts.OTHER) {
                    OutlinedTextField(
                        form.amountCustom, { form.amountCustom = it }, Modifier.fillMaxWidth(),
                        label = { Text("Inna ilość") }, placeholder = { Text("np. 7mp") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        singleLine = true, shape = MaterialTheme.shapes.small,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("Długość polana", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChoiceRow(TitleParts.LENGTHS + TitleParts.OTHER, form.lengthChoice, { form.lengthChoice = it })
                AnimatedVisibility(form.lengthChoice == TitleParts.OTHER) {
                    OutlinedTextField(
                        form.lengthCustom, { form.lengthCustom = it }, Modifier.fillMaxWidth(),
                        label = { Text("Inna długość") }, placeholder = { Text("np. 40cm") },
                        leadingIcon = { Icon(Icons.Default.Edit, null) },
                        singleLine = true, shape = MaterialTheme.shapes.small,
                    )
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Tytuł: ", style = MaterialTheme.typography.bodyMedium)
                        Text(form.title.ifBlank { "wybierz ilość i długość" }, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            SectionCard("Klient", Icons.Default.Person) {
                OutlinedTextField(
                    form.phone, { form.phone = it }, Modifier.fillMaxWidth(),
                    label = { Text("Telefon") }, placeholder = { Text("600 123 456") },
                    leadingIcon = { Icon(Icons.Default.Phone, null) },
                    singleLine = true, shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
                val derived = if (form.address.isBlank()) NotesFields.address(form.notes) else null
                OutlinedTextField(
                    form.address, { form.address = it }, Modifier.fillMaxWidth(),
                    label = { Text("Adres") }, placeholder = { Text("np. Gorlice, ul. Leśna 5") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, null) },
                    singleLine = true, shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    supportingText = if (derived != null) { { Text("Z uwag: $derived (wpisz, aby ustawić dokładnie)", maxLines = 2) } } else null,
                )
                val phone9 = PhoneUtils.normalize(form.phone)
                ContactRow(phone9?.let { form.phone }, form.address.ifBlank { derived ?: "" }.ifBlank { null })
            }

            SectionCard("Uwagi", Icons.Default.Info) {
                OutlinedTextField(
                    form.notes, { form.notes = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text("cena, brama, godzina dostawy…") },
                    minLines = 3, shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
            }

            SectionCard("Termin i status", Icons.Default.DateRange) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val dueText = Format.due(form.due)
                    InputChip(
                        selected = dueText != null,
                        onClick = { showDate = true },
                        label = { Text(dueText ?: "Ustaw termin") },
                        leadingIcon = { Icon(Icons.Default.DateRange, null, Modifier.size(InputChipDefaults.IconSize)) },
                        trailingIcon = if (dueText != null) {
                            { IconButton(onClick = { form.due = null }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Default.Close, "Usuń termin", Modifier.size(InputChipDefaults.IconSize)) } }
                        } else null,
                    )
                    FilterChip(
                        selected = form.done,
                        onClick = { form.done = !form.done },
                        label = { Text(if (form.done) "Zrealizowane" else "Do realizacji") },
                        leadingIcon = { Icon(if (form.done) Icons.Default.CheckCircle else Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LocalStatusColors.current.doneBg,
                            selectedLabelColor = LocalStatusColors.current.doneFg,
                            selectedLeadingIconColor = LocalStatusColors.current.doneFg,
                        ),
                    )
                }

                val lists = prefs.selectedLists.toList()
                if (lists.size > 1 && canChooseList) {
                    var expanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                        OutlinedTextField(
                            value = prefs.listNames[form.listId] ?: form.listId, onValueChange = {}, readOnly = true,
                            label = { Text("Lista Google Tasks") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, null) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            lists.forEach { l ->
                                DropdownMenuItem(text = { Text(prefs.listNames[l] ?: l) }, onClick = { form.listId = l; expanded = false })
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDate) {
        val initial = Format.dueDate(form.due)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        form.due = Format.dueToRfc(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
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
            icon = { Icon(Icons.Default.Delete, null) },
            title = { Text("Usunąć zamówienie?") },
            text = { Text("Zadanie zostanie też usunięte z Google Tasks.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Anuluj") } }
        )
    }
}
