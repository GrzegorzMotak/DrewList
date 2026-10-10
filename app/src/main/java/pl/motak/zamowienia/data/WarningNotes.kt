package pl.motak.zamowienia.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.motak.zamowienia.sync.SyncWorker

/**
 * Ostrzeżenie klienta żyje też w notatkach zadań Google Tasks (ukryta linia „Ostrzeżenie: powód”), dzięki czemu przetrwa
 * reinstalację i działa na innych urządzeniach. Zapis: dodanie/zmiana – otwarte zamówienia klienta (albo najnowsze, gdy brak otwartych);
 * usunięcie – wszystkie zamówienia klienta z tą linią. Odczyt: [importFrom] przy synchronizacji (lokalne wpisy mają pierwszeństwo).
 */
object WarningNotes {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun propagate(ctx: Context, number: String, reason: String?) {
        val app = ctx.applicationContext
        scope.launch { runCatching { apply(app, number, reason) } }
    }

    internal fun targets(orders: List<Order>, reason: String?): List<Order> {
        val live = orders.filter { !it.deleted }
        return if (reason == null) live.filter { NotesFields.warning(it.notes) != null }
        else live.filter { !it.isCompleted }.ifEmpty { listOfNotNull(live.maxByOrNull { it.localId }) }
    }

    suspend fun apply(ctx: Context, number: String, reason: String?) {
        val dao = AppDatabase.get(ctx).orders()
        var changed = false
        for (o in targets(dao.byPhone(number), reason)) {
            val nn = NotesFields.withWarning(o.notes, reason)
            if (nn == o.notes) continue
            dao.update(o.copy(notes = nn, dirty = true, localUpdatedAt = System.currentTimeMillis())); changed = true
        }
        if (changed && Prefs(ctx).signedIn) SyncWorker.syncNow(ctx)
    }

    /** Importuje ostrzeżenia z notatek (np. po reinstalacji): tylko dla numerów, których nie ma lokalnie. Zwraca liczbę zaimportowanych. */
    fun importFrom(ctx: Context, orders: List<Order>): Int {
        var n = 0
        for (o in orders) {
            if (o.deleted) continue
            val w = NotesFields.warning(o.notes) ?: continue
            for (num in PhoneUtils.fromColumn(o.phones)) {
                if (Blacklist.get(ctx, num) == null) { Blacklist.putLocal(ctx, num, w); n++ }
            }
        }
        return n
    }
}
