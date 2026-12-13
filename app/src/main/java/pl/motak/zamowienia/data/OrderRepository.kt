package pl.motak.zamowienia.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import pl.motak.zamowienia.sync.SyncWorker

class OrderRepository(private val context: Context) {
    companion object {
        /** Znacznik „nie zmieniaj ostrzeżenia” (porównywany referencją, nie wartością). */
        val KEEP_WARNING: String = String(charArrayOf('k', 'e', 'e', 'p'))
    }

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
        val all = PhoneUtils.splitNumbers(phone)
        if (all.size > 1) {
            // kilka numerów: jedna linia „Tel: główny, drugi, …” (pierwszy = główny); stare linie z samym numerem usuwane
            return NotesFields.withPhones(notes, all)
        }
        val n = PhoneUtils.normalize(phone) ?: return notes
        if (PhoneUtils.extractAll(notes).contains(n)) return notes
        val line = "Tel: ${PhoneUtils.pretty(phone)}"
        return if (notes.isBlank()) line else "$line\n$notes"
    }

    suspend fun save(order: Order, phone: String? = null, syncNow: Boolean = true, warning: String? = KEEP_WARNING): Long {
        // "Do realizacji" nigdy nie jest rezygnacją – usuń linię statusu
        val base = if (order.isCompleted) order.notes else NotesFields.withoutStatusLine(order.notes)
        val now = java.time.Instant.now()
        val created = order.createdAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() }
            ?: NotesFields.created(base) ?: if (order.localId == 0L) now else null
        val completed = if (!order.isCompleted) null else
            NotesFields.completed(base) ?: order.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() } ?: now
        // "Dodano:" tylko gdy już był albo nowe zamówienie; "Zrealizowano:" zawsze przy ukończeniu
        val createdForNotes = if (NotesFields.created(base) != null || order.localId == 0L) created else null
        var warnPropagate: List<Pair<String, String?>> = emptyList()
        var notes = NotesFields.withStar(NotesFields.withDates(notesWithPhone(base, phone), createdForNotes, completed), order.starred)
        // ostrzeżenie klienta: lokalny wpis ma pierwszeństwo; bez niego zostaje linia zapisana w bazie (formularz jej nie zna)
        val warnNow = Blacklist.forNumbers(context, PhoneUtils.phonesColumn(order.title, notes).let { PhoneUtils.fromColumn(it) })?.reason
            ?: NotesFields.warning(order.notes) ?: if (order.localId != 0L) dao.byId(order.localId)?.let { NotesFields.warning(it.notes) } else null
        if (warning !== KEEP_WARNING) {
            // tekst z formularza: pusty = usuń ostrzeżenie klienta, niepusty = zapisz (lokalnie + linia w notatkach)
            val nums = PhoneUtils.fromColumn(PhoneUtils.phonesColumn(order.title, notes))
            val w = warning?.replace(Regex("\\s*[\\r\\n]+\\s*"), " / ")?.trim().orEmpty()
            nums.forEach { if (w.isEmpty()) Blacklist.removeLocal(context, it) else Blacklist.putLocal(context, it, w) }
            notes = NotesFields.withWarning(notes, w.ifEmpty { null })
            warnPropagate = nums.map { it to w.ifEmpty { null } }
        } else if (warnNow != null) notes = NotesFields.withWarning(notes, warnNow)
        val prev = if (order.localId != 0L) dao.byId(order.localId) else null
        val o = order.copy(
            createdAt = created?.toString(),
            notes = notes,
            listId = order.listId.ifBlank { prefs.defaultList.orEmpty() },
            phones = PhoneUtils.phonesColumn(order.title, notes),
            dirty = true,
            localUpdatedAt = System.currentTimeMillis(),
            completedAt = completed?.toString(),
        )
        val id = if (o.localId == 0L) dao.insert(o) else { dao.update(o); o.localId }
        val saved = o.copy(localId = id)
        DeliveryLog(context).onOrderState(saved)
        Warehouse.onOrderChanged(context, prev, saved)
        warnPropagate.forEach { (n, w) -> WarningNotes.propagate(context, n, w) } // pozostałe zamówienia klienta
        if (syncNow && prefs.signedIn) SyncWorker.syncNow(context)
        return id
    }

    /** Szybkie zamówienie z ekranu połączenia. */
    suspend fun quickAdd(title: String, phone: String): Long {
        // stały klient: adres z poprzedniego zamówienia
        val addr = ClientHistoryRepo(context).forPhone(phone)?.lastAddress
        return save(Order(title = title.trim(), notes = NotesFields.withAddress("", addr)), phone)
    }

    suspend fun setCompleted(order: Order, done: Boolean) {
        save(order.copy(status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN))
    }

    /** v1.46: dostawa częściowa – nowe zrealizowane zadanie z dostarczoną ilością, pierwotne zostaje z resztą. */
    /** Zwraca zrealizowaną (dostarczoną) część albo null, gdy ilość niepoprawna. */
    suspend fun partialDelivery(order: Order, delivered: Double, mode: PayMode): Order? {
        val ordered = Stats.units(order.title)
        when (PartialDelivery.check(ordered, delivered)) {
            PartialDelivery.Check.INVALID -> return null
            PartialDelivery.Check.FULL -> {
                // reszta po wcześniejszych dostawach częściowych: ostatnia dostawa dopisana do logu
                val n0 = if (PartialDelivery.log(order.notes, order.title) != null)
                    PartialDelivery.withLog(order.notes, PartialDelivery.nextLog(order.title, order.notes, ordered, delivered, java.time.LocalDate.now())) else order.notes
                val done = order.copy(status = Order.STATUS_DONE, notes = NotesFields.applyPayMode(n0, n0, mode)); save(done); return done
            }
            PartialDelivery.Check.OK -> {}
        }
        val src = order.remoteId ?: "local:${order.localId}"
        val sp = PartialDelivery.split(order.title, order.notes, ordered, delivered, src, java.time.LocalDate.now())
        val phone = PhoneUtils.fromColumn(order.phones).joinToString(", ").ifBlank { null }
        val part = Order(listId = order.listId, title = sp.partTitle, notes = NotesFields.applyPayMode(sp.partNotes, sp.partNotes, mode),
            due = order.due, status = Order.STATUS_DONE, starred = false)
        save(part, phone, syncNow = false)
        save(order.copy(title = sp.restTitle, notes = sp.restNotes))
        return part
    }

    /** Klient zrezygnował: odhaczone w Google Tasks + "Status: Rezygnacja" w notatkach. Cofnięcie = Do realizacji. */
    suspend fun setCancelled(order: Order, cancelled: Boolean) {
        save(
            order.copy(
                status = if (cancelled) Order.STATUS_DONE else Order.STATUS_OPEN,
                notes = NotesFields.withCancelled(order.notes, cancelled),
            )
        )
    }

    /** "Zapłaci później" / "Zapłacono" (linia w notatkach, synchronizowana z Google). */
    suspend fun setPayLater(order: Order, payLater: Boolean) {
        save(order.copy(notes = NotesFields.applyPay(order.notes, order.notes, payLater)))
    }

    suspend fun setPayMode(order: Order, mode: PayMode) {
        save(order.copy(notes = NotesFields.applyPayMode(order.notes, order.notes, mode)))
    }

    /** v1.67: dopisuje ratę do aktualnej wersji zamówienia (świeżo z bazy); zwraca zapisane zamówienie. */
    suspend fun addInstallment(order: Order, total: Double, p: Installments.Payment): Order {
        val cur = (if (order.localId != 0L) dao.byId(order.localId) else null) ?: order
        val upd = cur.copy(notes = Installments.add(cur.notes, total, p))
        save(upd)
        return upd
    }

    suspend fun setNote(order: Order, note: String?) {
        save(order.copy(notes = NotesFields.withNote(order.notes, note)))
    }

    suspend fun setStarred(order: Order, starred: Boolean) {
        save(order.copy(starred = starred))
    }

    suspend fun delete(order: Order) {
        val gone = order.copy(deleted = true, dirty = true, localUpdatedAt = System.currentTimeMillis())
        Warehouse.onOrderChanged(context, order, gone)
        if (order.remoteId == null) dao.delete(order)
        else {
            dao.update(gone)
            if (prefs.signedIn) SyncWorker.syncNow(context)
        }
    }
}
