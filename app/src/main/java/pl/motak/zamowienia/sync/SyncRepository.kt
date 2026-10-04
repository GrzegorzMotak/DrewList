package pl.motak.zamowienia.sync

import pl.motak.zamowienia.data.NotesFields

import android.content.Context
import android.util.Log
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

/** Dwukierunkowa synchronizacja Room <-> Google Tasks. Lokalne zmiany (dirty) wygrywają. */
class SyncRepository(private val context: Context) {
    private val dao = AppDatabase.get(context).orders()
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
        prefs.listNames = out.associate { it.id to (it.title ?: it.id) }
        return out
    }

    suspend fun fetchEmail(): String? = try { api().userInfo().email } catch (e: Exception) { null }

    /**
     * @param full wymuś pełną synchronizację (przycisk w Ustawieniach)
     * @param quick tylko przyrostowo (np. przy połączeniu) – bez pełnej, nawet gdy przypada
     */
    suspend fun sync(full: Boolean = false, quick: Boolean = false) = syncLock.withLock {
        try {
            doSync(full, quick)
            prefs.lastSync = System.currentTimeMillis()
            prefs.lastSyncError = null
        } catch (e: Exception) {
            Log.w(TAG, "sync failed", e)
            prefs.lastSyncError = when (e) {
                is NotSignedInException -> e.message
                is HttpException -> "Błąd API Google (${e.code()})"
                else -> e.message ?: e.javaClass.simpleName
            }
            throw e
        }
    }

    private suspend fun doSync(forceFull: Boolean, quick: Boolean) {
        val state = SyncState(context)
        val fullRun = !quick && (forceFull || SyncState.fullDue(state.lastFull))
        val api = api()
        var selected = prefs.selectedLists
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
            dao.update((current ?: o).copy(remoteId = t.id, listId = listId, remoteUpdated = t.updated, dirty = stillDirty))
        }

        // 2) pobierz zmiany z wybranych list
        for (listId in selected) {
            val cursor = state.cursor(listId)
            val full = fullRun || cursor == null
            if (quick && cursor == null) continue // przy połączeniu nie robimy pełnego pobierania
            val remote = mutableListOf<TaskDto>()
            var page: String? = null
            do {
                val r = if (full) api.tasks(listId, pageToken = page)
                else api.tasks(listId, pageToken = page, showDeleted = true, updatedMin = SyncState.updatedMin(cursor!!))
                remote += r.items.orEmpty()
                page = r.nextPageToken
            } while (page != null)

            val seen = HashSet<String>()
            var newest: java.time.Instant? = cursor
            for (t in remote) {
                t.updated?.let { u -> runCatching { java.time.Instant.parse(u) }.getOrNull() }?.let { u ->
                    if (newest == null || u.isAfter(newest)) newest = u
                }
                val local = dao.byRemoteId(t.id)
                if (t.deleted == true) {
                    // usunięte w Google – usuń lokalnie (statystyki zostają), chyba że są lokalne zmiany
                    if (local != null && !local.dirty) dao.delete(local)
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
                if (local == merged) continue
                val localId = if (local == null) dao.insert(merged) else { dao.update(merged); local.localId }
                // lokalne statystyki (nie są wysyłane do Google)
                deliveryLog.onOrderState(merged.copy(localId = localId))
            }
            if (full) {
                // usunięte zdalnie (pełna lista – brak = usunięte)
                for (o in dao.syncedInList(listId)) {
                    if (o.remoteId !in seen && !o.dirty) dao.delete(o)
                }
            }
            newest?.let { state.setCursor(listId, it) }
            Log.d(TAG, "list ${listId.take(6)}: ${if (full) "full" else "incr"} ${remote.size} tasks")
        }
        if (fullRun) state.lastFull = System.currentTimeMillis()
        dao.deleteNotInLists(selected.toList())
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
        /** Jedna synchronizacja naraz (WorkManager, pętla co minutę, przycisk). */
        private val syncLock = kotlinx.coroutines.sync.Mutex()
    }
}
