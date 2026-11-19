package pl.motak.zamowienia.sync

import pl.motak.zamowienia.data.NotesFields

import android.content.Context
import android.util.Log
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.room.withTransaction
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import pl.motak.zamowienia.auth.GoogleAuth
import pl.motak.zamowienia.auth.NotSignedInException
import pl.motak.zamowienia.data.AppDatabase
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.remote.TaskDto
import pl.motak.zamowienia.remote.TaskListDto
import pl.motak.zamowienia.remote.TasksApi
import retrofit2.HttpException
import kotlinx.coroutines.sync.withLock

import pl.motak.zamowienia.data.StockDoc
import pl.motak.zamowienia.data.Warehouse

/** Dwukierunkowa synchronizacja Room <-> Google Tasks. Lokalne zmiany (dirty) wygrywają. */
class SyncRepository(private val context: Context) {
    private val db = AppDatabase.get(context)
    private val dao = db.orders()
    private val prefs = Prefs(context)
    private val deliveryLog = pl.motak.zamowienia.data.DeliveryLog(context)

    private suspend fun api(): TasksApi {
        val token = GoogleAuth.tokenSilently(context) ?: throw NotSignedInException()
        return TasksApi.create(token)
    }

    suspend fun fetchLists(): List<TaskListDto> {
        val api = api()
        val out = mutableListOf<TaskListDto>()
        var page: String? = null
        do {
            val r = api.lists(pageToken = page)
            out += r.items.orEmpty()
            page = r.nextPageToken
        } while (page != null)
        // v1.68: lista „DrewList – Magazyn” nie jest listą zamówień – nie pokazuj jej do wyboru
        out.firstOrNull { Warehouse.isStockList(it.title) }?.let { Warehouse.setListId(context, it.id) }
        out.removeAll { Warehouse.isStockList(it.title) }
        prefs.listNames = out.associate { it.id to (it.title ?: it.id) }
        return out
    }

    suspend fun fetchEmail(): String? = try { api().userInfo().email } catch (e: Exception) { null }

    /**
     * @param full wymuś pełną synchronizację (przycisk w Ustawieniach)
     * @param quick tylko przyrostowo (np. przy połączeniu) – bez pełnej, nawet gdy przypada
     */
    suspend fun sync(full: Boolean = false, quick: Boolean = false) = withContext(Dispatchers.IO) {
        // single-flight: gdy synchronizacja już trwa, zwykłe wywołania czekają na nią zamiast kolejkować następną
        if (!full) {
            inFlight?.takeIf { it.isActive }?.let { it.await(); return@withContext }
        }
        syncLock.withLock { syncLocked(full, quick) }
    }

    private suspend fun syncLocked(full: Boolean, quick: Boolean) {
        val done = kotlinx.coroutines.CompletableDeferred<Unit>()
        inFlight = done
        running.value = true
        val started = System.currentTimeMillis()
        try {
            doSync(full, quick)
            prefs.lastSync = System.currentTimeMillis()
            prefs.lastSyncError = null
            val ms = System.currentTimeMillis() - started
            if (ms > 15_000) pl.motak.zamowienia.diag.DiagLog.warn("sync", "Wolna synchronizacja: ${ms / 1000} s")
        } catch (e: Exception) {
            Log.w(TAG, "sync failed", e)
            if (e !is kotlinx.coroutines.CancellationException)
                pl.motak.zamowienia.diag.DiagLog.warn("sync", "Błąd synchronizacji (full=$full, quick=$quick)", e)
            prefs.lastSyncError = when (e) {
                is NotSignedInException -> e.message
                is HttpException -> "Błąd API Google (${e.code()})"
                else -> e.message ?: e.javaClass.simpleName
            }
            throw e
        } finally {
            running.value = false
            done.complete(Unit)
        }
    }

