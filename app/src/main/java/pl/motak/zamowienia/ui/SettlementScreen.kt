package pl.motak.zamowienia.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import pl.motak.zamowienia.data.Stats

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
    val work = remember(all, effSince) { Settlement.workLines(all, effSince) }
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
    // v1.61: wydatki i korekty saszetki
    var expAll by remember { mutableStateOf(Settlement.decodeExpenses(vm.prefs.settlementExpenses)) }
    fun saveExp(l: List<Settlement.Expense>) { expAll = l; vm.prefs.settlementExpenses = Settlement.encodeExpenses(l) }
    val ex = Settlement.since(expAll, effSince)
    val cash = lines.sumOf { it.amount }
    val expected = Settlement.balance(lines, ex)
    val counted = Settlement.countedTotal(counts)
    val anyCounted = counts.values.any { it > 0 }
    val text = Settlement.smsText(lines, if (anyCounted) counted else null, debtors, expenses = ex)
    var editExp by remember { mutableStateOf<Settlement.Expense?>(null) }
    var delExp by remember { mutableStateOf<Settlement.Expense?>(null) }
    var fixAsk by remember { mutableStateOf(false) }
    var simDialog by remember { mutableStateOf(false) }
    var number by remember { mutableStateOf(vm.prefs.settlementNumber) }

    var confirmSettled by remember { mutableStateOf(false) }
    fun finish(handed: Double? = null) {
        val now = System.currentTimeMillis()
        val h = Settlement.pruneHistory(history + Settlement.Entry(now, handed ?: expected, Settlement.settledText(lines, expected, handed, ex)), now)
        saveExp(expAll.filter { it.at > now - 60 * 86_400_000L })
        vm.prefs.settlementHistory = Settlement.encodeHistory(h); history = h
        vm.prefs.settlementSince = now; since = now
        counts.clear()
    }
    fun doSend(subId: Int) {
        val err = SmsSender.send(ctx, number.trim(), text, subId)
        if (err == null) { Toast.makeText(ctx, "SMS wysłany (saszetka nadal nierozliczona)", Toast.LENGTH_LONG).show() }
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
    if (confirmSettled) AlertDialog(
        onDismissRequest = { confirmSettled = false },
        title = { Text("Saszetka rozliczona?") },
        text = { Text("Oddano gotówkę: " + Settlement.fmtZl(if (anyCounted) counted else expected) + (if (anyCounted) " (oczekiwano " + Settlement.fmtZl(expected) + ")" else "") +
            ".\nZapiszę rozliczenie w historii, a „Razem między rozliczeniami” zacznie liczyć od zera.") },
        confirmButton = { TextButton(onClick = {
            confirmSettled = false
            val handed = if (anyCounted) counted else null
            // v1.67: najpierw uruchom aplikację SMS (numer z pola / Ustawień; brak → bez odbiorcy), dopiero potem zeruj
            val body = Settlement.settledSmsText(lines, expected, handed, ex, work)
            val num = pl.motak.zamowienia.data.SmsUri.recipient(number, vm.prefs.settlementNumber)
            if (num.isNotBlank()) vm.prefs.settlementNumber = num
            val uri = Uri.parse(pl.motak.zamowienia.data.SmsUri.smstoPlain(num))
            val intents = listOf(
                Intent(Intent.ACTION_SENDTO, uri),
                Intent(Intent.ACTION_VIEW, Uri.parse("sms:$num")),
            ).map { it.putExtra("sms_body", body).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            var lastErr: Throwable? = null
            val launched = intents.any { i ->
                runCatching { ctx.startActivity(i) }.onFailure { lastErr = it }.isSuccess
            }
            if (!launched) {
                val e = lastErr ?: IllegalStateException("brak aplikacji SMS")
                pl.motak.zamowienia.diag.DiagLog.error("Settlement", "SMS po rozliczeniu", e)
                pl.motak.zamowienia.diag.DiagLog.saveLastError(ctx, "SMS po rozliczeniu saszetki nie otworzył się", e)
                Toast.makeText(ctx, "Nie udało się otworzyć SMS: ${e.message}", Toast.LENGTH_LONG).show()
            } else if (num.isBlank()) {
                Toast.makeText(ctx, "Brak numeru do rozliczeń – wybierz odbiorcę w aplikacji SMS", Toast.LENGTH_LONG).show()
            }
            finish(handed)
            Toast.makeText(ctx, "Saszetka rozliczona", Toast.LENGTH_LONG).show()
        }) { Text("Rozliczona") } },
        dismissButton = { TextButton(onClick = { confirmSettled = false }) { Text("Anuluj") } },
    )

    editExp?.let { e0 ->
        var amount by remember(e0) { mutableStateOf(if (e0.amount > 0) Stats.fmtNum(e0.amount) else "") }
        var desc by remember(e0) { mutableStateOf(e0.desc) }
        val isNew = expAll.none { it.id == e0.id }
        AlertDialog(onDismissRequest = { editExp = null },
            title = { Text(if (isNew) "Nowy wydatek" else "Edytuj wydatek") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9) }, label = { Text("Kwota (zł)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(desc, { desc = it.take(60) }, label = { Text("Opis (np. paliwo, przegląd)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Data: " + java.time.Instant.ofEpochMilli(e0.at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy HH:mm")), style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton(onClick = {
                val v = amount.replace(',', '.').toDoubleOrNull()
                if (v == null || v <= 0) { Toast.makeText(ctx, "Podaj kwotę", Toast.LENGTH_SHORT).show(); return@TextButton }
                val e = e0.copy(amount = v, desc = desc.trim())
                saveExp(if (isNew) expAll + e else expAll.map { if (it.id == e.id) e else it }); editExp = null
            }) { Text("Zapisz") } },
            dismissButton = { Row {
                if (!isNew) TextButton(onClick = { editExp = null; delExp = e0 }) { Text("Usuń", color = LoadColors.red) }
                TextButton(onClick = { editExp = null }) { Text("Anuluj") }
            } })
    }
    delExp?.let { e ->
        AlertDialog(onDismissRequest = { delExp = null }, title = { Text(if (e.correction) "Usunąć korektę?" else "Usunąć wydatek?") },
            text = { Text(Settlement.expenseLine(e)) },
            confirmButton = { TextButton(onClick = { saveExp(expAll.filter { it.id != e.id }); delExp = null }) { Text("Usuń", color = LoadColors.red) } },
            dismissButton = { TextButton(onClick = { delExp = null }) { Text("Anuluj") } })
    }
    if (fixAsk) {
        var target by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { fixAsk = false }, title = { Text("Popraw kwotę w saszetce") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Teraz: " + Settlement.fmtZl(expected) + ". Wpisz, ile faktycznie jest w saszetce – różnica zapisze się jako korekta.")
                OutlinedTextField(target, { target = it.filter { c -> c.isDigit() || c == ',' || c == '.' || c == '-' }.take(10) }, label = { Text("Kwota w saszetce (zł)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it.take(60) }, label = { Text("Notatka (powód)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            } },
            confirmButton = { TextButton(onClick = {
                val v = target.replace(',', '.').toDoubleOrNull() ?: run { Toast.makeText(ctx, "Podaj kwotę", Toast.LENGTH_SHORT).show(); return@TextButton }
                val c = Settlement.correctionTo(v, expected, note.ifBlank { "korekta" }, System.currentTimeMillis())
                if (kotlin.math.abs(c.amount) >= 0.005) saveExp(expAll + c)
                fixAsk = false
            }) { Text("Zapisz") } },
            dismissButton = { TextButton(onClick = { fixAsk = false }) { Text("Anuluj") } })
    }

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
        onReset = { confirmSettled = true },
        header = { KasaEarnings(vm, all, prices, expected, since) },
        expensesCard = { ExpensesCard(cash, ex, expected,
            onAdd = { val now = System.currentTimeMillis(); editExp = Settlement.Expense(now, now, 0.0, "") },
            onEdit = { e -> if (e.correction) delExp = e else editExp = e }, onFix = { fixAsk = true }) },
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
    expensesCard: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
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
            expensesCard()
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
            Button(onClick = onSend, Modifier.fillMaxWidth()) { Text("Wyślij SMS") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpenSms, Modifier.fillMaxWidth()) { Text("Otwórz w aplikacji SMS") }
            }
            Button(onClick = onReset, Modifier.fillMaxWidth()) { Text("Saszetka rozliczona") }
            Text("SMS nie zeruje licznika. Gdy oddasz gotówkę, kliknij „Saszetka rozliczona” – otworzy się SMS z podsumowaniem rozliczenia (ten sam numer), a kolejne dni liczą się od zera.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (history.isNotEmpty()) {
                Text("Historia rozliczeń (30 dni)", style = MaterialTheme.typography.titleSmall)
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

/** v1.61: wydatki z saszetki i korekty – po dniach, sumy, przyciski. */
@Composable
fun ExpensesCard(cash: Double, ex: List<Settlement.Expense>, balance: Double, onAdd: () -> Unit, onEdit: (Settlement.Expense) -> Unit, onFix: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Wydatki i korekty", style = MaterialTheme.typography.titleSmall)
            if (ex.isEmpty()) Text("Brak wydatków od ostatniego rozliczenia", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ex.groupBy { Settlement.dayOf(it) }.toSortedMap().forEach { (d, l) ->
                Row(Modifier.padding(top = 6.dp)) {
                    Text(Settlement.dayLabel(d), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text(Settlement.fmtZl(l.sumOf { Settlement.effect(it) }), fontWeight = FontWeight.Medium)
                }
                l.forEach { e ->
                    Row(Modifier.fillMaxWidth().clickable { onEdit(e) }.padding(vertical = 4.dp)) {
                        Text((if (e.correction) "✎ Korekta" else "• " + e.desc.ifBlank { "wydatek" }) + if (e.correction && e.desc.isNotBlank()) " (${e.desc})" else "",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        val v = Settlement.effect(e)
                        Text((if (v > 0) "+" else "") + Settlement.fmtZl(v), color = if (v < 0) LoadColors.red else LoadColors.green)
                    }
                }
            }
            androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 6.dp))
            Row { Text("Gotówka z zamówień", Modifier.weight(1f)); Text(Settlement.fmtZl(cash)) }
            if (ex.isNotEmpty()) Row { Text("Wydatki i korekty razem", Modifier.weight(1f)); Text(Settlement.fmtZl(ex.sumOf { Settlement.effect(it) })) }
            Row { Text("W saszetce", Modifier.weight(1f), fontWeight = FontWeight.Bold); Text(Settlement.fmtZl(balance), fontWeight = FontWeight.Bold) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                Button(onClick = onAdd, Modifier.weight(1f)) { Text("Dodaj wydatek") }
                OutlinedButton(onClick = onFix, Modifier.weight(1f)) { Text("Popraw kwotę") }
            }
        }
    }
}
