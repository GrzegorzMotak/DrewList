package pl.motak.zamowienia.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AccountCircle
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
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Blacklist
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.TitleParts
import androidx.compose.foundation.shape.RoundedCornerShape
import pl.motak.zamowienia.data.Assortment
import pl.motak.zamowienia.data.Capacity
import pl.motak.zamowienia.data.OrderTitle
import pl.motak.zamowienia.data.PayMode
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.data.isPayLater
import pl.motak.zamowienia.data.isCancelled
import androidx.compose.material.icons.filled.Star
import java.time.Instant
import java.time.ZoneOffset

/** Stan formularza – wydzielony, żeby dało się go łatwo podglądać. */
class EditFormState(
    title: String = "", phone: String = "", notes: String = "", due: String? = null,
    done: Boolean = false, listId: String = "", address: String = "",
    assortment: Assortment = Assortment.DREWNO,
) {
    var assortment by mutableStateOf(assortment)
    var palQty by mutableStateOf("")
    /** Drewno: „drobno rąbane”. */
    var fine by mutableStateOf(false)
    /** Drewno: „grubo rąbane” (wyklucza „drobno rąbane”). */
    var coarse by mutableStateOf(false)
    /** Palety: "suche" / "mokre". */
    var dry by mutableStateOf("suche")
    var palScinki by mutableStateOf(false)
    /** v1.71: własny gatunek drewna na paletach (np. „olcha”); puste = zwykłe 25/33/mokre. */
    var woodKind by mutableStateOf("")
    var innerDesc by mutableStateOf("")
    var innerQty by mutableStateOf("")
    var innerUnit by mutableStateOf("")
    var vip by mutableStateOf(false)
    /** Opis VIP (np. „teść”), opcjonalny. */
    var vipDesc by mutableStateOf("")
    var vipColor by mutableStateOf(pl.motak.zamowienia.data.VipColor.ORANGE)
    /** Ostrzeżenie o kliencie (tekst); puste = brak. */
    var warning by mutableStateOf("")
    /** Notatka tylko do tego zamówienia (ukryta linia „Notatka:”); nie przechodzi do historii ani nowych zamówień. */
    var note by mutableStateOf("")
    /** Odległość od bazy (km) do zapisu w ukrytej linii „Km:”. */
    var km by mutableStateOf<Int?>(null)
    /** Cena własna = całkowita kwota zamówienia (zł); puste = cena domyślna z Ustawień. */
    var price by mutableStateOf("")
    var payMode by mutableStateOf(PayMode.CASH)
    /** Dostawa (transport), zł – doliczana do kwoty zamówienia; puste = brak. */
    var delivery by mutableStateOf("")
    /** Wybrane auto; null = domyślne z Ustawień. */
    var vehicle by mutableStateOf<pl.motak.zamowienia.data.DeliveryCar?>(null)
    /** Dokument: null = brak, paragon albo faktura (+ NIP i firma). */
    var docKind by mutableStateOf<pl.motak.zamowienia.data.DocKind?>(null)
    var nip by mutableStateOf("")
    var firma by mutableStateOf("")
    val nipOk: Boolean get() = docKind != pl.motak.zamowienia.data.DocKind.INVOICE || nip.isBlank() || pl.motak.zamowienia.data.Nip.isValid(nip)
    fun docInfo(): pl.motak.zamowienia.data.DocInfo? = docKind?.let { k ->
        pl.motak.zamowienia.data.DocInfo(k, pl.motak.zamowienia.data.Nip.digits(nip).takeIf { it.isNotEmpty() }, firma.trim().ifEmpty { null })
    }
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
    var cancelled by mutableStateOf(false)
    var starred by mutableStateOf(false)

    init { setTitle(title) }

    /** Rozbija tytuł na przyciski (5mp/10mp, 25cm/33cm) albo "Inne". */
    fun setTitle(t: String, a: Assortment = assortment) {
        assortment = a
        val ot = OrderTitle.parse(t, a)
        palQty = ot.palQty; fine = ot.fine; coarse = ot.coarse; dry = ot.dry.ifBlank { "suche" }; palScinki = ot.palScinki; woodKind = ot.woodKind; innerDesc = ot.desc; innerQty = ot.qty; innerUnit = ot.unit
        val p = TitleParts(ot.amount, ot.length)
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

    fun setLength(l: String) {
        when {
            l in TitleParts.LENGTHS -> { lengthChoice = l; lengthCustom = "" }
            l.isNotBlank() -> { lengthChoice = TitleParts.OTHER; lengthCustom = l }
        }
    }

    val amount: String get() = if (amountChoice == TitleParts.OTHER) TitleParts.normalizeAmount(amountCustom) else amountChoice
    val length: String get() = if (lengthChoice == TitleParts.OTHER) TitleParts.normalizeLength(lengthCustom) else lengthChoice
    val title: String get() = OrderTitle(assortment, amount, length, palQty, innerDesc, innerQty, innerUnit, fine, dry, coarse = coarse, palScinki = palScinki, woodKind = woodKind).title
}

@Composable
fun EditOrderScreen(vm: MainViewModel, id: Long?, initialPhone: String?, initialList: String? = null) {
    val p by vm.prefsState.collectAsStateWithLifecycle()
    var loaded by remember { mutableStateOf<Order?>(null) }
    var ready by remember { mutableStateOf(id == null) }
    val form = rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(
        save = { listOf(it.title, it.phone, it.notes, it.due ?: "", it.done.toString(), it.listId, it.address, it.assortment.name, it.vip.toString(), it.price, it.payMode.name, it.docKind?.key ?: "", it.nip, it.firma, it.delivery, it.vehicle?.key ?: "", it.warning, it.vipDesc, it.vipColor.key, it.note) }, // title -> setTitle
        restore = {
            EditFormState(it[0], it[1], it[2], it[3].ifBlank { null }, it[4].toBoolean(), it[5], it[6], Assortment.valueOf(it[7])).also { f ->
                f.vip = it[8].toBoolean(); f.price = it[9]; f.payMode = PayMode.valueOf(it[10]); f.docKind = pl.motak.zamowienia.data.DocKind.of(it[11]); f.nip = it[12]; f.firma = it[13]; f.delivery = it[14]; f.vehicle = pl.motak.zamowienia.data.DeliveryCar.of(it[15]); f.warning = it[16]; f.vipDesc = it[17]; f.vipColor = pl.motak.zamowienia.data.VipColor.orDefault(it[18]); f.note = it.getOrNull(19).orEmpty()
            }
        }
    )) {
        EditFormState(phone = initialPhone?.let { PhoneUtils.pretty(it) } ?: "", listId = initialList ?: p.defaultList ?: "")
    }

    var instDialog by remember { mutableStateOf(false) }
    loaded?.let { o ->
        if (instDialog) InstallmentDialog(Stats.amount(o, pl.motak.zamowienia.data.Prices.from(vm.prefs)), o.notes, { a, c, n ->
            instDialog = false
            vm.addInstallment(o, a, c, n) { upd ->
                loaded = upd
                if (!NotesFields.isPayLater(upd.notes) && form.payMode == PayMode.LATER) form.payMode = PayMode.CASH
            }
        }, { instDialog = false })
    }

    // v1.68: magazyn palet – ostrzeżenie (nie blokuje), gdy po tym zamówieniu stan spadnie poniżej zera
    val whCtx = androidx.compose.ui.platform.LocalContext.current
    val whOpen by vm.allOpen.collectAsStateWithLifecycle()
    val whDone by vm.allDone.collectAsStateWithLifecycle()
    val whVer by pl.motak.zamowienia.data.Warehouse.version.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { pl.motak.zamowienia.data.Warehouse.ensureLedger(whCtx) }
    val whStock = remember(whVer) { pl.motak.zamowienia.data.Warehouse.load(whCtx) }
    // v1.69: wolne palety na kafelkach długości (bez tego zamówienia przy edycji)
    val warehouseAvail = remember(whOpen, whDone, whStock, loaded, whVer) {
        pl.motak.zamowienia.data.Warehouse.availableForForm(whCtx, whOpen + whDone, loaded)
    }
    val whTitle = form.title
    val warehouseHint = remember(warehouseAvail, whStock, whTitle, form.assortment) {
        if (form.assortment != Assortment.PALETY) null
        else pl.motak.zamowienia.data.Warehouse.previewFromAvailable(warehouseAvail, whStock, whTitle)?.let { (sid, left) ->
            if (left < 0) "⚠ Magazyn: brak palet ${sid.short} – po tym zamówieniu stan ${pl.motak.zamowienia.data.Warehouse.fmt(left)} pal"
            else "Magazyn: po tym zamówieniu zostanie ${pl.motak.zamowienia.data.Warehouse.fmt(left)} pal ${sid.short}"
        }
    }

    LaunchedEffect(id) {
        if (id != null) {
            vm.repo.get(id)?.let { o ->
                loaded = o
                form.setTitle(o.title, Assortment.of(o.title, o.notes))
                form.vip = NotesFields.isVip(o.notes)
                form.vipDesc = NotesFields.vipDesc(o.notes).orEmpty(); form.vipColor = NotesFields.vipColor(o.notes)
                form.note = if (o.isCompleted) "" else NotesFields.note(o.notes).orEmpty()
                form.warning = Blacklist.forNumbers(vm.getApplication<android.app.Application>(), PhoneUtils.fromColumn(o.phones).ifEmpty { PhoneUtils.extractAll(o.notes) })?.reason
                    ?: NotesFields.warning(o.notes).orEmpty()
                form.km = NotesFields.km(o.notes)
                form.price = NotesFields.price(o.notes)?.let { Stats.fmtNum(it).replace(" ", "") } ?: ""
                form.address = NotesFields.explicitAddress(o.notes).orEmpty()
                form.cancelled = o.isCompleted && NotesFields.isCancelled(o.notes)
                form.starred = o.starred
                form.payMode = NotesFields.payMode(o.notes)
                form.delivery = NotesFields.delivery(o.notes)?.let { Stats.compactNum(Stats.fmtNum(it)) } ?: ""
                form.vehicle = NotesFields.vehicle(o.notes)
                NotesFields.doc(o.notes).let { d -> form.docKind = d?.kind; form.nip = d?.nip?.let { pl.motak.zamowienia.data.Nip.format(it) }.orEmpty(); form.firma = d?.firma.orEmpty() }
                form.notes = NotesFields.withoutExtra(NotesFields.withoutPayLines(NotesFields.withoutStarLine(NotesFields.withoutMeta(NotesFields.withoutStatusLine(NotesFields.withoutAddressLine(o.notes)))))); form.due = o.due; form.done = o.isCompleted; form.listId = o.listId
                form.phone = PhoneUtils.fromColumn(o.phones).ifEmpty { PhoneUtils.extractAll(o.notes) }.joinToString(", ") { PhoneUtils.pretty(it) }
            }
            ready = true
        }
    }

    val allOpen by vm.allOpen.collectAsStateWithLifecycle()
    // dojazd: odległość od bazy do wpisanego adresu (z opóźnieniem; offline / błąd = po cichu bez chipa)
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val dojPrefs = remember { pl.motak.zamowienia.data.Prefs(ctx) }
    var dist by remember { mutableStateOf<pl.motak.zamowienia.data.DistResult?>(null) }
    var loadedAddress by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ready) { if (ready && loadedAddress == null) loadedAddress = form.address }
    LaunchedEffect(form.address, ready) {
        if (!ready) return@LaunchedEffect
        val a = form.address.trim()
        dist = null
        if (a != loadedAddress?.trim()) form.km = null
        if (a.length < 6) return@LaunchedEffect
        kotlinx.coroutines.delay(900)
        val svc = pl.motak.zamowienia.data.DistanceFactory.create(ctx, dojPrefs)
        val r = svc.cached(a) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { svc.lookup(a) }
        dist = r
        if (r != null) form.km = pl.motak.zamowienia.data.Dojazd.kmInt(r.km)
    }
    val defVehicle = remember { pl.motak.zamowienia.data.DeliveryCar.of(dojPrefs.defaultVehicle) ?: pl.motak.zamowienia.data.DeliveryCar.SMALL }
    val feeCar = pl.motak.zamowienia.data.Dojazd.feeCar(Capacity.mpOf(form.title), form.vehicle ?: defVehicle)
    val distFee = dist?.let { pl.motak.zamowienia.data.Dojazd.feeFor(it.km, pl.motak.zamowienia.data.Dojazd.parseTiers(dojPrefs.distTiersFor(feeCar))) }
    val deliveryProposal = dist?.let { pl.motak.zamowienia.data.Dojazd.proposalLabel(distFee, feeCar, it.km) }
    // stały klient: karta historii / ostrzeżenie (bez auto-uzupełniania zamówienia – usunięte w v1.66)
    var client by remember { mutableStateOf<ClientSuggestion?>(null) }
    var autoClientFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var warnFilledFor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(form.phone, ready) {
        if (id != null || !ready) return@LaunchedEffect
        val n = PhoneUtils.splitNumbers(form.phone).firstOrNull()
        if (n == null) { client = null; return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        val h = vm.clientHistory(n)?.takeIf { !it.isEmpty }
        val name = vm.contactName(n)
        // VIP / dokument / ostrzeżenie – tylko do pustych pól (nie asortyment, ilość, adres)
        if (h != null && autoClientFor != n) {
            autoClientFor = n
            val latest = h.entries.firstOrNull { it.kind != pl.motak.zamowienia.data.HistoryEntry.Kind.CANCELLED } ?: h.entries.firstOrNull()
            if (latest != null) {
                if (latest.vip && !form.vip) form.vip = true
                if (form.vip && form.vipDesc.isBlank()) h.entries.firstOrNull { it.vip && it.vipDesc != null }?.vipDesc?.let { form.vipDesc = it }
                if (form.vip && form.vipColor == pl.motak.zamowienia.data.VipColor.ORANGE) h.entries.firstOrNull { it.vip }?.let { form.vipColor = it.vipColor }
                val d = h.entries.firstOrNull { it.doc != null }?.doc
                if (d != null && form.docKind == null && form.nip.isBlank() && form.firma.isBlank()) {
                    form.docKind = d.kind; form.nip = d.nip?.let { pl.motak.zamowienia.data.Nip.format(it) }.orEmpty(); form.firma = d.firma.orEmpty()
                }
            }
            h.entries.firstNotNullOfOrNull { it.warning }?.let { w ->
                val app = vm.getApplication<android.app.Application>()
                if (!Blacklist.isListed(app, n)) Blacklist.putLocal(app, pl.motak.zamowienia.data.PhoneUtils.normalize(n) ?: n, w)
            }
        }
        if (warnFilledFor != n) {
            warnFilledFor = n
            val w = Blacklist.get(vm.getApplication<android.app.Application>(), n)?.reason ?: h?.entries?.firstNotNullOfOrNull { it.warning }
            if (!w.isNullOrBlank() && form.warning.isBlank()) form.warning = w
        }
        client = if (h == null && name == null && !Blacklist.isListed(vm.getApplication<android.app.Application>(), n)) null else ClientSuggestion(name, h, n)
    }

    // v1.66: wspólna baza dokumentów + podpowiedzi telefonów/adresów (po imieniu)
    // v1.87: podpowiedzi adresu po numerze liczone z zamówień (allOpen+allDone), poza UI, przy zmianie telefonu
    var orderDocs by remember { mutableStateOf<List<pl.motak.zamowienia.data.NameMatch.Doc>?>(null) }
    var phoneAddrSugg by remember { mutableStateOf<List<String>>(emptyList()) }
    var nameSugg by remember { mutableStateOf(pl.motak.zamowienia.data.NameMatch.Result(emptyList(), emptyList())) }
    suspend fun loadDocs(): List<pl.motak.zamowienia.data.NameMatch.Doc> =
        orderDocs ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            pl.motak.zamowienia.data.AppDatabase.get(vm.getApplication<android.app.Application>()).orders().all()
                .map { pl.motak.zamowienia.data.NameMatch.docOf(it) }
        }.also { orderDocs = it }

    val histOrders = remember(whOpen, whDone) { whOpen + whDone }
    LaunchedEffect(form.phone, histOrders, id, ready) {
        if (!ready) return@LaunchedEffect
        if (PhoneUtils.splitNumbers(form.phone).isEmpty()) { phoneAddrSugg = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(300)
        phoneAddrSugg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            pl.motak.zamowienia.data.AddressSuggestions.fromOrders(histOrders, form.phone, excludeLocalId = id)
        }
    }

    LaunchedEffect(form.notes, form.innerDesc, form.note, form.title, ready) {
        if (!ready) return@LaunchedEffect
        val q = listOf(form.notes, form.innerDesc, form.note, form.title).joinToString(" ")
        if (pl.motak.zamowienia.data.NameMatch.tokens(q).isEmpty()) {
            nameSugg = pl.motak.zamowienia.data.NameMatch.Result(emptyList(), emptyList()); return@LaunchedEffect
        }
        kotlinx.coroutines.delay(350)
        val docs = loadDocs()
        nameSugg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            pl.motak.zamowienia.data.NameMatch.match(q, docs, excludeLocalId = id, max = 3)
        }
    }

    EditOrderContent(
        isNew = id == null,
        lastIncomingNumber = vm.prefs.lastIncomingNumber,
        addressSuggestions = nameSugg.addresses.distinctBy { pl.motak.zamowienia.data.NameMatch.fold(it.trim()) }.take(3),
        phoneAddressSuggestions = phoneAddrSugg,
        phoneSuggestions = nameSugg.phones.take(3),
        client = client,
        allOrders = allOpen, excludeId = id, onToggleWorkingDay = { vm.toggleWorkingDay(it) },
        distText = dist?.let { d -> pl.motak.zamowienia.data.Dojazd.chipText(d.km, d.approx, distFee!!) },
        deliveryProposal = deliveryProposal,
        onInsertDelivery = { form.delivery = pl.motak.zamowienia.data.Dojazd.deliveryText(distFee) },
        defaultVehicle = defVehicle, vehicleWarn = remember { dojPrefs.vehicleWarn },
        ready = ready,
        form = form,
        prefs = p,
        canChooseList = loaded?.remoteId == null,
        canDelete = loaded != null,
        createdText = loaded?.let { o ->
            (NotesFields.created(o.notes) ?: o.createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() })?.let { NotesFields.formatStamp(it) }
        },
        completedText = loaded?.takeIf { it.isCompleted && form.done }?.let { o ->
            (NotesFields.completed(o.notes) ?: o.completedAt?.let { runCatching { Instant.parse(it) }.getOrNull() })?.let { NotesFields.formatStamp(it) }
        },
        warehouseHint = warehouseHint,
        warehouseAvail = warehouseAvail,
        installmentSummary = loaded?.let { o -> pl.motak.zamowienia.data.Installments.summary(Stats.amount(o, pl.motak.zamowienia.data.Prices.from(vm.prefs)), o.notes) },
        installmentHistory = loaded?.let { o -> pl.motak.zamowienia.data.Installments.list(o.notes).map { pl.motak.zamowienia.data.Installments.historyLine(it) } }.orEmpty(),
        onInstallment = loaded?.takeIf { o -> o.isCompleted && !o.isCancelled && (o.isPayLater || form.payMode == PayMode.LATER || pl.motak.zamowienia.data.Installments.list(o.notes).isNotEmpty()) }?.let { { instDialog = true } },
        onBack = { vm.closeEdit() },
        onDelete = { loaded?.let { vm.delete(it) } },
        onCancelOrder = { c ->
            // zapisuje też bieżące zmiany formularza
            form.cancelled = c; form.done = c
            val base = loaded ?: return@EditOrderContent
            vm.setCancelled(
                base.copy(
                    title = form.title.trim(),
                    notes = NotesFields.applyPayMode(base.notes, NotesFields.copyMeta(base.notes, NotesFields.withAddress(NotesFields.withExtra(form.notes.trim(), form.vip, form.price, form.assortment == Assortment.INNE, form.km, form.docInfo(), form.delivery.takeIf { it.isNotBlank() }, form.vehicle ?: defVehicle.takeIf { form.delivery.isNotBlank() }, vipDesc = form.vipDesc, vipColor = form.vipColor, note = form.note.takeIf { !form.done }), form.address)), form.payMode),
                    due = form.due,
                    starred = form.starred,
                    listId = if (base.remoteId == null) form.listId else base.listId,
                ).let { o -> form.phone.takeIf { it.isNotBlank() }?.let { o.copy(notes = vm.repo.notesWithPhone(o.notes, it)) } ?: o },
                c, close = true,
            )
        },
        onSave = {
            val base = loaded ?: Order()
            vm.save(
                base.copy(
                    title = form.title.trim(),
                    notes = NotesFields.applyPayMode(base.notes, NotesFields.copyMeta(base.notes,
                        NotesFields.withCancelled(NotesFields.withAddress(NotesFields.withExtra(form.notes.trim(), form.vip, form.price, form.assortment == Assortment.INNE, form.km, form.docInfo(), form.delivery.takeIf { it.isNotBlank() }, form.vehicle ?: defVehicle.takeIf { form.delivery.isNotBlank() }, vipDesc = form.vipDesc, vipColor = form.vipColor, note = form.note.takeIf { !form.done }), form.address), form.cancelled && form.done)), form.payMode),
                    due = form.due,
                    status = if (form.done) Order.STATUS_DONE else Order.STATUS_OPEN,
                    starred = form.starred,
                    listId = if (base.remoteId == null) form.listId else base.listId,
                ),
                form.phone.takeIf { it.isNotBlank() },
                warning = form.warning,
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EditOrderContent(
    isNew: Boolean, ready: Boolean, form: EditFormState, prefs: PrefsState,
    canChooseList: Boolean, canDelete: Boolean,
    onBack: () -> Unit, onDelete: () -> Unit, onSave: () -> Unit,
    onCancelOrder: (Boolean) -> Unit = {},
    createdText: String? = null, completedText: String? = null,
    client: ClientSuggestion? = null,
    distText: String? = null, canAddSurcharge: Boolean = false, onAddSurcharge: () -> Unit = {},
    deliveryProposal: String? = null, onInsertDelivery: () -> Unit = {},
    defaultVehicle: pl.motak.zamowienia.data.DeliveryCar = pl.motak.zamowienia.data.DeliveryCar.SMALL, vehicleWarn: Boolean = true,
    allOrders: List<Order> = emptyList(), excludeId: Long? = null, onToggleWorkingDay: (java.time.LocalDate) -> Unit = {},
    addressSuggestions: List<String> = emptyList(),
    phoneAddressSuggestions: List<String> = emptyList(),
    phoneSuggestions: List<pl.motak.zamowienia.data.NameMatch.Phone> = emptyList(),
    lastIncomingNumber: String? = null,
    warehouseHint: String? = null,
    warehouseAvail: Map<pl.motak.zamowienia.data.StockId, Double?>? = null,
    installmentSummary: String? = null, installmentHistory: List<String> = emptyList(), onInstallment: (() -> Unit)? = null,
) {
    var offDayWarning by remember { mutableStateOf<String?>(null) }
    var showDate by remember { mutableStateOf(false) }
    var confirmCancel by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            GlassTopBar(
                if (isNew) "Nowe zamówienie" else "Edycja zamówienia", onBack,
                actions = {
                    StarButton(form.starred) { form.starred = !form.starred }
                    if (canDelete) {
                        var menu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Więcej") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (!(form.cancelled && form.done)) {
                                    DropdownMenuItem(
                                        text = { Text(if (form.done) "Przywróć do realizacji" else "Oznacz jako zrealizowane") },
                                        leadingIcon = { Icon(if (form.done) Icons.Default.Refresh else Icons.Default.Check, null) },
                                        onClick = { menu = false; form.done = !form.done })
                                    DropdownMenuItem(
                                        text = { Text("Zrezygnował", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Default.Close, null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = { menu = false; confirmCancel = true })
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("Cofnij rezygnację") },
                                        leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                        onClick = { menu = false; onCancelOrder(false) })
                                }
                                androidx.compose.material3.HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Usuń", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = { menu = false; confirmDelete = true })
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 0.dp, shadowElevation = 0.dp) {
                Column(Modifier.navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    if (!prefs.signedIn) {
                        Text("Zapisze się lokalnie i trafi do Google Tasks po zalogowaniu.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Button(
                        onClick = {
                            val d = Format.dueDate(form.due)
                            val warn = if (d != null && !form.done) pl.motak.zamowienia.data.Holidays.warning(d, prefs.isWorking(d), prefs.holidayName(d)) else null
                            if (warn != null) offDayWarning = warn else onSave()
                        },
                        enabled = form.title.isNotBlank() && form.nipOk,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                            containerColor = pc(LocalAppPalette.current.accent), contentColor = pc(LocalAppPalette.current.onAccent)),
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
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // podgląd tytułu (na żywo)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    form.title.ifBlank { "Wybierz ilość i długość" },
                    style = if (form.title.isBlank()) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = if (form.title.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!isNew) StatusBadge(form.done, cancelled = form.cancelled && form.done)
            }
            AssortmentPicker(form.assortment) { form.assortment = it }
            if (form.assortment == Assortment.DREWNO || form.assortment == Assortment.SCINKI) ChoiceRowWithField(
                TitleParts.AMOUNTS, form.amountChoice, if (form.amountChoice == TitleParts.OTHER) form.amountCustom else "", "mp",
                onSelect = { form.amountChoice = it; form.amountCustom = "" },
                onCustom = { v -> form.amountCustom = v; form.amountChoice = if (v.isBlank()) "" else TitleParts.OTHER },
                height = 48.dp,
            )
            if (form.assortment == Assortment.PALETY) {
                PalletQtyPicker(form.palQty) { form.palQty = it }
            }
            if (form.assortment == Assortment.INNE) {
                OutlinedTextField(
                    form.innerDesc, { form.innerDesc = it }, Modifier.fillMaxWidth(),
                    label = { Text("Opis (co zamawia)") }, minLines = 1, maxLines = 3, shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(form.innerQty, { form.innerQty = it }, Modifier.weight(1f), label = { Text("Ilość") },
                        singleLine = true, shape = MaterialTheme.shapes.small, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(form.innerUnit, { form.innerUnit = it }, Modifier.weight(1f), label = { Text("Jednostka") },
                        singleLine = true, shape = MaterialTheme.shapes.small)
                }
            }
            val whRed = MaterialTheme.colorScheme.error
            val whColor: (Double?) -> androidx.compose.ui.graphics.Color? = { a ->
                when (a?.let { pl.motak.zamowienia.data.Warehouse.level(it) }) {
                    2 -> whRed
                    1 -> VipOrange
                    else -> null
                }
            }
            // długość drewna (mp); palety mają własną listę po Suche/Mokre
            if (form.assortment == Assortment.DREWNO) ChoiceRowWithField(
                TitleParts.LENGTHS, form.lengthChoice, if (form.lengthChoice == TitleParts.OTHER) form.lengthCustom else "", "cm",
                onSelect = { form.lengthChoice = it; form.lengthCustom = ""; form.woodKind = "" },
                onCustom = { v -> form.lengthCustom = v; form.lengthChoice = if (v.isBlank()) "" else TitleParts.OTHER; if (v.isNotBlank()) form.woodKind = "" },
                height = 48.dp,
            )
            if (form.assortment == Assortment.DREWNO) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilterChip(
                    selected = form.fine, onClick = { form.fine = !form.fine; if (form.fine) form.coarse = false },
                    label = { Text("Drobno rąbane") }, modifier = Modifier.weight(1f).height(48.dp),
                    leadingIcon = if (form.fine) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null,
                )
                androidx.compose.material3.FilterChip(
                    selected = form.coarse, onClick = { form.coarse = !form.coarse; if (form.coarse) form.fine = false },
                    label = { Text("Grubo rąbane") }, modifier = Modifier.weight(1f).height(48.dp),
                    leadingIcon = if (form.coarse) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) } } else null,
                )
            }
            if (form.assortment == Assortment.PALETY) {
                Text("Rodzaj", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("suche" to "Suche", "mokre" to "Mokre").forEach { (k, l) ->
                        androidx.compose.material3.FilterChip(
                            selected = form.dry == k,
                            onClick = {
                                if (form.dry != k) {
                                    form.dry = k
                                    form.woodKind = ""
                                    form.palScinki = false
                                    form.lengthChoice = ""; form.lengthCustom = ""
                                } else form.dry = k
                            },
                            label = { Text(l, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                            modifier = Modifier.weight(1f).height(48.dp),
                        )
                    }
                }
                val wet = form.dry == "mokre"
                val known = warehouseAvail?.keys?.mapNotNull { (it as? pl.motak.zamowienia.data.StockId.Wood)?.norm }?.toSet().orEmpty()
                val currentId = pl.motak.zamowienia.data.Warehouse.stockId(form.title, known)
                val palChoices = remember(warehouseAvail, wet, currentId) {
                    pl.motak.zamowienia.data.Warehouse.palletChoices(warehouseAvail.orEmpty(), wet, currentId)
                }
                Text("Dostępne w magazynie", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (palChoices.isEmpty()) {
                    Text("Brak stanu", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val countFallback = MaterialTheme.colorScheme.onSurfaceVariant
                    PalletStockGrid(
                        choices = palChoices,
                        selectedKey = currentId?.key,
                        countColor = { a -> whColor(a) ?: countFallback },
                        onToggle = { ch, sel ->
                            if (sel) {
                                form.woodKind = ""
                                form.palScinki = false
                                form.lengthChoice = ""; form.lengthCustom = ""
                            } else {
                                form.woodKind = ch.woodKind
                                form.palScinki = ch.scinki
                                form.dry = if (ch.wet) "mokre" else "suche"
                                if (ch.length.isNotBlank()) form.setLength(ch.length)
                                else { form.lengthChoice = ""; form.lengthCustom = "" }
                                form.fine = false; form.coarse = false
                                if (form.palQty.isBlank()) form.palQty = "1"
                            }
                        },
                    )
                }
            }
            if (form.assortment == Assortment.PALETY) warehouseHint?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                    color = if (it.startsWith("⚠")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(2.dp))
            MultiRowField(
                value = form.phone, onValue = { form.phone = it }, sep = ",", joiner = ", ", max = 4,
                label = { n -> if (n == 0) "Telefon" else "Telefon ${n + 1}" },
                icon = Icons.Default.Phone, addDescription = "Dodaj kolejny numer",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            if (isNew && PhoneUtils.normalize(lastIncomingNumber) != null) {
                TextButton(onClick = {
                    form.phone = PhoneUtils.withLastIncoming(form.phone, lastIncomingNumber)
                }) { Text("Ostatnie połączenie: " + PhoneUtils.pretty(lastIncomingNumber)) }
            }
            // v1.66: numery klientów pasujących do imienia / nazwiska – chipy pod polem telefonu
            val curPh = PhoneUtils.splitNumbers(form.phone).mapNotNull { PhoneUtils.normalize(it) }
            val phSugg = phoneSuggestions.filter { (PhoneUtils.normalize(it.phone) ?: it.phone) !in curPh }.take(3)
            if (phSugg.isNotEmpty() && curPh.size < 4) {
                Text("Klient o tym nazwisku:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    phSugg.forEach { p ->
                        androidx.compose.material3.SuggestionChip(onClick = {
                            val typed = PhoneUtils.splitNumbers(form.phone)
                            form.phone = (typed + p.phone).take(4).joinToString(", ") { PhoneUtils.pretty(it) }
                        }, label = { Text(PhoneUtils.pretty(p.phone) + "  •  " + p.label, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                            icon = { Icon(Icons.Default.Phone, null, Modifier.size(16.dp)) })
                    }
                }
            }
            client?.let { ClientSuggestionCard(it) }
            val derived = if (form.address.isBlank()) NotesFields.address(form.notes) else null
            MultiRowField(
                value = form.address, onValue = { form.address = it }, sep = NotesFields.ADDR_SEP, joiner = NotesFields.ADDR_SEP, max = 4,
                label = { n -> if (n == 0) "Adres" else "Adres ${n + 1}" },
                icon = Icons.Default.LocationOn, addDescription = "Dodaj kolejny adres",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                supporting = { null },
                placeholder = { n -> if (n == 0) derived?.let { "z uwag: $it" } else null },
            )
            val phoneVisible = remember(phoneAddressSuggestions, form.address) {
                pl.motak.zamowienia.data.AddressSuggestions.visible(phoneAddressSuggestions, form.address)
            }
            if (phoneVisible.isNotEmpty()) {
                val shape = MaterialTheme.shapes.small
                Column(
                    Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp)
                        .clip(shape)
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, shape),
                ) {
                    phoneVisible.forEachIndexed { i, a ->
                        if (i > 0) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            a,
                            Modifier.fillMaxWidth().clickable {
                                form.address = pl.motak.zamowienia.data.AddressSuggestions.applyToMain(form.address, a)
                            }.padding(horizontal = 16.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            // v1.66: poprzednie adresy (po nazwisku) – chipy pod polem adresu
            val curAddrs = NotesFields.splitAddresses(form.address).map { pl.motak.zamowienia.data.NameMatch.fold(it.trim()) }
            val phoneKeys = phoneAddressSuggestions.map { pl.motak.zamowienia.data.AddressSuggestions.addressKey(it) }.toSet()
            val sugg = addressSuggestions.filter {
                val k = pl.motak.zamowienia.data.NameMatch.fold(it.trim())
                k !in curAddrs && pl.motak.zamowienia.data.AddressSuggestions.addressKey(it) !in phoneKeys
            }.take(3)
            if (sugg.isNotEmpty() && NotesFields.splitAddresses(form.address).size < 4) {
                Text("Adresy klienta:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    sugg.forEach { a ->
                        androidx.compose.material3.SuggestionChip(onClick = {
                            // nic nie nadpisuje: pierwsze wolne miejsce (puste pole → adres podstawowy, inaczej kolejny adres)
                            val cur = NotesFields.splitAddresses(form.address)
                            if (cur.size < 4) form.address = NotesFields.joinAddresses(cur + a)
                        }, label = { Text(a, maxLines = 2) }, icon = { Icon(Icons.Default.LocationOn, null, Modifier.size(16.dp)) })
                    }
                }
            }
            if (distText != null) {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.material3.AssistChip(onClick = {}, label = { Text(distText) },
                        leadingIcon = { Icon(Icons.Default.LocationOn, null, Modifier.size(18.dp)) })
                    if (canAddSurcharge) androidx.compose.material3.TextButton(onClick = onAddSurcharge) { Text("Dodaj dopłatę do ceny") }
                }
            }
            OutlinedTextField(
                form.notes, { form.notes = it }, Modifier.fillMaxWidth(),
                label = { Text("Uwagi") },
                leadingIcon = { Icon(Icons.Default.Info, null) },
                minLines = 1, maxLines = 4, shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            DueChips(form.due, onSet = { form.due = it }, onPick = { showDate = true })
            // najbliższa wolna data (limit mp na dzień, dni pracy)
            val newMp = Capacity.mpOf(form.title)
            val free = remember(allOrders, newMp, excludeId, prefs.dailyLimit, prefs.workDays, prefs.dayOverrides) {
                Capacity.firstFree(allOrders, newMp, prefs.limit, excludeId = excludeId, working = { prefs.isWorking(it) })
            }
            free?.let { f ->
                androidx.compose.material3.AssistChip(
                    onClick = { form.due = Format.dueToRfc(f.date) },
                    label = { Text("Wolny termin: ${DateLabels.short(f.date)} (zajęte ${Stats.fmtNum(f.used)}/${Stats.fmtNum(prefs.limit)} mp)") },
                    leadingIcon = { LoadDot(LoadColors.of(f.used + newMp, prefs.limit, true)) },
                )
            }
            val est = remember(form.title, prefs.price, prefs.price20, prefs.price25, prefs.price33, prefs.pricePallet, prefs.pricePalletScinki, prefs.priceScinki) { Stats.estimate(form.title, pl.motak.zamowienia.data.Prices.from(prefs)) }
            est?.let { (txt, total) ->
                val totalTxt = Stats.compactNum(Stats.fmtNum(total))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.material3.AssistChip(onClick = {}, label = { Text("Cena orientacyjna: $txt") })
                    if (form.price != totalTxt) androidx.compose.material3.TextButton(onClick = { form.price = totalTxt }) { Text("Wstaw do ceny") }
                }
            }
            OutlinedTextField(
                form.price, { form.price = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                label = { Text("Cena (zł) – całkowita kwota zamówienia, opcjonalnie") },
                placeholder = { Text("puste = cena z Ustawień") },
                singleLine = true, shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            // dostawa (transport): kwota doliczana do rozliczenia, auto małe / duże
            OutlinedTextField(
                form.delivery, { form.delivery = it.filter { c -> c.isDigit() || c == ',' || c == '.' } }, Modifier.fillMaxWidth(),
                label = { Text("Dostawa, zł") },
                placeholder = { Text("wpisz albo wstaw propozycję") },
                supportingText = { Text("Doliczana do kwoty zamówienia i rozliczenia; na kafelku jako +dostawa") },
                singleLine = true, shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            val vSel = form.vehicle ?: defaultVehicle
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pl.motak.zamowienia.data.DeliveryCar.values().forEach { v ->
                    androidx.compose.material3.FilterChip(selected = vSel == v, onClick = { form.vehicle = v }, label = { Text(v.label) })
                }
            }
            if (vehicleWarn) pl.motak.zamowienia.data.DeliveryCar.warning(Capacity.mpOf(form.title), vSel)?.let {
                Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (deliveryProposal != null) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(deliveryProposal, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = onInsertDelivery) { Text("Wstaw") }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                val vipCol = androidx.compose.ui.graphics.Color(form.vipColor.argb)
                androidx.compose.material3.FilterChip(
                    selected = form.vip, onClick = { form.vip = !form.vip }, label = { Text("VIP") },
                    leadingIcon = if (form.vip) { { Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = vipCol) } } else null,
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = vipCol.copy(alpha = 0.22f), selectedLabelColor = vipCol),
                    border = FilterChipDefaults.filterChipBorder(enabled = true, selected = form.vip, selectedBorderColor = vipCol),
                )
                OutlinedTextField(
                    form.vipDesc, { form.vipDesc = it.replace('\n', ' '); if (it.isNotBlank()) form.vip = true }, Modifier.weight(1f),
                    placeholder = { Text("Opis") },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    singleLine = true, shape = MaterialTheme.shapes.small,
                )
            }
            if (form.vip) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pl.motak.zamowienia.data.VipColor.values().forEach { c ->
                    val col = androidx.compose.ui.graphics.Color(c.argb)
                    androidx.compose.material3.FilterChip(
                        selected = form.vipColor == c, onClick = { form.vipColor = c }, label = { Text(c.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = col.copy(alpha = 0.25f), selectedLabelColor = col),
                        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = form.vipColor == c, borderColor = col.copy(alpha = 0.5f), selectedBorderColor = col),
                    )
                }
            }
            // notatka tylko do tego zamówienia: żółta etykieta na górze kafelka i przy połączeniu; znika po realizacji
            OutlinedTextField(
                form.note, { form.note = it.replace('\n', ' ') }, Modifier.fillMaxWidth(),
                label = { Text("Notatka do zamówienia (opcjonalnie)") }, placeholder = { Text("np. dzwonić przed przyjazdem") },
                leadingIcon = { Text("📝") },
                singleLine = true, shape = MaterialTheme.shapes.small,
            )
            // ostrzeżenie o kliencie: wpisany tekst pokazuje się na kafelku i przy połączeniu; puste = brak ostrzeżenia
            OutlinedTextField(
                form.warning, { form.warning = it.replace('\n', ' ') }, Modifier.fillMaxWidth(),
                label = { Text("Ostrzeżenie (opcjonalnie)") }, placeholder = { Text("np. nie odbiera towaru, nie płaci") },
                leadingIcon = { Icon(Icons.Default.Warning, null, tint = BlacklistRed) },
                singleLine = true, shape = MaterialTheme.shapes.small,
            )
            // dokument: Brak / Paragon / Faktura (NIP z walidacją sumy kontrolnej, nazwa firmy)
            Text("Dokument", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf<Pair<pl.motak.zamowienia.data.DocKind?, String>>(null to "Brak", pl.motak.zamowienia.data.DocKind.RECEIPT to "Paragon", pl.motak.zamowienia.data.DocKind.INVOICE to "Faktura").forEach { (k, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = form.docKind == k, onClick = { form.docKind = k }, label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = VipOrange.copy(alpha = 0.22f), selectedLabelColor = VipOrange),
                        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = form.docKind == k, selectedBorderColor = VipOrange),
                    )
                }
            }
            if (form.docKind == pl.motak.zamowienia.data.DocKind.INVOICE) {
                val nipCtx = androidx.compose.ui.platform.LocalContext.current
                val nipScope = androidx.compose.runtime.rememberCoroutineScope()
                var nipBusy by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    form.nip, { form.nip = it.filter { c -> c.isDigit() || c == ' ' || c == '-' } }, Modifier.weight(1f),
                    label = { Text("NIP") }, placeholder = { Text("123-456-78-90") },
                    singleLine = true, shape = MaterialTheme.shapes.small, isError = !form.nipOk,
                    supportingText = { if (!form.nipOk) Text("Niepoprawny NIP (10 cyfr, suma kontrolna)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                )
                androidx.compose.material3.OutlinedButton(
                    enabled = !nipBusy, modifier = Modifier.padding(top = 8.dp).height(52.dp),
                    onClick = {
                        if (!pl.motak.zamowienia.data.Nip.isValid(form.nip)) {
                            android.widget.Toast.makeText(nipCtx, "Niepoprawny NIP (10 cyfr, suma kontrolna)", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            nipBusy = true
                            nipScope.launch {
                                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { pl.motak.zamowienia.data.NipLookup.fetch(form.nip) }
                                nipBusy = false
                                when (r) {
                                    is pl.motak.zamowienia.data.NipLookup.Result.Found -> {
                                        form.firma = r.company.name
                                        if (form.address.isBlank()) r.company.address?.let { form.address = it }
                                        android.widget.Toast.makeText(nipCtx, "Pobrano: " + r.company.name, android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                    is pl.motak.zamowienia.data.NipLookup.Result.NotFound -> android.widget.Toast.makeText(nipCtx, "Nie znaleziono NIP w wykazie MF", android.widget.Toast.LENGTH_LONG).show()
                                    is pl.motak.zamowienia.data.NipLookup.Result.Error -> android.widget.Toast.makeText(nipCtx, r.message, android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                ) { Text(if (nipBusy) "…" else "Pobierz dane") }
                }
                OutlinedTextField(
                    form.firma, { form.firma = it }, Modifier.fillMaxWidth(),
                    label = { Text("Nazwa firmy (opcjonalnie)") }, singleLine = true, shape = MaterialTheme.shapes.small,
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
                        singleLine = true, shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        lists.forEach { l ->
                            DropdownMenuItem(text = { Text(prefs.listNames[l] ?: l) }, onClick = { form.listId = l; expanded = false })
                        }
                    }
                }
            }

            // forma płatności (na dole formularza): gotówka przy odbiorze (domyślnie) / zapłaci później / zapłacone w biurze
            var payOpen by remember { mutableStateOf(false) }
            ExposedDropdownMenuBox(expanded = payOpen, onExpandedChange = { payOpen = it }) {
                OutlinedTextField(
                    value = form.payMode.label, onValueChange = {}, readOnly = true,
                    label = { Text("Forma płatności") },
                    leadingIcon = { Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_coin), null, Modifier.size(22.dp)) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(payOpen) },
                    singleLine = true, shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(expanded = payOpen, onDismissRequest = { payOpen = false }) {
                    PayMode.values().forEach { m ->
                        DropdownMenuItem(text = { Text(m.label) }, onClick = { form.payMode = m; payOpen = false },
                            leadingIcon = if (form.payMode == m) { { Icon(Icons.Default.Check, null) } } else null)
                    }
                }
            }

            // v1.67: spłata zaległości w ratach
            if (onInstallment != null || installmentHistory.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    installmentSummary?.let { Text("💰 $it", style = MaterialTheme.typography.bodyMedium) }
                    installmentHistory.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (onInstallment != null) androidx.compose.material3.OutlinedButton(onClick = onInstallment) { Text("💰 Wpłata / rata") }
                }
            }

            val info = listOfNotNull(
                createdText?.let { "Dodano: $it" },
                if (form.done) completedText?.let { (if (form.cancelled) "Rezygnacja: " else "Zrealizowano: ") + it } else null,
            )
            if (info.isNotEmpty()) {
                Text(info.joinToString("  •  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    offDayWarning?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { offDayWarning = null },
            title = { Text("Dzień wolny") },
            text = { Text(msg) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { offDayWarning = null; onSave() }) { Text("Zapisz mimo to") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { offDayWarning = null; showDate = true }) { Text("Zmień datę") } },
        )
    }
    if (showDate) {
        DayPickerDialog(
            initial = Format.dueDate(form.due), orders = allOrders, excludeId = excludeId, limit = prefs.limit,
            isWorking = { prefs.isWorking(it) }, holiday = { prefs.holidayName(it) },
            onPick = { form.due = Format.dueToRfc(it); showDate = false },
            onToggleWorking = onToggleWorkingDay,
            onDismiss = { showDate = false },
        )
    }

    if (confirmCancel) {
        CancelDialog(form.title, onConfirm = { confirmCancel = false; onCancelOrder(true) }, onDismiss = { confirmCancel = false })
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

/** Ilość palet: duży szybki wybór 1–4, pod spodem pole „Inne”. */
@Composable
fun PalletQtyPicker(qty: String, onQty: (String) -> Unit) {
    val quick = TitleParts.PAL_QTY
    val isQuick = qty in quick
    Text("Ilość palet", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("Szybki wybór", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        quick.forEach { opt ->
            val sel = isQuick && qty == opt
            val bg = if (sel) pc(LocalAppPalette.current.accent) else pc(LocalAppPalette.current.glass)
            val fg = if (sel) pc(LocalAppPalette.current.onAccent) else MaterialTheme.colorScheme.onSurface
            Surface(
                onClick = { onQty(opt) },
                shape = RoundedCornerShape(11.dp), color = bg, contentColor = fg,
                border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, pc(LocalAppPalette.current.glassBorder)),
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(opt, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    OutlinedTextField(
        value = if (isQuick) "" else qty,
        onValueChange = { v -> onQty(v.filter { c -> c.isDigit() || c == ',' || c == '.' }) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Inne") },
        placeholder = { Text("np. 6") },
        suffix = { if (!isQuick && qty.isNotBlank()) Text("szt.") },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

/** Typy i długości palet: dwa duże przyciski w wierszu na pełną szerokość; nieparzysty ostatni zajmuje cały wiersz. */
@Composable
fun PalletStockGrid(
    choices: List<pl.motak.zamowienia.data.PalletChoice>,
    selectedKey: String?,
    countColor: (Double?) -> androidx.compose.ui.graphics.Color,
    onToggle: (pl.motak.zamowienia.data.PalletChoice, Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { ch ->
                    val sel = selectedKey == ch.id.key
                    PalletStockButton(
                        choice = ch,
                        selected = sel,
                        countColor = countColor(ch.free),
                        modifier = if (row.size == 1) Modifier.fillMaxWidth() else Modifier.weight(1f),
                        onClick = { onToggle(ch, sel) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PalletStockButton(
    choice: pl.motak.zamowienia.data.PalletChoice,
    selected: Boolean,
    countColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val p = LocalAppPalette.current
    val bg = if (selected) pc(p.accent) else pc(p.glass)
    val fg = if (selected) pc(p.onAccent) else MaterialTheme.colorScheme.onSurface
    val countFg = if (selected) fg else countColor
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = bg,
        contentColor = fg,
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, pc(p.glassBorder)),
        modifier = modifier.height(60.dp).then(if (choice.exhausted && !selected) Modifier.alpha(0.45f) else Modifier),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                choice.label,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp),
            )
            Surface(shape = RoundedCornerShape(50), color = countFg.copy(alpha = if (selected) 0.22f else 0.18f)) {
                Text(
                    pl.motak.zamowienia.data.Warehouse.tileLabel(choice.free),
                    Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = countFg,
                    maxLines = 1,
                )
            }
        }
    }
}

/** Termin: wyraźny kafel „Wybierz datę” (ok. 80 dp, zawsze złote obramowanie 3 dp) + szybkie wybory Dziś / Jutro / +tydzień / +2 tygodnie / +miesiąc. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DueChips(due: String?, onSet: (String?) -> Unit, onPick: () -> Unit) {
    val today = java.time.LocalDate.now()
    val date = Format.dueDate(due)
    val p = LocalAppPalette.current
    val shape = RoundedCornerShape(14.dp)
    val gold = androidx.compose.ui.graphics.Color(DueMark.GOLD)
    val goldFill = androidx.compose.ui.graphics.Color(DueMark.GOLD_SOFT)
    Surface(
        onClick = onPick, shape = shape,
        color = goldFill,
        border = androidx.compose.foundation.BorderStroke(DueMark.BORDER_DP.dp, gold),
        modifier = Modifier.fillMaxWidth().heightIn(min = 80.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.DateRange, null, Modifier.size(30.dp), tint = gold)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Termin", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    date?.let { DateLabels.long(it) } ?: "Wybierz datę",
                    fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color(if (p.dark) DueMark.GOLD_TEXT_DARK else DueMark.GOLD_TEXT),
                )
                if (date == null) Text("dotknij, aby wybrać", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (date != null) IconButton(onClick = { onSet(null) }) { Icon(Icons.Default.Close, "Usuń termin") }
        }
    }
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DateLabels.quick(today).forEach { (label, d) ->
            FilterChip(
                selected = date == d,
                onClick = { onSet(if (date == d) null else Format.dueToRfc(d)) },
                label = { Text(label) },
                modifier = Modifier.height(48.dp),
            )
        }
    }
}

/** Stałe złote obramowanie kafelka terminu — niezależne od motywu i stylu klasycznego. */
object DueMark {
    const val GOLD = 0xFFD4A017
    const val GOLD_SOFT = 0x33D4A017
    const val GOLD_TEXT = 0xFF8A5A00
    const val GOLD_TEXT_DARK = 0xFFF3D37A
    const val BORDER_DP = 3f
}

/** Etykiety dat (PL) i szybkie wybory terminu – wspólne dla aplikacji i nakładki. */
object DateLabels {
    fun long(d: java.time.LocalDate): String =
        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.forLanguageTag("pl-PL")).replaceFirstChar { it.uppercase() } +
            " " + d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    fun short(d: java.time.LocalDate): String =
        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("pl-PL")) + " " + d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
    fun quick(today: java.time.LocalDate): List<Pair<String, java.time.LocalDate>> = listOf(
        "Dziś" to today, "Jutro" to today.plusDays(1), "+ tydzień" to today.plusWeeks(1),
        "+ 2 tygodnie" to today.plusWeeks(2), "+ miesiąc" to today.plusMonths(1),
    )
}

/** Podpowiedź dla stałego klienta (nazwa z kontaktów + historia z lokalnej bazy). */
data class ClientSuggestion(val name: String?, val history: pl.motak.zamowienia.data.ClientHistory?, val number: String? = null)

@Composable
fun ClientSuggestionCard(c: ClientSuggestion) {
    val bl = rememberBlacklistEntry(listOfNotNull(c.number))
    if (bl != null) BlacklistBanner(bl, Modifier.padding(bottom = 8.dp))
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AccountCircle, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        c.name ?: if (c.history != null) "Stały klient" else "Klient",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        (c.history?.summary() ?: "Nowy klient – brak wcześniejszych zamówień") +
                            (c.history?.unpaidLabel()?.let { "\n⚠ $it" } ?: "") +
                            (c.history?.lastLabel()?.let { "\n$it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

/** Lista rozwijana „Asortyment”: Drewno / Palety / Ścinki / Inne. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssortmentPicker(value: Assortment, onChange: (Assortment) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value.label, onValueChange = {}, readOnly = true,
            label = { Text("Asortyment") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true, shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Assortment.values().forEach { a ->
                DropdownMenuItem(text = { Text(a.label) }, onClick = { onChange(a); expanded = false })
            }
        }
    }
}


/**
 * Pole z kilkoma wierszami zapisanymi w jednym tekście (oddzielonymi [sep]); przycisk „+” dodaje kolejny wiersz
 * (do [max]), każdy dodatkowy ma „×”. Pierwszy wiersz jest podstawowy i nie da się go usunąć.
 */
@Composable
fun MultiRowField(
    value: String, onValue: (String) -> Unit, sep: String, joiner: String, max: Int,
    label: (Int) -> String, icon: androidx.compose.ui.graphics.vector.ImageVector, addDescription: String,
    keyboardOptions: KeyboardOptions,
    supporting: (Int) -> String? = { null }, placeholder: (Int) -> String? = { null },
) {
    val rows = value.split(sep).map { it.removePrefix(" ") }.ifEmpty { listOf("") }
    fun commit(l: List<String>) = onValue(l.joinToString(joiner))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEachIndexed { i, text ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    text, { v -> commit(rows.toMutableList().also { it[i] = v.replace(sep.trim(), if (sep.trim() == ",") "" else sep.trim()) }) },
                    Modifier.weight(1f),
                    label = { Text(label(i)) },
                    leadingIcon = { Icon(icon, null) },
                    supportingText = supporting(i)?.let { t -> { Text(t) } },
                    placeholder = placeholder(i)?.let { t -> { Text(t, maxLines = 1) } },
                    singleLine = true, shape = MaterialTheme.shapes.small, keyboardOptions = keyboardOptions,
                )
                if (i == 0) {
                    androidx.compose.material3.FilledTonalIconButton(
                        onClick = { if (rows.size < max) commit(rows + "") },
                        enabled = rows.size < max && rows.last().isNotBlank(),
                    ) { Icon(Icons.Default.Add, addDescription) }
                } else {
                    androidx.compose.material3.IconButton(onClick = { commit(rows.toMutableList().also { it.removeAt(i) }) }) {
                        Icon(Icons.Default.Close, "Usuń")
                    }
                }
            }
        }
    }
}