    private suspend fun doSync(forceFull: Boolean, quick: Boolean) {
        val state = SyncState(context)
        val fullRun = !quick && (forceFull || SyncState.fullDue(state.lastFull))
        // codzienna pełna: otwarte + zrealizowane z ostatnich COMPLETED_WINDOW_DAYS dni; całość tylko ręcznie / pierwszy raz
        val unlimited = forceFull || state.lastFull == 0L
        val windowStart = java.time.Instant.now().minus(java.time.Duration.ofDays(COMPLETED_WINDOW_DAYS))
        val api = api()
        var selected = prefs.selectedLists
        Warehouse.listId(context)?.let { wl ->
            if (wl in selected) { selected = selected - wl; prefs.selectedLists = selected }
        }
        if (selected.isEmpty()) {
            val lists = fetchLists()
            val first = lists.firstOrNull() ?: return
            selected = setOf(first.id)
            prefs.selectedLists = selected
            if (prefs.defaultList == null) prefs.defaultList = first.id
        }
        if (prefs.defaultList == null || prefs.defaultList !in selected) prefs.defaultList = selected.first()

        // 1) wypchnij lokalne zmiany
        for (o in dao.dirty()) {
            val listId = o.listId.ifBlank { prefs.defaultList!! }
            if (o.deleted) {
                if (o.remoteId != null) {
                    val r = api.delete(listId, o.remoteId)
                    if (!r.isSuccessful && r.code() != 404 && r.code() != 410) throw HttpException(r)
                }
                dao.delete(o)
                continue
            }
            val body = toJson(o)
            val t: TaskDto = if (o.remoteId == null) {
                api.insert(listId, body)
            } else {
                try {
                    api.patch(listId, o.remoteId, body)
                } catch (e: HttpException) {
                    if (e.code() == 404) api.insert(listId, body) else throw e
                }
            }
            // jeśli w międzyczasie użytkownik znowu edytował – zostaw dirty
            val current = dao.byId(o.localId)
            val stillDirty = current != null && current.localUpdatedAt != o.localUpdatedAt
            val uploaded = (current ?: o).copy(remoteId = t.id, listId = listId, remoteUpdated = t.updated, dirty = stillDirty)
            dao.update(uploaded)
            // rejestr cen: dopisz id zadania Google (wcześniej zostawał pusty → duplikaty po ponownym imporcie)
            if (uploaded.isCompleted) deliveryLog.onOrderState(uploaded)
        }

        // 2) pobierz zmiany z wybranych list
        for (listId in selected) {
            val cursor = state.cursor(listId)
            val full = fullRun || cursor == null
            if (quick && cursor == null) continue // przy połączeniu nie robimy pełnego pobierania
            val limited = full && !unlimited && cursor != null
            val remote = mutableListOf<TaskDto>()
            suspend fun fetchAll(call: suspend (String?) -> pl.motak.zamowienia.remote.TasksResponse) {
                var page: String? = null
                do {
                    val r = call(page)
                    remote += r.items.orEmpty()
                    page = r.nextPageToken
                } while (page != null)
            }
            when {
                limited -> {
                    // otwarte (wszystkie) + niedawno zrealizowane – starsza historia zostaje lokalnie
                    fetchAll { p -> api.tasks(listId, pageToken = p, showCompleted = false) }
                    val seenIds = remote.map { it.id }.toHashSet()
                    val before = remote.size
                    fetchAll { p -> api.tasks(listId, pageToken = p, completedMin = windowStart.toString()) }
                    // usuń duplikaty (gdyby completedMin zwrócił też otwarte)
                    val extra = remote.subList(before, remote.size).filter { it.id !in seenIds }.distinctBy { it.id }
                    while (remote.size > before) remote.removeAt(remote.size - 1)
                    remote += extra
                }
                full -> fetchAll { p -> api.tasks(listId, pageToken = p) }
                else -> fetchAll { p -> api.tasks(listId, pageToken = p, showDeleted = true, updatedMin = SyncState.updatedMin(cursor!!)) }
            }

            val seen = HashSet<String>()
            var newest: java.time.Instant? = cursor
            // zapis w jednej transakcji: UI dostaje jedno odświeżenie zamiast setek
            db.withTransaction {
            for (t in remote) {
                t.updated?.let { u -> runCatching { java.time.Instant.parse(u) }.getOrNull() }?.let { u ->
                    if (newest.let { n -> n == null || u.isAfter(n) }) newest = u
                }
                val local = dao.byRemoteId(t.id)
                // v1.68: zadanie magazynu nigdy nie jest zamówieniem (gdyby trafiło na listę zamówień)
                if (Warehouse.isStockTask(t.title)) {
                    if (local != null && !local.dirty) dao.delete(local)
                    continue
                }
                if (t.deleted == true) {
                    // usunięte w Google – usuń lokalnie (statystyki zostają), chyba że są lokalne zmiany
                    if (local != null && !local.dirty) {
                        Warehouse.onOrderChanged(context, local, local.copy(deleted = true))
                        dao.delete(local)
                    }
                    continue
                }
                seen += t.id
                if (local != null && local.dirty) continue
                val merged = (local ?: Order(remoteId = t.id)).copy(
                    listId = listId,
                    title = t.title.orEmpty(),
                    notes = t.notes.orEmpty(),
                    due = t.due,
                    status = t.status ?: Order.STATUS_OPEN,
                    completedAt = t.completed,
                    starred = NotesFields.isStarred(t.notes),
                    createdAt = local?.createdAt ?: NotesFields.created(t.notes)?.toString() ?: t.updated,
                    remoteUpdated = t.updated,
                    phones = PhoneUtils.phonesColumn(t.title, t.notes),
                    dirty = false,
                    deleted = false,
                )
                pl.motak.zamowienia.data.WarningNotes.importFrom(context, listOf(merged))
                if (local == merged) continue
                val localId = if (local == null) dao.insert(merged) else { dao.update(merged); local.localId }
                val saved = merged.copy(localId = localId)
                // lokalne statystyki (nie są wysyłane do Google)
                deliveryLog.onOrderState(saved)
                Warehouse.onOrderChanged(context, local, saved)
            }
            if (full) {
                // usunięte zdalnie (pełna lista – brak = usunięte)
                for (o in dao.syncedInList(listId)) {
                    if (o.remoteId in seen || o.dirty) continue
                    // przy ograniczonej pełnej nie usuwamy starszych zrealizowanych (nie były pobierane)
                    if (limited && o.isCompleted) {
                        val doneAt = o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }
                        if (doneAt == null || doneAt.isBefore(windowStart)) continue
                    }
                    Warehouse.onOrderChanged(context, o, o.copy(deleted = true))
                    dao.delete(o)
                }
            }
            }
            newest?.let { state.setCursor(listId, it) }
            Log.d(TAG, "list ${listId.take(6)}: ${if (full) "full" else "incr"} ${remote.size} tasks")
        }
        if (fullRun) state.lastFull = System.currentTimeMillis()
        dao.deleteNotInLists(selected.toList())

