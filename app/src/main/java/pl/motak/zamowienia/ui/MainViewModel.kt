package pl.motak.zamowienia.ui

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
)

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
            prefs.price, prefs.price25, prefs.price33, prefs.theme, prefs.tileSize,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PrefsState(theme = prefs.theme, tileSize = prefs.tileSize))

    val syncing: StateFlow<Boolean> = WorkManager.getInstance(app)
        .getWorkInfosForUniqueWorkFlow(SyncWorker.ONE_TIME)
        .map { infos -> infos.any { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Dokąd wrócić z edycji (lista albo ekran Zrealizowane). */
    var editReturn: Screen = Screen.List

    fun openEdit(id: Long?, listId: String? = null, from: Screen = Screen.List) {
        editReturn = from
        screen.value = Screen.Edit(id, listId = listId)
    }

    fun closeEdit() { screen.value = editReturn }

    /** Zrealizowane (osobny ekran) – nie są już pokazywane na głównej liście. */
    val doneOrders: StateFlow<List<Order>> = repo.observeAll()
        .map { all -> all.filter { it.isCompleted } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val orders: StateFlow<List<Order>> = combine(repo.observeAll(), query, showCompleted) { all, q, done ->
        val qt = q.trim().lowercase()
        val qDigits = q.filter { it.isDigit() }
        all.filter { o ->
            // główna lista: tylko do realizacji; wyszukiwanie (np. z połączenia) pokazuje wszystkie
            (!o.isCompleted || qt.isNotEmpty()) && (qt.isEmpty() ||
                o.title.lowercase().contains(qt) || o.notes.lowercase().contains(qt) ||
                (qDigits.length >= 3 && o.phones.contains(qDigits.takeLast(9))))
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val stats: StateFlow<pl.motak.zamowienia.data.StatsResult> = combine(
        AppDatabase.get(app).deliveries().observeAll(), repo.observeAll(), prefs.changes()
    ) { deliveries, all, _ ->
        pl.motak.zamowienia.data.Stats.compute(deliveries, all, pl.motak.zamowienia.data.Prices.from(prefs))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000),
        pl.motak.zamowienia.data.Stats.compute(emptyList(), emptyList(), pl.motak.zamowienia.data.Prices(null, null, null)))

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

    fun save(order: Order, phone: String?) {
        viewModelScope.launch {
            repo.save(order, phone)
            screen.value = editReturn
        }
    }

    fun toggleDone(order: Order) {
        viewModelScope.launch { repo.setCompleted(order, !order.isCompleted) }
    }

    fun setCancelled(order: Order, cancelled: Boolean, close: Boolean = false) {
        viewModelScope.launch {
            repo.setCancelled(order, cancelled)
            message(if (cancelled) "Oznaczono: klient zrezygnował" else "Przywrócono do realizacji")
            if (close) screen.value = editReturn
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
