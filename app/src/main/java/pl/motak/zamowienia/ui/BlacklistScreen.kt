package pl.motak.zamowienia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.data.Blacklist
import pl.motak.zamowienia.data.BlacklistEntry
import pl.motak.zamowienia.data.PhoneUtils

val BlacklistRed = Color(0xFFD84315)

/** Mała czerwona plakietka „Ostrzeżenie” (kafelki, historia, połączenia). */
@Composable
fun BlacklistBadge(modifier: Modifier = Modifier) {
    TonalChip("Ostrzeżenie", BlacklistRed, BlacklistRed.copy(alpha = 0.16f), Icons.Default.Warning, modifier, compact = true)
}

/** Wpis czarnej listy dla numerów (kolumna `phones` lub lista numerów) – odświeża się po każdej zmianie listy. */
@Composable
fun rememberBlacklistEntry(numbers: List<String>): BlacklistEntry? {
    val ctx = LocalContext.current
    val v by Blacklist.version.collectAsStateWithLifecycle()
    return remember(numbers, v) { Blacklist.forNumbers(ctx, numbers) }
}

/** Wyraźny czerwony baner z tekstem ostrzeżenia (karta na ekranie blokady, podpowiedź klienta). */
@Composable
fun BlacklistBanner(e: BlacklistEntry, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(BlacklistRed).clickable { open = !open }
        .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, null, tint = Color.White)
        Spacer(Modifier.width(8.dp))
        Text(e.reason.replace('\n', ' ').trim().ifBlank { "(bez opisu)" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            maxLines = if (open) Int.MAX_VALUE else 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** Dialog opisu powodu (dodanie / edycja). */
@Composable
fun BlacklistReasonDialog(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, null, tint = BlacklistRed) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Opis pojawi się przy połączeniu od tego numeru – wpisz, dlaczego klient ma ostrzeżenie (np. nie odbiera towaru, nie płaci).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(text, { text = it }, label = { Text("Powód (zalecany)") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Zapisz", color = BlacklistRed) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}

/** Ekran „Ostrzeżenie”: wpisy z powodem, edycja i usuwanie. */
@Composable
fun BlacklistScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val v by Blacklist.version.collectAsStateWithLifecycle()
    val list = remember(v) { Blacklist.all(ctx) }
    var edit by remember { mutableStateOf<BlacklistEntry?>(null) }
    var del by remember { mutableStateOf<BlacklistEntry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var newNumber by remember { mutableStateOf("") }
    edit?.let { e -> BlacklistReasonDialog("Powód: " + PhoneUtils.pretty(e.number), e.reason, { Blacklist.put(ctx, e.number, it); edit = null }, { edit = null }) }
    del?.let { e ->
        AlertDialog(onDismissRequest = { del = null }, title = { Text("Usunąć ostrzeżenie?") }, text = { Text(PhoneUtils.pretty(e.number)) },
            confirmButton = { TextButton(onClick = { Blacklist.remove(ctx, e.number); del = null }) { Text("Usuń", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { del = null }) { Text("Anuluj") } })
    }
    if (adding) AlertDialog(
        onDismissRequest = { adding = false }, title = { Text("Dodaj numer") },
        text = { OutlinedTextField(newNumber, { newNumber = it }, label = { Text("Numer telefonu") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(enabled = PhoneUtils.normalize(newNumber) != null, onClick = {
            val n = newNumber; adding = false; newNumber = ""
            if (!Blacklist.isListed(ctx, n)) Blacklist.put(ctx, n, "")
            edit = Blacklist.get(ctx, n)
        }) { Text("Dalej") } },
        dismissButton = { TextButton(onClick = { adding = false }) { Text("Anuluj") } },
    )
    Scaffold(topBar = { GlassTopBar("Ostrzeżenia", { vm.screen.value = Screen.List }, "Numery, przy których pokaże się ostrzeżenie podczas połączenia",
        actions = { TextButton(onClick = { adding = true }) { Text("Dodaj numer") } }) }) { pad ->
        if (list.isEmpty()) Text("Brak ostrzeżeń. Numer dodasz z menu ⋮ przy zamówieniu albo przyciskiem „Dodaj numer”.",
            Modifier.padding(pad).padding(20.dp), style = MaterialTheme.typography.bodyLarge)
        else LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.number }) { e ->
                val name = remember(e.number) { pl.motak.zamowienia.call.CallOverlay.contactNameCached(e.number) }
                GlassPanel(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(PhoneUtils.pretty(e.number) + (name?.let { " • $it" } ?: ""), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(e.reason.ifBlank { "(bez opisu)" }, style = MaterialTheme.typography.bodyMedium, color = BlacklistRed)
                            if (e.addedAt > 0) Text("dodano " + java.time.Instant.ofEpochMilli(e.addedAt).atZone(java.time.ZoneId.systemDefault())
                                .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { edit = e }) { Icon(Icons.Default.Edit, "Edytuj powód") }
                        IconButton(onClick = { del = e }) { Icon(Icons.Default.Close, "Usuń ostrzeżenie") }
                    }
                }
            }
        }
    }
}
