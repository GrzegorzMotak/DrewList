package pl.motak.zamowienia.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.motak.zamowienia.call.SmsSender
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.isPayLater
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Settlement

@Composable
fun SettlementScreen(vm: MainViewModel) {
    val all by vm.repo.observeAll().collectAsStateWithLifecycle(emptyList())
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var since by remember { mutableStateOf(vm.prefs.settlementSince) }
    var history by remember { mutableStateOf(Settlement.pruneHistory(Settlement.decodeHistory(vm.prefs.settlementHistory), System.currentTimeMillis())) }
    val prices = Prices.from(vm.prefs)
    val effSince = if (since == 0L) System.currentTimeMillis() - 7 * 86_400_000L else since
    val lines = remember(all, effSince, p) { Settlement.cashLines(all, effSince, prices) }
    // zaległości: kto jest winien (nazwa z kontaktów, a gdy brak – numer / adres)
    val names = remember { mutableStateMapOf<Long, String>() }
    val debtOrders = remember(all) { all.filter { it.isCompleted && !it.deleted && !it.isCancelled && it.isPayLater } }
    androidx.compose.runtime.LaunchedEffect(debtOrders) {
        debtOrders.forEach { o ->
            if (names[o.localId] != null) return@forEach
            val ph = pl.motak.zamowienia.data.PhoneUtils.fromColumn(o.phones).firstOrNull()
            val n = ph?.let { vm.contactName(it) }
            names[o.localId] = n ?: ph?.let { pl.motak.zamowienia.data.PhoneUtils.pretty(it) } ?: pl.motak.zamowienia.data.NotesFields.address(o.notes)?.take(16) ?: "(bez nazwy)"
        }
    }
    val debtors = Settlement.arrears(debtOrders, prices) { names[it.localId] ?: "…" }
    val counts = remember { mutableStateMapOf<Int, Int>() }
    var coins by remember { mutableStateOf(false) }
    val expected = lines.sumOf { it.amount }
    val counted = Settlement.countedTotal(counts)
    val anyCounted = counts.values.any { it > 0 }
    val text = Settlement.smsText(lines, if (anyCounted) counted else null, debtors)
    var simDialog by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf(vm.prefs.settlementNumber) }

    fun finish() {
        val now = System.currentTimeMillis()
        val h = Settlement.pruneHistory(history + Settlement.Entry(now, expected, text), now)
        vm.prefs.settlementHistory = Settlement.encodeHistory(h); history = h
        vm.prefs.settlementSince = now; since = now
        counts.clear()
    }
    fun doSend(subId: Int) {
        val err = SmsSender.send(ctx, number.trim(), text, subId)
        if (err == null) { Toast.makeText(ctx, "SMS wysłany – rozliczenie zresetowane", Toast.LENGTH_LONG).show(); finish() }
        else Toast.makeText(ctx, "Błąd SMS: $err", Toast.LENGTH_LONG).show()
    }
    fun sendFlow() {
        if (number.isBlank()) { Toast.makeText(ctx, "Wpisz numer do rozliczeń", Toast.LENGTH_LONG).show(); return }
        vm.prefs.settlementNumber = number.trim()
        val sims = SmsSender.sims(ctx)
        val saved = vm.prefs.settlementSubId
        when {
            sims.size > 1 && sims.none { it.subscriptionId == saved } -> simDialog = true
            sims.size > 1 -> doSend(saved)
            else -> doSend(-1)
        }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.SEND_SMS] == true || SmsSender.canSend(ctx)) sendFlow()
        else Toast.makeText(ctx, "Brak zgody na SMS – użyj „Otwórz w aplikacji SMS”", Toast.LENGTH_LONG).show()
    }

    if (simDialog) {
        val sims = SmsSender.sims(ctx)
        AlertDialog(
            onDismissRequest = { simDialog = false },
            title = { Text("Z której karty SIM wysłać?") },
            text = { Column { sims.forEach { s -> TextButton(onClick = { vm.prefs.settlementSubId = s.subscriptionId; simDialog = false; doSend(s.subscriptionId) }) { Text(SmsSender.simLabel(s)) } }
                Text("Wybór zostanie zapamiętany (zmiana: Ustawienia → Rozliczenie).", style = MaterialTheme.typography.bodySmall) } },
            confirmButton = {}, dismissButton = { TextButton(onClick = { simDialog = false }) { Text("Anuluj") } },
        )
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Zresetować bez wysyłania SMS?") },
        text = { Text("Nowe rozliczenie zacznie się od teraz. Bieżąca kwota trafi do historii.") },
        confirmButton = { TextButton(onClick = { confirmReset = false; finish() }) { Text("Resetuj") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Anuluj") } },
    )

    SettlementContent(
        sinceMs = since, lines = lines, expected = expected, debtors = debtors, counts = counts, coins = coins, onCoins = { coins = it },
        number = number, onNumber = { number = it }, smsText = text, history = history,
        onBack = { vm.screen.value = Screen.List },
        onSend = {
            if (SmsSender.canSend(ctx)) sendFlow()
            else perm.launch(arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.READ_PHONE_STATE))
        },
        onOpenSms = {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + number.trim())).putExtra("sms_body", text)) }
        },
        onReset = { confirmReset = true },
        header = { KasaEarnings(vm, all, prices) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettlementContent(
    sinceMs: Long, lines: List<Settlement.Line>, expected: Double, debtors: List<Settlement.Debtor>,
    counts: MutableMap<Int, Int>, coins: Boolean, onCoins: (Boolean) -> Unit,
    number: String, onNumber: (String) -> Unit, smsText: String, history: List<Settlement.Entry>,
    onBack: () -> Unit, onSend: () -> Unit, onOpenSms: () -> Unit, onReset: () -> Unit,
    header: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    val counted = Settlement.countedTotal(counts)
    val anyCounted = counts.values.any { it > 0 }
    val diff = counted - expected
    Scaffold(topBar = {
        GlassTopBar("Kasa", onBack, "Zarobek, rozliczenie, zaległości")
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            header()
            Text("Rozliczenie", style = MaterialTheme.typography.titleLarge)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Powinno być w saszetce", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Settlement.fmtZl(expected), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(if (sinceMs == 0L) "od ostatnich 7 dni (jeszcze nie było rozliczenia)" else "od ostatniego rozliczenia: " +
                        java.time.Instant.ofEpochMilli(sinceMs).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy HH:mm")),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    lines.forEach { Text("${it.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("pl-PL"))} ${it.date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))}: ${Settlement.fmtZl(it.amount)} (${it.count} zam.)", style = MaterialTheme.typography.bodyMedium) }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Policz gotówkę – wpisz liczbę sztuk", style = MaterialTheme.typography.titleSmall)
                    (Settlement.NOTES + if (coins) Settlement.COINS else emptyList()).forEach { d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$d zł", Modifier.width(72.dp), style = MaterialTheme.typography.titleMedium)
                            Text("×", Modifier.padding(end = 8.dp))
                            OutlinedTextField(
                                value = (counts[d] ?: 0).takeIf { it > 0 }?.toString().orEmpty(),
                                onValueChange = { v -> counts[d] = v.filter { it.isDigit() }.take(4).toIntOrNull() ?: 0 },
                                singleLine = true, placeholder = { Text("0") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(110.dp),
                            )
                            Text(Settlement.fmtZl(d.toDouble() * (counts[d] ?: 0)), Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    TextButton(onClick = { onCoins(!coins) }) { Text(if (coins) "Ukryj monety" else "Dodaj monety (5, 2, 1 zł)") }
                    Row { Text("Policzono:", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium); Text(Settlement.fmtZl(counted), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    if (anyCounted) {
                        val ok = kotlin.math.abs(diff) < 0.005
                        Row {
                            Text(if (ok) "Zgadza się" else if (diff < 0) "Brakuje:" else "Nadwyżka:", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(if (ok) "✓" else Settlement.fmtZl(kotlin.math.abs(diff)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                color = if (ok) LoadColors.green else LoadColors.red)
                        }
                    }
                }
            }
            if (debtors.isNotEmpty()) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Zaległości: ${Settlement.fmtZl(debtors.sumOf { it.amount })} (${debtors.size} zam.)", style = MaterialTheme.typography.titleSmall)
                    debtors.sortedByDescending { it.amount }.forEach { Row { Text(it.who, Modifier.weight(1f)); Text(Settlement.fmtZl(it.amount)) } }
                }
            }
            OutlinedTextField(number, onNumber, label = { Text("Numer do rozliczeń (SMS)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Treść SMS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(smsText, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(onClick = onSend, Modifier.fillMaxWidth()) { Text("Wyślij SMS i zresetuj") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenSms, Modifier.weight(1f)) { Text("Otwórz w aplikacji SMS") }
                OutlinedButton(onClick = onReset, Modifier.weight(1f)) { Text("Resetuj bez SMS") }
            }
            if (history.isNotEmpty()) {
                Text("Historia (ostatnie 5 dni)", style = MaterialTheme.typography.titleSmall)
                history.forEach { e ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy HH:mm")) + " • " + Settlement.fmtZl(e.total), fontWeight = FontWeight.Medium)
                            Text(e.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
