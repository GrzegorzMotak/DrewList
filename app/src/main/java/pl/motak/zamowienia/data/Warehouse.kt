package pl.motak.zamowienia.data

import android.content.Context

/** v1.68: rodzaj palety w magazynie. */
enum class PalType(val label: String, val short: String) {
    P25("Palety 25 cm", "25 cm"), P33("Palety 33 cm", "33 cm"), SCINKI("Palety ze ścinkami", "ścinki");

    companion object {
        /** Kafelek długości → rodzaj w magazynie (20 cm i inne nie są śledzone). */
        fun forLength(len: String): PalType? = when (len.replace(" ", "").lowercase()) {
            "25cm" -> P25
            "33cm" -> P33
            else -> null
        }
    }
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

    /**
     * v1.69: wolne palety na kafelkach formularza – stan po zamówieniach, bez edytowanego zamówienia ([editing]).
     * null dla rodzaju = stan nie był wpisany.
     */
    fun availableForForm(orders: List<Order>, stock: Map<PalType, StockEntry>, editing: Order?): Map<PalType, Double?> {
        val others = orders.filter { editing == null || (it.localId != editing.localId && (editing.remoteId == null || it.remoteId != editing.remoteId)) }
        return rows(others, stock).associate { it.type to (if (it.since > 0) it.available else null) }
    }

    /** Poziom ostrzeżenia dla liczby wolnych palet: 2 = brak (≤ 0), 1 = mało (≤ 5), 0 = ok. */
    fun level(available: Double): Int = when { available <= 0.0 -> 2; available <= LOW -> 1; else -> 0 }
    const val LOW = 5.0

    /** Tekst pod długością: "18 szt." / "— szt." (rodzaj nieśledzony lub stan nie wpisany). */
    fun tileLabel(available: Double?): String = available?.let { "${fmt(it)} szt." } ?: "— szt."

    fun fmt(v: Double): String = Stats.fmtNum(v)

    // --- zapis: lokalna kopia (SharedPreferences) + zadanie Google Tasks (v1.68) ---
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("warehouse", Context.MODE_PRIVATE)

    fun loadDoc(ctx: Context): StockDoc = StockDoc.parse(sp(ctx).getString("doc", null))
    fun saveDoc(ctx: Context, d: StockDoc) { sp(ctx).edit().putString("doc", d.serialize()).apply(); version.value++ }

    /** Zmienia się po każdym zapisie (także po pobraniu z Google) – ekran Magazyn odświeża stan. */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun load(ctx: Context): Map<PalType, StockEntry> = loadDoc(ctx).entries()

    /** Nowy stan (inwentaryzacja): od teraz odejmowane są tylko nowe zamówienia. */
    fun setStock(ctx: Context, t: PalType, value: Double, now: Long = System.currentTimeMillis()) {
        saveDoc(ctx, loadDoc(ctx).withSet(t, value, now)); pushSoon(ctx)
    }

    /** Dostawa do magazynu: +n sztuk (bez zmiany chwili liczenia). */
    fun addDelivery(ctx: Context, t: PalType, n: Double, now: Long = System.currentTimeMillis()) {
        saveDoc(ctx, loadDoc(ctx).withDelivery(t, n, now)); pushSoon(ctx)
    }

    private fun pushSoon(ctx: Context) {
        if (Prefs(ctx).signedIn) pl.motak.zamowienia.sync.SyncWorker.syncNow(ctx)
    }

    /** Id osobnej listy Google Tasks z magazynem (nie jest listą zamówień). */
    fun listId(ctx: Context): String? = sp(ctx).getString("list_id", null)
    fun setListId(ctx: Context, id: String?) { sp(ctx).edit().putString("list_id", id).apply() }

    /** Osobna lista w Google Tasks – nigdy nie jest listą zamówień. */
    const val LIST_TITLE = "DrewList – Magazyn"
    /** Zadanie z liniami stanu w notatkach. */
    const val TASK_TITLE = "📦 Magazyn palet (DrewList)"
    fun isStockList(title: String?): Boolean = title?.trim() == LIST_TITLE
    fun isStockTask(title: String?): Boolean = title.orEmpty().contains("Magazyn palet (DrewList)")
}

/** Wpisanie stanu (inwentaryzacja) jednego rodzaju. */
data class StockSet(val value: Double, val at: Long)
/** Dostawa +amount palet danego rodzaju. */
data class StockDelivery(val type: PalType, val amount: Double, val at: Long)