        // 3) v1.68: magazyn palet ↔ zadanie w osobnej liście Google Tasks (błąd nie psuje synchronizacji zamówień)
        if (!quick) try { syncWarehouse(api) } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            pl.motak.zamowienia.diag.DiagLog.warn("sync", "Magazyn: błąd synchronizacji", e)
        }
    }

    /**
     * Stan magazynu: lista „DrewList – Magazyn” → zadanie „📦 Magazyn palet (DrewList)”, linie w notatkach.
     * Scalanie z lokalną kopią wg znaczników czasu (StockDoc.merge); wynik zapisany w obu miejscach.
     */
    private suspend fun syncWarehouse(api: TasksApi) {
        val local = Warehouse.loadDoc(context)
        var listId = Warehouse.listId(context)
        if (listId == null) {
            var page: String? = null
            do {
                val r = api.lists(pageToken = page)
                listId = r.items.orEmpty().firstOrNull { Warehouse.isStockList(it.title) }?.id ?: listId
                page = r.nextPageToken
            } while (page != null && listId == null)
            if (listId == null) {
                if (local.isEmpty) return // nic do zapisania – nie twórz pustej listy
                listId = api.createList(JsonObject().apply { addProperty("title", Warehouse.LIST_TITLE) }).id
            }
            Warehouse.setListId(context, listId)
        }
        val lid: String = listId ?: return
        val tasks = mutableListOf<TaskDto>()
        try {
            var page: String? = null
            do {
                val r = api.tasks(lid, pageToken = page)
                tasks += r.items.orEmpty()
                page = r.nextPageToken
            } while (page != null)
        } catch (e: HttpException) {
            if (e.code() == 404) { Warehouse.setListId(context, null); return } // lista usunięta – następnym razem od nowa
            throw e
        }
        val task = tasks.filter { it.deleted != true && Warehouse.isStockTask(it.title) }.maxByOrNull { it.updated.orEmpty() }
        val remote = StockDoc.parse(task?.notes)
        val merged = StockDoc.merge(local, remote)
        val text = merged.serialize()
        if (!merged.isEmpty && (task == null || task.notes.orEmpty().trim() != text.trim())) {
            val body = JsonObject().apply {
                addProperty("title", Warehouse.TASK_TITLE)
                addProperty("notes", text)
            }
            if (task == null) api.insert(lid, body) else api.patch(lid, task.id, body)
        }
        if (merged != local) Warehouse.saveDoc(context, merged)
    }

    private fun toJson(o: Order) = JsonObject().apply {
        addProperty("title", o.title)
        addProperty("notes", o.notes)
        addProperty("status", o.status)
        if (o.due != null) addProperty("due", o.due) else add("due", JsonNull.INSTANCE)
        // przy "completed" Google sam ustawia datę ukończenia; przy przywróceniu trzeba ją wyczyścić
        if (!o.isCompleted) add("completed", JsonNull.INSTANCE)
    }

    companion object {
        private const val TAG = "SyncRepository"
        /** Ile dni zrealizowanych pobiera codzienna pełna synchronizacja. */
        const val COMPLETED_WINDOW_DAYS = 60L
        /** Jedna synchronizacja naraz (WorkManager, pętla co minutę, przycisk). */
        private val syncLock = kotlinx.coroutines.sync.Mutex()
        /** Trwa jakakolwiek synchronizacja (pętla, WorkManager, połączenie) – dla wskaźnika w nagłówku. */
        val running = kotlinx.coroutines.flow.MutableStateFlow(false)
        @Volatile private var inFlight: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    }
}
