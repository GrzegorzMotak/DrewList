package pl.motak.zamowienia.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import pl.motak.zamowienia.sync.SyncWorker

class OrderRepository(private val context: Context) {
    private val dao = AppDatabase.get(context).orders()
    private val prefs = Prefs(context)

    fun observeAll(): Flow<List<Order>> = dao.observeAll()

    suspend fun get(id: Long): Order? = dao.byId(id)

    suspend fun findByPhone(raw: String?): List<Order> {
        val n = PhoneUtils.normalize(raw) ?: return emptyList()
        return dao.byPhone(n)
    }

    /** Dopisuje numer do notatek, jeśli jeszcze go tam nie ma. */
    fun notesWithPhone(notes: String, phone: String?): String {
        val n = PhoneUtils.normalize(phone) ?: return notes
        if (PhoneUtils.extractAll(notes).contains(n)) return notes
        val line = "Tel: ${PhoneUtils.pretty(phone)}"
        return if (notes.isBlank()) line else "$line\n$notes"
    }

    suspend fun save(order: Order, phone: String? = null, syncNow: Boolean = true): Long {
        val notes = notesWithPhone(order.notes, phone)
        val o = order.copy(
            notes = notes,
            listId = order.listId.ifBlank { prefs.defaultList.orEmpty() },
            phones = PhoneUtils.phonesColumn(order.title, notes),
            dirty = true,
            localUpdatedAt = System.currentTimeMillis(),
            completedAt = when {
                !order.isCompleted -> null
                order.completedAt != null -> order.completedAt
                else -> java.time.Instant.now().toString()
            },
        )
        val id = if (o.localId == 0L) dao.insert(o) else { dao.update(o); o.localId }
        DeliveryLog(context).onOrderState(o.copy(localId = id))
        if (syncNow && prefs.signedIn) SyncWorker.syncNow(context)
        return id
    }

    /** Szybkie zamówienie z ekranu połączenia. */
    suspend fun quickAdd(title: String, phone: String): Long =
        save(Order(title = title.trim()), phone)

    suspend fun setCompleted(order: Order, done: Boolean) {
        save(order.copy(status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN))
    }

    suspend fun delete(order: Order) {
        if (order.remoteId == null) dao.delete(order)
        else {
            dao.update(order.copy(deleted = true, dirty = true, localUpdatedAt = System.currentTimeMillis()))
            if (prefs.signedIn) SyncWorker.syncNow(context)
        }
    }
}