/**
 * v1.68: zapis magazynu w notatkach zadania Google Tasks (i lokalnie), np.:
 *   Stan 25 cm: 20 | 2026-11-01T10:00:00Z
 *   Dostawa 25 cm: +5 | 2026-11-02T08:00:00Z
 * Scalanie urządzeń: dla każdego rodzaju wygrywa najnowszy „Stan”; dostawy są sumowane (bez duplikatów)
 * i liczą się tylko te po tym stanie.
 */
data class StockDoc(val sets: Map<PalType, StockSet> = emptyMap(), val deliveries: List<StockDelivery> = emptyList()) {
    val isEmpty: Boolean get() = sets.isEmpty() && deliveries.isEmpty()

    fun entries(): Map<PalType, StockEntry> = PalType.values().associateWith { t ->
        val s = sets[t] ?: return@associateWith StockEntry()
        StockEntry(s.value + deliveries.filter { it.type == t && it.at >= s.at }.sumOf { it.amount }, s.at)
    }

    fun withSet(t: PalType, value: Double, now: Long) = StockDoc(sets + (t to StockSet(value, now)), deliveries).normalized()
    fun withDelivery(t: PalType, n: Double, now: Long) =
        if (sets[t] == null) withSet(t, n, now) else StockDoc(sets, deliveries + StockDelivery(t, n, now)).normalized()

    /** Bez dostaw sprzed bieżącego stanu, bez duplikatów, w stałej kolejności. */
    fun normalized(): StockDoc = StockDoc(sets,
        deliveries.filter { d -> sets[d.type]?.let { d.at >= it.at } ?: false }.distinct().sortedWith(compareBy({ it.type.ordinal }, { it.at }, { it.amount })))

    fun serialize(): String = buildString {
        append("DrewList – stan magazynu palet. Linie zapisuje aplikacja (nie zmieniaj ręcznie).")
        for (t in PalType.values()) {
            val s = sets[t] ?: continue
            append("\nStan ").append(t.short).append(": ").append(num(s.value)).append(" | ").append(java.time.Instant.ofEpochMilli(s.at))
            deliveries.filter { it.type == t }.forEach { d ->
                append("\nDostawa ").append(t.short).append(": +").append(num(d.amount)).append(" | ").append(java.time.Instant.ofEpochMilli(d.at))
            }
        }
    }

    companion object {
        private val lineRe = Regex("""^\s*(stan|dostawa)\s+(25\s*cm|33\s*cm|ścinki|scinki)\s*:\s*\+?\s*([\d.,]+)\s*\|\s*(\S+)\s*$""", RegexOption.IGNORE_CASE)
        private fun num(v: Double) = if (v == Math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()
        private fun typeOf(s: String): PalType = when {
            s.startsWith("25") -> PalType.P25
            s.startsWith("33") -> PalType.P33
            else -> PalType.SCINKI
        }

        fun parse(notes: String?): StockDoc {
            val sets = HashMap<PalType, StockSet>()
            val dels = ArrayList<StockDelivery>()
            for (l in notes.orEmpty().lines()) {
                val m = lineRe.find(l) ?: continue
                val v = m.groupValues[3].replace(',', '.').toDoubleOrNull() ?: continue
                val at = runCatching { java.time.Instant.parse(m.groupValues[4]).toEpochMilli() }.getOrNull() ?: continue
                val t = typeOf(m.groupValues[2].lowercase())
                if (m.groupValues[1].equals("stan", ignoreCase = true)) {
                    if (v >= 0 && (sets[t]?.at ?: Long.MIN_VALUE) < at) sets[t] = StockSet(v, at)
                } else if (v > 0) dels += StockDelivery(t, v, at)
            }
            return StockDoc(sets, dels).normalized()
        }

        /** Scalenie lokalnej kopii i zadania z Google: najnowszy stan na rodzaj + suma dostaw. */
        fun merge(a: StockDoc, b: StockDoc): StockDoc {
            val sets = PalType.values().mapNotNull { t ->
                listOfNotNull(a.sets[t], b.sets[t]).maxWithOrNull(compareBy<StockSet>({ it.at }, { it.value }))?.let { t to it }
            }.toMap()
            return StockDoc(sets, a.deliveries + b.deliveries).normalized()
        }
    }
}
