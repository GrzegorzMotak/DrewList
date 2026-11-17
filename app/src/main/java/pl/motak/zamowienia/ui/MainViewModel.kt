package pl.motak.zamowienia.ui

import pl.motak.zamowienia.data.isCancelled
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.motak.zamowienia.data.AppDatabase
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.OrderRepository
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.remote.TaskListDto
import pl.motak.zamowienia.sync.SyncRepository
import pl.motak.zamowienia.sync.SyncWorker

sealed interface Screen {
    data object List : Screen
    data class Edit(val id: Long?, val phone: String? = null, val listId: String? = null) : Screen
    data object Settings : Screen
    data object Stats : Screen
    /** Zrealizowane zamówienia jednej listy (null = wszystkie). */
    data class Done(val listId: String?) : Screen
    data object Unpaid : Screen
    data object Settlement : Screen
    data object Calls : Screen
    data object Vehicles : Screen
    data object Calendar : Screen
    data object Blacklist : Screen
    data object Warehouse : Screen
}

data class PrefsState(
    val signedIn: Boolean = false,
    val email: String? = null,
    val lastSync: Long = 0,
    val lastError: String? = null,
    val selectedLists: Set<String> = emptySet(),
    val defaultList: String? = null,
    val listNames: Map<String, String> = emptyMap(),
    val showAfterCall: Boolean = true,
    val overlayEnabled: Boolean = true,
    val syncInterval: Int = 15,
    val price: String = "",
    val price25: String = "",
    val price33: String = "",
    val theme: String = pl.motak.zamowienia.data.Prefs.THEME_SYSTEM,
    val tileSize: String = "normal",
    val colorStyle: String = "orange",
    val callDisplay: String = "sheet",
    val showForUnknown: Boolean = true,
    val haptics: Boolean = true,
    val doneMode: String = "both",
    val lockDisplay: String = "notification",
    val pricePallet: String = "",
    val priceScinki: String = "",
    val closeAfterCall: Boolean = false,
    val settlementNumber: String = "",
    val settlementSubId: Int = -1,
    val dailyLimit: String = "",
    val workDays: String = "12345",
    val dayOverrides: Set<String> = emptySet(),
    val labelsBottom: Boolean = false,
    val price20: String = "",
    val holidays: Boolean = true,
    val classicView: Boolean = false,
    val classicListStyle: String = pl.motak.zamowienia.ui.ClassicListStyles.LEGACY,
    val pricePalletScinki: String = "",
) {
    val limit: Double get() = pl.motak.zamowienia.data.Capacity.parseLimit(dailyLimit)
    fun isWorking(d: java.time.LocalDate) = pl.motak.zamowienia.data.Capacity.isWorking(d,
        pl.motak.zamowienia.data.Capacity.parseWorkDays(workDays), pl.motak.zamowienia.data.Capacity.parseOverrides(dayOverrides), holidays)
    /** Nazwa święta (null gdy brak lub wyłączone „Uwzględniaj święta”). */
    fun holidayName(d: java.time.LocalDate): String? = if (holidays) pl.motak.zamowienia.data.Holidays.name(d) else null
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val repo = OrderRepository(app)
    private val sync = SyncRepository(app)
    val prefs = Prefs(app)

    val screen = MutableStateFlow<Screen>(Screen.List)
    val query = MutableStateFlow("")
    val showCompleted = MutableStateFlow(false)
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _lists = MutableStateFlow<List<TaskListDto>>(emptyList())
    val lists: StateFlow<List<TaskListDto>> = _lists.asStateFlow()

    val prefsState: StateFlow<PrefsState> = prefs.changes().map {
        PrefsState(
            prefs.signedIn, prefs.accountEmail, prefs.lastSync, prefs.lastSyncError,
            prefs.selectedLists, prefs.defaultList, prefs.listNames,
            prefs.showAfterCall, prefs.overlayEnabled, prefs.syncIntervalMinutes,
            prefs.price, prefs.price25, prefs.price33, prefs.theme, prefs.tileSize, prefs.colorStyle,
            prefs.callDisplay, prefs.showForUnknown, prefs.haptics, prefs.doneMode, prefs.lockDisplay, prefs.pricePallet, prefs.priceScinki, prefs.closeOverlayAfterCall, prefs.settlementNumber, prefs.settlementSubId, prefs.dailyLimit, prefs.workDays, prefs.dayOverrides, prefs.labelsBottom, prefs.price20, prefs.holidays, prefs.classicView, prefs.classicListStyle, prefs.pricePalletScinki,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PrefsState(theme = prefs.theme, tileSize = prefs.tileSize, colorStyle = prefs.colorStyle))

    val syncing: StateFlow<Boolean> = combine(
        WorkManager.getInstance(app)
        .getWorkInfosForUniqueWorkFlow(SyncWorker.ONE_TIME)
        // bez "ENQUEUED" (np. czeka na sieć) – nie wisi "Synchronizacja…"
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING } },
        pl.motak.zamowienia.sync.SyncRepository.running,
    ) { work, any -> work || any }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Dokąd wrócić z edycji (lista albo ekran Zrealizowane). */
    var editReturn: Screen = Screen.List

    fun openEdit(id: Long?, listId: String? = null, from: Screen = Screen.List) {
        editReturn = from
        screen.value = Screen.Edit(id, listId = listId)
    }

    fun closeEdit() { screen.value = editReturn }

    /** Zakres ekranu Zrealizowane: 7 dni → +30 dni → wszystkie (null). */
    val doneDays = MutableStateFlow<Int?>(7)

    fun openDone(listId: String?) {
        doneDays.value = 7
        screen.value = Screen.Done(listId)
    }

    fun showOlderDone() {
        doneDays.value = when (val d = doneDays.value) { null -> null; 7 -> 37; else -> if (d >= 37) null else d + 30 }
    }

    private fun sinceIso(days: Int?): String? = days?.let {
        java.time.LocalDate.now().minusDays((it - 1).toLong()).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toString()
    }

    /** Zrealizowane (osobny ekran) – zapytanie do Room z limitem dat (nie wszystko naraz w pamięci). */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val doneOrders: StateFlow<List<Order>> = doneDays
        .flatMapLatest { d -> AppDatabase.get(app).orders().observeDone(sinceIso(d)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Zrealizowane z wpłatą / „Zapłacono” – do wirtualnych wierszy „Rozliczone zaległości” także poza zakresem dat realizacji. */
    val paidNotesOrders: StateFlow<List<Order>> = AppDatabase.get(app).orders().observePaidNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Zrealizowane z "Zapłaci później" (wszystkie daty). */
    val unpaidOrders: StateFlow<List<Order>> = AppDatabase.get(app).orders().observeUnpaidCandidates()
        .map { l -> l.filter { pl.motak.zamowienia.data.NotesFields.isPayLater(it.notes) && !pl.motak.zamowienia.data.NotesFields.isCancelled(it.notes) } }
        .flowOn(kotlinx.coroutines.Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Czy są jakiekolwiek zrealizowane (dla wiersza na głównej liście). */
    /** v1.70: liczba zrealizowanych DZIŚ (data realizacji, czas lokalny, wszystkie listy) – licznik „Zrealizowane (N)”. Po północy zeruje się sam. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val doneCount: StateFlow<Int> = kotlinx.coroutines.flow.flow {
            while (true) { emit(java.time.LocalDate.now()); kotlinx.coroutines.delay(60_000) }
        }.distinctUntilChanged()
        .flatMapLatest { AppDatabase.get(app).orders().countDone(sinceIso(1)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val hasDone: StateFlow<Boolean> = AppDatabase.get(app).orders().countDone(null).map { it > 0 }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // bez wyszukiwania: z bazy tylko otwarte; przy wyszukiwaniu wszystkie (np. historia z połączenia)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ordersSource = query.map { it.isBlank() }.distinctUntilChanged().flatMapLatest { blank ->
        if (blank) AppDatabase.get(app).orders().observeOpen() else repo.observeAll()
    }

    /** Wszystkie otwarte zamówienia (bez filtra wyszukiwania) – do planowania terminów. */
    /** Wszystkie zrealizowane (do kalendarza) – tylko gdy ekran jest otwarty. */
    val allDone: StateFlow<List<Order>> = AppDatabase.get(app).orders().observeDone(null)
        .flowOn(kotlinx.coroutines.Dispatchers.Default).distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val allOpenInterner = pl.motak.zamowienia.data.OrderInterner()
    private val ordersInterner = pl.motak.zamowienia.data.OrderInterner()
    val allOpen: StateFlow<List<Order>> = AppDatabase.get(app).orders().observeOpen()
        .map { allOpenInterner.intern(it) }.flowOn(kotlinx.coroutines.Dispatchers.Default).distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Dzień pracy / wolny (długie przytrzymanie w kalendarzu). */
    val vehicles: StateFlow<List<pl.motak.zamowienia.data.Vehicle>> = AppDatabase.get(app).vehicles().observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val dismissedReminders = MutableStateFlow(prefs.dismissedReminders)

    /** Ukrywa baner dla jednego terminu (po odnowieniu terminu – nowa data – wróci). */
    fun dismissReminder(key: String) {
        prefs.dismissedReminders = prefs.dismissedReminders + key
        dismissedReminders.value = prefs.dismissedReminders
    }

    fun saveVehicle(v: pl.motak.zamowienia.data.Vehicle) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        val dao = AppDatabase.get(getApplication()).vehicles()
        if (v.id == 0L) dao.insert(v) else dao.update(v)
        pl.motak.zamowienia.call.ReminderScheduler.run(getApplication())
    }

    fun deleteVehicle(v: pl.motak.zamowienia.data.Vehicle) = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
        AppDatabase.get(getApplication()).vehicles().delete(v)
        pl.motak.zamowienia.call.ReminderScheduler.run(getApplication())
    }

    fun toggleWorkingDay(d: java.time.LocalDate) {
        val cur = pl.motak.zamowienia.data.Capacity.parseOverrides(prefs.dayOverrides).toMutableMap()
        val working = pl.motak.zamowienia.data.Capacity.isWorking(d, pl.motak.zamowienia.data.Capacity.parseWorkDays(prefs.workDays), cur, prefs.holidays)
        if (d.dayOfWeek == java.time.DayOfWeek.SUNDAY) return
        cur[d] = !working
        prefs.dayOverrides = pl.motak.zamowienia.data.Capacity.encodeOverrides(cur)
    }

    val orders: StateFlow<List<Order>> = combine(ordersSource, query) { all, q ->
        val qt = q.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        ordersInterner.intern(all.filter { o ->
            // główna lista: tylko do realizacji; wyszukiwanie (np. z połączenia) pokazuje wszystkie
            (!o.isCompleted || qt.isNotEmpty()) && (qt.isEmpty() ||
                o.title.lowercase().contains(qt) || o.notes.lowercase().contains(qt) ||
                (qDigits.length >= 3 && o.phones.contains(qDigits.takeLast(9))))
        })
    }.flowOn(kotlinx.coroutines.Dispatchers.Default) // filtrowanie poza wątkiem UI
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Statystyki liczone na żądanie (otwarcie ekranu) w tle, ze zrealizowanych zamówień w bazie. */
    private val _stats = MutableStateFlow<pl.motak.zamowienia.data.StatsResult?>(null)
    val stats: StateFlow<pl.motak.zamowienia.data.StatsResult?> = _stats.asStateFlow()

    fun loadStats() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default + pl.motak.zamowienia.diag.DiagLog.handler) {
            val db = AppDatabase.get(getApplication())
            val result = pl.motak.zamowienia.data.Stats.fromOrders(
                db.orders().all(), db.deliveries().all(), pl.motak.zamowienia.data.Prices.from(prefs))
            _stats.value = result
        }
    }

    fun message(m: String?) { _message.value = m }

    fun openFromCall(phone: String, newOrder: Boolean) {
        editReturn = Screen.List
        if (newOrder) screen.value = Screen.Edit(null, phone)
        else {
            query.value = PhoneUtils.normalize(phone) ?: phone
            showCompleted.value = true
            screen.value = Screen.List
        }
    }

    fun syncNow() {
        if (!prefs.signedIn) { message("Najpierw zaloguj się do Google w Ustawieniach"); return }
        SyncWorker.syncNow(getApplication())
    }

    /** Ustawienia → "Pełna synchronizacja": pobiera całe listy od nowa. */
    fun fullSync() {
        if (!prefs.signedIn) { message("Najpierw zaloguj się do Google w Ustawieniach"); return }
        SyncWorker.syncNow(getApplication(), full = true)
        message("Pełna synchronizacja…")
    }

    fun onAuthorized() {
        prefs.signedIn = true
        pl.motak.zamowienia.sync.SyncState(getApplication()).reset() // po zalogowaniu pełna
        viewModelScope.launch {
            try {
                prefs.accountEmail = sync.fetchEmail()
                loadLists()
                pl.motak.zamowienia.sync.MinuteSync.apply(getApplication())
                SyncWorker.syncNow(getApplication())
                message("Zalogowano" + (prefs.accountEmail?.let { " jako $it" } ?: ""))
            } catch (e: Exception) {
                message("Błąd po zalogowaniu: ${e.message}")
            }
        }
    }

    fun signOut() {
        prefs.signedIn = false
        prefs.accountEmail = null
        pl.motak.zamowienia.sync.SyncState(getApplication()).reset()
        prefs.selectedLists = emptySet()
        prefs.defaultList = null
        _lists.value = emptyList()
        WorkManager.getInstance(getApplication()).cancelAllWork()
        pl.motak.zamowienia.sync.MinuteSync.apply(getApplication())
        viewModelScope.launch { AppDatabase.get(getApplication()).orders().clear() }
        message("Wylogowano, dane lokalne usunięte")
    }

    fun loadLists() {
        viewModelScope.launch {
            try {
                val l = sync.fetchLists()
                _lists.value = l
                if (prefs.selectedLists.isEmpty() && l.isNotEmpty()) {
                    prefs.selectedLists = setOf(l.first().id)
                }
                if (prefs.defaultList == null && prefs.selectedLists.isNotEmpty()) prefs.defaultList = prefs.selectedLists.first()
            } catch (e: Exception) {
                message("Nie udało się pobrać list: ${e.message}")
            }
        }
    }

    fun toggleList(id: String, on: Boolean) {
        val s = prefs.selectedLists.toMutableSet()
        if (on) s += id else s -= id
        prefs.selectedLists = s
        if (prefs.defaultList !in s) prefs.defaultList = s.firstOrNull()
        // nowa lista nie ma kursora → od razu pełne pobranie tylko tej listy; odznaczona nie jest już pobierana
        pl.motak.zamowienia.sync.SyncState(getApplication()).resetList(id)
        if (prefs.signedIn) SyncWorker.syncNow(getApplication())
    }

    fun setDefaultList(id: String) {
        if (id !in prefs.selectedLists) prefs.selectedLists = prefs.selectedLists + id
        prefs.defaultList = id
    }

    /** Historia klienta z lokalnej bazy (zamówienia + statystyki). */
    suspend fun clientHistory(phone: String?, excludeLocalId: Long? = null): pl.motak.zamowienia.data.ClientHistory? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            pl.motak.zamowienia.data.ClientHistoryRepo(getApplication()).forPhone(phone, excludeLocalId)
        }

    suspend fun contactName(phone: String): String? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            pl.motak.zamowienia.call.CallOverlay.contactName(getApplication(), phone)
        }

    fun setInterval(min: Int) {
        prefs.syncIntervalMinutes = min
        pl.motak.zamowienia.sync.MinuteSync.apply(getApplication())
    }

    fun save(order: Order, phone: String?, warning: String? = OrderRepository.KEEP_WARNING) {
        viewModelScope.launch {
            val wasDone = order.localId != 0L && (repo.get(order.localId)?.isCompleted == true)
            repo.save(order, phone, warning = warning)
            screen.value = editReturn
            if (order.isCompleted && !wasDone) askInvoice(order)
            message(pl.motak.zamowienia.call.Format.savedText(order.title, pl.motak.zamowienia.data.NotesFields.address(order.notes), order.due))
        }
    }

    /** "Cofnij": przywraca zamówienie do stanu sprzed zmiany (np. po przesunięciu na zrealizowane). */
    fun undo(original: Order) {
        viewModelScope.launch { repo.save(original) }
    }

    /** Zrealizowane zamówienie z fakturą: pytanie „Wysłać wiadomość o fakturze?” (AppRoot). */
    val invoicePrompt = MutableStateFlow<Order?>(null)
    private fun askInvoice(o: Order) { if (pl.motak.zamowienia.data.InvoiceMessage.isInvoice(o) && !o.isCancelled) invoicePrompt.value = o }

    fun toggleDone(order: Order) {
        viewModelScope.launch {
            val completing = !order.isCompleted
            try { repo.setCompleted(order, completing) } catch (e: Exception) { message("Nie udało się zapisać"); return@launch }
            if (completing) {
                askInvoice(order.copy(status = Order.STATUS_DONE))
                if (prefs.mapAfterDone) pl.motak.zamowienia.call.Actions.showOnMap(getApplication(), pl.motak.zamowienia.data.NotesFields.address(order.notes))
            }
        }
    }

    fun setCancelled(order: Order, cancelled: Boolean, close: Boolean = false) {
        viewModelScope.launch {
            repo.setCancelled(order, cancelled)
            message(if (cancelled) "Oznaczono: klient zrezygnował" else "Przywrócono do realizacji")
            if (close) screen.value = editReturn
        }
    }

    fun setNote(order: Order, note: String?) {
        viewModelScope.launch { repo.setNote(order, note); message(if (note.isNullOrBlank()) "Usunięto notatkę" else "Zapisano notatkę") }
    }

    /** v1.67: wpłata / rata zaległości. */
    fun addInstallment(order: Order, amount: Double, cash: Boolean, note: String, onDone: (Order) -> Unit = {}) {
        val total = pl.motak.zamowienia.data.Stats.amount(order, pl.motak.zamowienia.data.Prices.from(prefs))
        viewModelScope.launch {
            runCatching {
                val upd = repo.addInstallment(order, total, pl.motak.zamowienia.data.Installments.Payment(java.time.Instant.now(), amount, cash, note.trim()))
                onDone(upd)
                val rest = pl.motak.zamowienia.data.Installments.remaining(total, upd.notes)
                message(if (!pl.motak.zamowienia.data.NotesFields.isPayLater(upd.notes) && rest <= 0.0) "Wpłata zapisana – zamówienie w pełni zapłacone"
                    else "Wpłata zapisana: " + pl.motak.zamowienia.data.Settlement.fmtZl(amount) + ", zostało " + pl.motak.zamowienia.data.Settlement.fmtZl(rest))
            }.onFailure { e ->
                pl.motak.zamowienia.diag.DiagLog.error("Installment", "Zapis wpłaty", e)
                message("Nie udało się zapisać wpłaty: ${e.message}")
            }
        }
    }

    fun togglePayLater(order: Order) {
        val later = !pl.motak.zamowienia.data.NotesFields.isPayLater(order.notes)
        viewModelScope.launch { repo.setPayLater(order, later); message(if (later) "Oznaczono: zapłaci później" else "Zapłacono") }
    }

    fun toggleOffice(order: Order) {
        val office = !pl.motak.zamowienia.data.NotesFields.isOffice(order.notes)
        viewModelScope.launch {
            repo.setPayMode(order, if (office) pl.motak.zamowienia.data.PayMode.OFFICE else pl.motak.zamowienia.data.PayMode.CASH)
            message(if (office) "Oznaczono: zapłacone w biurze (poza gotówką)" else "Zapłata: gotówka")
        }
    }

    fun partialDelivery(order: Order, qty: Double, mode: pl.motak.zamowienia.data.PayMode) {
        viewModelScope.launch {
            repo.partialDelivery(order, qty, mode)?.let { askInvoice(it) }
            message("Dostawa częściowa: " + pl.motak.zamowienia.data.PartialDelivery.fmt(qty) + pl.motak.zamowienia.data.PartialDelivery.unit(order.title))
        }
    }

    fun toggleStar(order: Order) {
        viewModelScope.launch { repo.setStarred(order, !order.starred) }
    }

    fun deleteFromList(order: Order) {
        viewModelScope.launch { repo.delete(order); message("Usunięto zamówienie") }
    }

    fun delete(order: Order) {
        viewModelScope.launch {
            repo.delete(order)
            screen.value = editReturn
        }
    }
}
