package pl.motak.zamowienia.data

import android.content.Context

/** v1.68: rodzaj palety w magazynie. */
enum class PalType(val label: String, val short: String) {
    P25("Palety 25 cm", "25 cm"), P33("Palety 33 cm", "33 cm"), SCINKI("Palety ze ścinkami", "ścinki");
}

/** Wpisany stan jednego rodzaju: [base] sztuk w chwili [since] (ms). */
data class StockEntry(val base: Double = 0.0, val since: Long = 0L)

/** Wiersz ekranu Magazyn. */
data class StockRow(
    val type: PalType,
    val entered: Double,       // wpisany stan
    val since: Long,           // od kiedy liczymy odjęcia
    val deducted: Double,      // palety w zamówieniach dodanych po wpisaniu stanu
    val ordered: Double,       // zamówione, niezrealizowane (wszystkie)
    val orderedN: Int,
) {
    /** Stan po zamówieniach = wpisany stan − zamówienia dodane od tamtej chwili. */
    val available: Double get() = entered - deducted
    val negative: Boolean get() = since > 0 && available < 0
}

/**
 * v1.68: magazyn palet (25 cm, 33 cm, ze ścinkami).
 *
 * Stan nie jest zmieniany przy zapisie zamówienia – jest LICZONY: wpisany stan minus palety ze wszystkich
 * zamówień (otwartych i zrealizowanych, bez rezygnacji i usuniętych) dodanych po chwili wpisania stanu.
 * Dzięki temu edycja ilości, usunięcie, rezygnacja i ponowna synchronizacja same się „rozliczają”
 * i nic nie jest odejmowane dwa razy. Dostawa częściowa dzieli zamówienie na dwie części, których suma
 * = pierwotna ilość; część dostarczona liczy się wg daty dodania zamówienia pierwotnego.
 */
object Warehouse {
    private val scinkiRe = Regex("""ścink|scink""", RegexOption.IGNORE_CASE)
    private val partSrcRe = Regex("""^\s*częściowa\s*:.*z\s+zamówienia\s+(\S+)\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

    /** Rodzaj palety z tytułu ("6pal 25cm", "4pal 33cm suche", "3pal ścinki"); null = nie palety / inna długość. */
    fun type(title: String?): PalType? {
        if (Assortment.ofTitle(title) != Assortment.PALETY) return null
        val ot = OrderTitle.parse(title, Assortment.PALETY)
        return when {
            ot.palScinki || scinkiRe.containsMatchIn(title.orEmpty()) -> PalType.SCINKI
            ot.length == "25cm" -> PalType.P25
            ot.length == "33cm" -> PalType.P33
            else -> null
        }
    }

    fun qty(title: String?): Double = Assortment.pallets(title)

    private fun key(o: Order) = o.remoteId ?: "local:${o.localId}"

    /** Żywe zamówienia: bez usuniętych i rezygnacji, jedna wersja na zadanie. */
    fun live(orders: List<Order>): List<Order> = orders.filter { !it.deleted && !it.isCancelled }
        .groupBy { key(it) }.map { (_, d) -> d.maxBy { it.localUpdatedAt } }

    fun createdMs(o: Order): Long? =
        (o.createdAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() } ?: NotesFields.created(o.notes))?.toEpochMilli()

    /** Chwila dodania liczona dla magazynu – część z dostawy częściowej dziedziczy datę zamówienia pierwotnego. */
    fun effectiveCreatedMs(o: Order, all: List<Order>, depth: Int = 0): Long? {
        val src = partSrcRe.find(o.notes)?.groupValues?.get(1)
        if (src != null && depth < 5) {
            val s = all.firstOrNull { it.localId != o.localId && (it.remoteId == src || "local:${it.localId}" == src) }
            if (s != null) return effectiveCreatedMs(s, all, depth + 1)
        }
        return createdMs(o)
    }

    fun rows(orders: List<Order>, stock: Map<PalType, StockEntry>): List<StockRow> {
        val all = live(orders)
        return PalType.values().toList().map { t ->
            val mine = all.filter { type(it.title) == t }
            val e = stock[t] ?: StockEntry()
            val deducted = if (e.since <= 0) 0.0 else mine.filter { (effectiveCreatedMs(it, all) ?: 0L) >= e.since }.sumOf { qty(it.title) }
            val open = mine.filter { !it.isCompleted }
            StockRow(t, e.base, e.since, deducted, open.sumOf { qty(it.title) }, open.size)
        }
    }

    /** Palety bez rozpoznanego rodzaju (inna długość / bez długości) w otwartych zamówieniach. */
    fun otherOpen(orders: List<Order>): Double = live(orders).filter { !it.isCompleted && Assortment.ofTitle(it.title) == Assortment.PALETY && type(it.title) == null }.sumOf { qty(it.title) }

    /**
     * Stan po zapisaniu edytowanego zamówienia (podgląd w formularzu). [editing] = zamówienie przed zmianą (null = nowe).
     * Zwraca (rodzaj, stan) albo null, gdy tytuł nie jest paletą znanego rodzaju lub stan nie był wpisany.
     */
    fun preview(orders: List<Order>, stock: Map<PalType, StockEntry>, editing: Order?, newTitle: String, now: Long = System.currentTimeMillis()): Pair<PalType, Double>? {
        val t = type(newTitle) ?: return null
        val e = stock[t] ?: return null
        if (e.since <= 0) return null
        val others = orders.filter { editing == null || (it.localId != editing.localId && (editing.remoteId == null || it.remoteId != editing.remoteId)) }
        val row = rows(others, stock).first { it.type == t }
        val created = editing?.let { effectiveCreatedMs(it, orders) } ?: now
        val add = if (created >= e.since) qty(newTitle) else 0.0
        return t to (row.available - add)
    }

    fun fmt(v: Double): String = Stats.fmtNum(v)

    // --- zapis (SharedPreferences) ---
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("warehouse", Context.MODE_PRIVATE)

    fun load(ctx: Context): Map<PalType, StockEntry> = sp(ctx).let { s ->
        PalType.values().toList().associateWith { t ->
            StockEntry(s.getString("base_${t.name}", null)?.toDoubleOrNull() ?: 0.0, s.getLong("since_${t.name}", 0L))
        }
    }

    /** Nowy stan (inwentaryzacja): od teraz odejmowane są tylko nowe zamówienia. */
    fun setStock(ctx: Context, t: PalType, value: Double, now: Long = System.currentTimeMillis()) {
        sp(ctx).edit().putString("base_${t.name}", value.toString()).putLong("since_${t.name}", now).apply()
    }

    /** Dostawa do magazynu: +n sztuk (bez zmiany chwili liczenia). */
    fun addDelivery(ctx: Context, t: PalType, n: Double) {
        val cur = load(ctx)[t] ?: StockEntry()
        if (cur.since <= 0) setStock(ctx, t, n) else sp(ctx).edit().putString("base_${t.name}", (cur.base + n).toString()).apply()
    }
}
