package pl.motak.zamowienia.data

/**
 * Księga wolnych palet: jeden stan na wiersz, zmieniany przy zapisie / edycji / anulowaniu
 * zamówienia. Ukończenie nie rusza stanu. Powtórna synchronizacja jest bez efektu.
 */
object WarehouseLedger {

    data class Result(
        val doc: StockDoc,
        val deductions: List<StockDeduction>,
        val docChanged: Boolean = false,
    )

    fun orderKey(o: Order): String =
        o.remoteId?.takeIf { it.isNotBlank() } ?: "local:${o.localId}"

    /** Szuka wpisu po remoteId albo po kluczu lokalnym — gdy sync nada remoteId, nie odejmuje drugi raz. */
    fun find(deductions: List<StockDeduction>, o: Order): StockDeduction? {
        val rid = o.remoteId?.takeIf { it.isNotBlank() }
        if (rid != null) deductions.firstOrNull { it.remoteId == rid || it.orderKey == rid }?.let { return it }
        if (o.localId != 0L) {
            deductions.firstOrNull { it.localId == o.localId || it.orderKey == "local:${o.localId}" }?.let { return it }
        }
        return deductions.firstOrNull { it.orderKey == orderKey(o) }
    }

    private fun knownWoods(doc: StockDoc, extra: StockId? = null): Set<String> =
        Warehouse.knownWoodNorms((doc.entries().keys + listOfNotNull(extra)).associateWith { StockEntry(0.0, 1L) })

    fun chargeOf(o: Order?, known: Set<String>): Pair<StockId, Double>? {
        if (o == null || o.deleted || o.isCancelled) return null
        if (Assortment.ofTitle(o.title) != Assortment.PALETY) return null
        val id = Warehouse.stockId(o.title, known) ?: return null
        val q = Warehouse.qty(o.title)
        if (q <= 0) return null
        return id to q
    }

    /**
     * Stary model (Wpisany − Odjęte − otwarte) → jeden stan „wolne”.
     * Otwarte zamówienia dostają wpisy bazowe (bez dodatkowego odjęcia).
     */
    fun migrate(doc: StockDoc, orders: List<Order>, now: Long, existing: List<StockDeduction> = emptyList()): Result {
        if (doc.ledger) return Result(doc, existing, false)
        val known = knownWoods(doc)
        val computed = Warehouse.rows(orders, doc.entries())
        var sets = doc.sets
        val deducts = mutableListOf<StockDeduction>()
        for (row in computed) {
            if (row.since <= 0) continue
            val free = (row.free ?: 0.0).coerceAtLeast(0.0)
            sets = sets + (row.id to StockSet(free, now))
            for (o in orders.filter { !it.deleted && !it.isCancelled && Assortment.ofTitle(it.title) == Assortment.PALETY }) {
                val ch = chargeOf(o, known) ?: continue
                if (ch.first != row.id) continue
                val created = Warehouse.createdMs(o) ?: 0L
                // w starym free już są: wszystkie otwarte oraz zrealizowane po wpisie stanu
                if (o.isCompleted && created < row.since) continue
                deducts += StockDeduction(
                    orderKey = orderKey(o),
                    localId = o.localId,
                    remoteId = o.remoteId?.takeIf { it.isNotBlank() },
                    stockKey = row.id.key,
                    qty = ch.second,
                    appliedAt = now,
                    baseline = true,
                )
            }
        }
        val migrated = StockDoc(sets, emptyList(), doc.migrationNote, doc.removed, ledger = true).normalized()
        return Result(migrated, deducts, true)
    }

    /** Wpisanie stanu: liczba = wolne, a bieżące otwarte zamówienia tego wiersza stają się bazą. */
    fun setFree(
        doc: StockDoc,
        deductions: List<StockDeduction>,
        id: StockId,
        value: Double,
        orders: List<Order>,
        now: Long,
    ): Result {
        val known = knownWoods(doc, id)
        val nextDoc = doc.withSet(id, value, now).asLedger()
        val rest = deductions.filter { it.stockKey != id.key }
        val added = orders.filter { !it.deleted && !it.isCancelled && !it.isCompleted }.mapNotNull { o ->
            val ch = chargeOf(o, known) ?: return@mapNotNull null
            if (ch.first != id) return@mapNotNull null
            StockDeduction(
                orderKey = orderKey(o),
                localId = o.localId,
                remoteId = o.remoteId?.takeIf { it.isNotBlank() },
                stockKey = id.key,
                qty = ch.second,
                appliedAt = now,
                baseline = true,
            )
        }
        return Result(nextDoc, rest + added, true)
    }

    /**
     * Zapis / edycja / anulowanie / usunięcie zamówienia.
     * Ukończenie (ten sam typ i ilość) nic nie zmienia. Ponowny zapis tego samego też nie.
     */
    fun apply(
        doc: StockDoc,
        deductions: List<StockDeduction>,
        prev: Order?,
        current: Order?,
        now: Long,
    ): Result {
        if (!doc.ledger) return Result(doc, deductions, false)
        val known = knownWoods(doc)
        val oldD = prev?.let { find(deductions, it) } ?: current?.let { find(deductions, it) }
        val newCh = chargeOf(current, known)

        val same = oldD != null && newCh != null &&
            oldD.stockKey == newCh.first.key && almostEq(oldD.qty, newCh.second)
        if (same) {
            val o = current!!
            val updated = oldD!!.copy(
                localId = if (o.localId != 0L) o.localId else oldD.localId,
                remoteId = o.remoteId?.takeIf { it.isNotBlank() } ?: oldD.remoteId,
                orderKey = orderKey(o),
            )
            return if (updated == oldD) Result(doc, deductions, false)
            else Result(doc, deductions.filter { it.orderKey != oldD.orderKey } + updated, false)
        }

        var nextDoc = doc
        var list = deductions
        var changed = false

        if (oldD != null) {
            val oldId = StockDoc.idOfShortFromKey(oldD.stockKey)
            if (oldId != null) {
                nextDoc = nextDoc.withDelivery(oldId, oldD.qty, now)
                changed = true
            }
            list = list.filter { it.orderKey != oldD.orderKey && !(oldD.localId != 0L && it.localId == oldD.localId) }
        }

        if (newCh != null && current != null) {
            val (id, qty) = newCh
            val e = nextDoc.entries()[id]
            val created = Warehouse.createdMs(current) ?: 0L
            if (e == null || e.since <= 0L) {
                // brak wiersza — nic nie odejmujemy
            } else if (oldD == null && created > 0L && created <= e.since) {
                // zamówienie sprzed ostatniego „Ustaw stan” — bez odjęcia, tylko znacznik bazy
                val d = StockDeduction(
                    orderKey = orderKey(current),
                    localId = current.localId,
                    remoteId = current.remoteId?.takeIf { it.isNotBlank() },
                    stockKey = id.key,
                    qty = qty,
                    appliedAt = now,
                    baseline = true,
                )
                list = list + d
            } else {
                nextDoc = nextDoc.withDelivery(id, -qty, now)
                changed = true
                list = list + StockDeduction(
                    orderKey = orderKey(current),
                    localId = current.localId,
                    remoteId = current.remoteId?.takeIf { it.isNotBlank() },
                    stockKey = id.key,
                    qty = qty,
                    appliedAt = now,
                    baseline = false,
                )
            }
        }
        return Result(nextDoc.asLedger(), list, changed)
    }

    private fun almostEq(a: Double, b: Double) = kotlin.math.abs(a - b) < 1e-9
}

