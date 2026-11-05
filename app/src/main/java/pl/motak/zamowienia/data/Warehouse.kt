package pl.motak.zamowienia.data

import android.content.Context

/**
 * v1.68–1.71: rodzaj palety w magazynie.
 * Wbudowane: 25 cm, 33 cm, ze ścinkami, mokre.
 * Własne gatunki drewna (olcha, czereśnia, …) – [StockId.Wood], dodawane w Magazynie.
 */
enum class PalType(val label: String, val short: String) {
    P25("Palety 25 cm", "25 cm"),
    P33("Palety 33 cm", "33 cm"),
    SCINKI("Palety ze ścinkami", "ścinki"),
    MOKRE("Palety mokre", "mokre");

    companion object {
        fun forLength(len: String): PalType? = when (len.replace(" ", "").lowercase()) {
            "25cm" -> P25
            "33cm" -> P33
            else -> null
        }
        fun ofShort(s: String): PalType? {
            val n = s.trim().lowercase().replace(Regex("""\s+"""), " ")
            return values().firstOrNull { it.short.lowercase() == n || it.short.replace(" ", "").lowercase() == n.replace(" ", "") }
        }
    }
}

/** Identyfikator wiersza magazynu: wbudowany [PalType] albo własny gatunek drewna. */
sealed class StockId {
    abstract val label: String
    abstract val short: String
    abstract val key: String

    data class Builtin(val type: PalType) : StockId() {
        override val label get() = type.label
        override val short get() = type.short
        override val key get() = "b:${type.name}"
    }

    /** [name] – wyświetlana nazwa gatunku (np. „olcha”); porównania po [norm]. */
    data class Wood(val name: String) : StockId() {
        val norm: String get() = normalize(name)
        override val short get() = display(name)
        override val label get() = "Palety – $short"
        override val key get() = "w:$norm"
        companion object {
            fun normalize(s: String): String {
                val n = s.trim().lowercase().replace(Regex("""\s+"""), " ").replace("czeresnia", "czereśnia")
                return n
            }
            fun display(s: String) = normalize(s)
        }
    }

    companion object {
        val builtins: List<StockId> = PalType.values().map { Builtin(it) }
        fun wood(name: String) = Wood(Wood.display(name))
        fun builtin(t: PalType) = Builtin(t)
    }
}

/** Wpisany stan jednego rodzaju: [base] sztuk w chwili [since] (ms). */
data class StockEntry(val base: Double = 0.0, val since: Long = 0L)

/** Wiersz ekranu Magazyn. */
data class StockRow(
    val id: StockId,
    val entered: Double,
    val since: Long,
    val deducted: Double,
    val ordered: Double,
    val orderedN: Int,
) {
    val available: Double get() = entered - deducted
    val negative: Boolean get() = since > 0 && available < 0
    /** Compat v1.68: tylko wbudowane rodzaje (null dla własnego drewna). */
    val type: PalType? get() = (id as? StockId.Builtin)?.type
}

/**
 * Magazyn palet (25/33/ścinki/mokre + własne gatunki drewna).
 * Stan LICZONY: wpisany stan − palety z zamówień dodanych po wpisaniu stanu.
 */
object Warehouse {
    private val scinkiRe = Regex("""ścink|scink""", RegexOption.IGNORE_CASE)
    private val partSrcRe = Regex("""^\s*częściowa\s*:.*z\s+zamówienia\s+(\S+)\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val dryMokreRe = Regex("""(?<![a-ząćęłńóśźż])mokre(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
    /** Sugerowane nazwy w dialogu „Dodaj rodzaj drewna”. */
    val SUGGESTED_WOODS = listOf("olcha", "czereśnia")

    fun type(title: String?): PalType? = (stockId(title, emptySet()) as? StockId.Builtin)?.type

    /**
     * Rodzaj magazynu z tytułu. [knownWoods] = znormalizowane nazwy własnych gatunków
     * (ze stanu / dokumentu); bez listy rozpoznajemy tylko token po „Npal”, który nie jest
     * długością / suchością / ścinkami.
     */
    fun stockId(title: String?, knownWoods: Set<String> = emptySet()): StockId? {
        if (Assortment.ofTitle(title) != Assortment.PALETY) return null
        val t = title.orEmpty()
        val ot = OrderTitle.parse(title, Assortment.PALETY)
        if (ot.palScinki || scinkiRe.containsMatchIn(t)) return StockId.builtin(PalType.SCINKI)
        val wood = ot.woodKind.ifBlank { null }?.let { StockId.Wood.normalize(it) }
            ?: detectWoodToken(t, knownWoods)
        if (wood != null) return StockId.wood(wood)
        if (ot.dry.equals("mokre", true) || dryMokreRe.containsMatchIn(t)) return StockId.builtin(PalType.MOKRE)
        return when (ot.length) {
            "25cm" -> StockId.builtin(PalType.P25)
            "33cm" -> StockId.builtin(PalType.P33)
            else -> null
        }
    }

    private fun detectWoodToken(title: String, known: Set<String>): String? {
        if (known.isNotEmpty()) {
            for (k in known) {
                if (Regex("""(?<![\p{L}\p{N}])${Regex.escape(k)}(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE).containsMatchIn(title)) return k
            }
        }
        return null
    }

    fun qty(title: String?): Double = Assortment.pallets(title)

    private fun key(o: Order) = o.remoteId ?: "local:${o.localId}"

    fun live(orders: List<Order>): List<Order> = orders.filter { !it.deleted && !it.isCancelled }
        .groupBy { key(it) }.map { (_, d) -> d.maxBy { it.localUpdatedAt } }

    fun createdMs(o: Order): Long? =
        (o.createdAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() } ?: NotesFields.created(o.notes))?.toEpochMilli()

    fun effectiveCreatedMs(o: Order, all: List<Order>, depth: Int = 0): Long? {
        val src = partSrcRe.find(o.notes)?.groupValues?.get(1)
        if (src != null && depth < 5) {
            val s = all.firstOrNull { it.localId != o.localId && (it.remoteId == src || "local:${it.localId}" == src) }
            if (s != null) return effectiveCreatedMs(s, all, depth + 1)
        }
        return createdMs(o)
    }

    fun rows(orders: List<Order>, stock: Map<StockId, StockEntry>): List<StockRow> {
        val known = stock.keys.mapNotNull { (it as? StockId.Wood)?.norm }.toSet()
        val all = live(orders)
        val ids = (StockId.builtins + stock.keys.filterIsInstance<StockId.Wood>()).distinctBy { it.key }
        return ids.map { id -> rowFor(id, all, stock, known) }
    }

    private fun rowFor(id: StockId, all: List<Order>, stock: Map<StockId, StockEntry>, known: Set<String>): StockRow {
        val mine = all.filter { sameId(stockId(it.title, known), id) }
        val e = stock[id] ?: StockEntry()
        val deducted = if (e.since <= 0) 0.0 else mine.filter { (effectiveCreatedMs(it, all) ?: 0L) >= e.since }.sumOf { qty(it.title) }
        val open = mine.filter { !it.isCompleted }
        return StockRow(id, e.base, e.since, deducted, open.sumOf { qty(it.title) }, open.size)
    }

    private fun sameId(a: StockId?, b: StockId): Boolean = when {
        a == null -> false
        a is StockId.Builtin && b is StockId.Builtin -> a.type == b.type
        a is StockId.Wood && b is StockId.Wood -> a.norm == b.norm
        else -> false
    }

    fun otherOpen(orders: List<Order>, stock: Map<StockId, StockEntry> = emptyMap()): Double {
        val known = stock.keys.mapNotNull { (it as? StockId.Wood)?.norm }.toSet()
        return live(orders).filter {
            !it.isCompleted && Assortment.ofTitle(it.title) == Assortment.PALETY && stockId(it.title, known) == null
        }.sumOf { qty(it.title) }
    }

    fun preview(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?, newTitle: String, now: Long = System.currentTimeMillis()): Pair<StockId, Double>? {
        val known = stock.keys.mapNotNull { (it as? StockId.Wood)?.norm }.toSet()
        val t = stockId(newTitle, known) ?: return null
        val e = stock[t] ?: return null
        if (e.since <= 0) return null
        val others = orders.filter { editing == null || (it.localId != editing.localId && (editing.remoteId == null || it.remoteId != editing.remoteId)) }
        val row = rows(others, stock).first { sameId(it.id, t) }
        val created = editing?.let { effectiveCreatedMs(it, orders) } ?: now
        val add = if (created >= e.since) qty(newTitle) else 0.0
        return t to (row.available - add)
    }

    fun availableForForm(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?): Map<StockId, Double?> {
        val others = orders.filter { editing == null || (it.localId != editing.localId && (editing.remoteId == null || it.remoteId != editing.remoteId)) }
        return rows(others, stock).associate { it.id to (if (it.since > 0) it.available else null) }
    }

    /** Compat: mapa tylko wbudowanych (długości / ścinki / mokre). */
    fun availableBuiltins(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?): Map<PalType, Double?> =
        availableForForm(orders, stock, editing).mapNotNull { (k, v) -> (k as? StockId.Builtin)?.type?.let { it to v } }.toMap()

    /** Własne gatunki z wpisanym stanem – do chipów w formularzu drewna (także gdy available = 0). */
    fun availableWoods(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?): List<Pair<StockId.Wood, Double>> =
        availableForForm(orders, stock, editing).mapNotNull { (k, v) ->
            if (k is StockId.Wood && v != null) k to v else null
        }.sortedBy { it.first.norm }

    fun level(available: Double): Int = when { available <= 0.0 -> 2; available <= LOW -> 1; else -> 0 }
    const val LOW = 5.0
    fun tileLabel(available: Double?): String = available?.let { "${fmt(it)} szt." } ?: "— szt."
    fun fmt(v: Double): String = Stats.fmtNum(v)

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("warehouse", Context.MODE_PRIVATE)
    fun loadDoc(ctx: Context): StockDoc = StockDoc.parse(sp(ctx).getString("doc", null))
    fun saveDoc(ctx: Context, d: StockDoc) { sp(ctx).edit().putString("doc", d.serialize()).apply(); version.value++ }
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun load(ctx: Context): Map<StockId, StockEntry> = loadDoc(ctx).entries()

    fun setStock(ctx: Context, id: StockId, value: Double, now: Long = System.currentTimeMillis()) {
        saveDoc(ctx, loadDoc(ctx).withSet(id, value, now)); pushSoon(ctx)
    }
    fun setStock(ctx: Context, t: PalType, value: Double, now: Long = System.currentTimeMillis()) =
        setStock(ctx, StockId.builtin(t), value, now)

    fun addDelivery(ctx: Context, id: StockId, n: Double, now: Long = System.currentTimeMillis()) {
        saveDoc(ctx, loadDoc(ctx).withDelivery(id, n, now)); pushSoon(ctx)
    }
    fun addDelivery(ctx: Context, t: PalType, n: Double, now: Long = System.currentTimeMillis()) =
        addDelivery(ctx, StockId.builtin(t), n, now)

    /** Dodaje własny gatunek z początkowym stanem (dialog w Magazynie). */
    fun addWoodType(ctx: Context, name: String, initial: Double, now: Long = System.currentTimeMillis()) {
        val n = name.trim(); if (n.isEmpty()) return
        setStock(ctx, StockId.wood(n), initial.coerceAtLeast(0.0), now)
    }

    /** Cele przeniesienia mokre → suche: 25 cm, 33 cm oraz własne gatunki z Magazynu. */
    fun isDryTransferTarget(id: StockId): Boolean = when (id) {
        is StockId.Builtin -> id.type == PalType.P25 || id.type == PalType.P33
        is StockId.Wood -> true
    }

    fun dryTransferTargets(stock: Map<StockId, StockEntry>): List<StockId> {
        val woods = stock.keys.filterIsInstance<StockId.Wood>().sortedBy { it.norm }
        return listOf(StockId.builtin(PalType.P25), StockId.builtin(PalType.P33)) + woods
    }

    /**
     * Przenosi [qty] palet z puli mokrych do [to] (25/33/gatunek).
     * @param mokreAvailable bieżący „stan po zamówieniach” mokrych (z wiersza Magazynu)
     * @return null = OK, inaczej komunikat błędu (np. za duża ilość)
     */
    fun transferWetToDry(ctx: Context, qty: Double, to: StockId, mokreAvailable: Double, now: Long = System.currentTimeMillis()): String? {
        if (qty <= 0) return "Podaj liczbę palet większą od zera"
        if (!isDryTransferTarget(to)) return "Wybierz pulę suchych (25 cm, 33 cm lub gatunek)"
        val doc = loadDoc(ctx)
        val mokre = StockId.builtin(PalType.MOKRE)
        val e = doc.entries()[mokre]
        if (e == null || e.since <= 0) return "Najpierw wpisz stan palet mokrych"
        if (qty > mokreAvailable + 1e-9) return "Za dużo – na stanie mokrych jest ${fmt(mokreAvailable)} pal"
        saveDoc(ctx, doc.withWetToDry(qty, to, now))
        pushSoon(ctx)
        return null
    }

    private fun pushSoon(ctx: Context) {
        if (Prefs(ctx).signedIn) pl.motak.zamowienia.sync.SyncWorker.syncNow(ctx)
    }

    fun listId(ctx: Context): String? = sp(ctx).getString("list_id", null)
    fun setListId(ctx: Context, id: String?) { sp(ctx).edit().putString("list_id", id).apply() }
    const val LIST_TITLE = "DrewList – Magazyn"
    const val TASK_TITLE = "📦 Magazyn palet (DrewList)"
    fun isStockList(title: String?): Boolean = title?.trim() == LIST_TITLE
    fun isStockTask(title: String?): Boolean = title.orEmpty().contains("Magazyn palet (DrewList)")
}

data class StockSet(val value: Double, val at: Long)
data class StockDelivery(val id: StockId, val amount: Double, val at: Long)

/**
 * Zapis magazynu w notatkach Google Tasks, np.:
 *   Stan 25 cm: 20 | 2026-11-01T10:00:00Z
 *   Stan olcha: 5 | …
 *   Stan mokre: 8 | …
 *   Dostawa olcha: +2 | …
 *   Dostawa mokre: -3 | …   (przeniesienie mokre → suche)
 *   Dostawa 25 cm: +3 | …
 */
data class StockDoc(
    val sets: Map<StockId, StockSet> = emptyMap(),
    val deliveries: List<StockDelivery> = emptyList(),
) {
    val isEmpty: Boolean get() = sets.isEmpty() && deliveries.isEmpty()

    fun entries(): Map<StockId, StockEntry> = sets.keys.associateWith { id ->
        val s = sets[id]!!
        StockEntry(s.value + deliveries.filter { same(it.id, id) && it.at >= s.at }.sumOf { it.amount }, s.at)
    }

    private fun same(a: StockId, b: StockId) = a.key == b.key

    fun withSet(id: StockId, value: Double, now: Long) = StockDoc(sets + (id to StockSet(value, now)), deliveries).normalized()
    fun withSet(t: PalType, value: Double, now: Long) = withSet(StockId.builtin(t), value, now)
    fun withDelivery(id: StockId, n: Double, now: Long): StockDoc {
        if (n == 0.0) return normalized()
        // brak wpisanego stanu: dodatnia dostawa = pierwszy Stan; ujemna bez stanu – ignoruj
        if (sets.keys.none { same(it, id) }) return if (n > 0) withSet(id, n, now) else normalized()
        return StockDoc(sets, deliveries + StockDelivery(id, n, now)).normalized()
    }
    fun withDelivery(t: PalType, n: Double, now: Long) = withDelivery(StockId.builtin(t), n, now)

    /**
     * Przeniesienie mokrych → suche: −qty na mokre, +qty na [to] (jako Dostawa).
     * [to] = 25 cm / 33 cm / własny gatunek. Nie zmienia daty inwentaryzacji.
     */
    fun withWetToDry(qty: Double, to: StockId, now: Long): StockDoc {
        require(qty > 0.0)
        require(Warehouse.isDryTransferTarget(to)) { "cel przeniesienia musi być suchą pulą" }
        val mokre = StockId.builtin(PalType.MOKRE)
        return withDelivery(mokre, -qty, now).withDelivery(to, qty, now)
    }

    fun normalized(): StockDoc {
        val uniqSets = LinkedHashMap<String, Pair<StockId, StockSet>>()
        for ((id, s) in sets) {
            val prev = uniqSets[id.key]
            if (prev == null || prev.second.at < s.at || (prev.second.at == s.at && prev.second.value < s.value))
                uniqSets[id.key] = id to s
        }
        val setByKey = uniqSets.mapValues { it.value.second }
        val idByKey = uniqSets.mapValues { it.value.first }
        val setMap = uniqSets.values.associate { it.first to it.second }
        val dels = deliveries
            .filter { d -> setByKey[d.id.key]?.let { d.at >= it.at } == true }
            .map { d -> StockDelivery(idByKey[d.id.key] ?: d.id, d.amount, d.at) }
            .distinctBy { Triple(it.id.key, it.at, it.amount) }
            .sortedWith(compareBy({ it.id.key }, { it.at }, { it.amount }))
        return StockDoc(setMap, dels)
    }

    fun serialize(): String = buildString {
        append("DrewList – stan magazynu palet. Linie zapisuje aplikacja (nie zmieniaj ręcznie).")
        val order = StockId.builtins.map { it.key } + sets.keys.filterIsInstance<StockId.Wood>().map { it.key }.distinct().sorted()
        val byKey = sets.entries.associateBy { it.key.key }
        for (k in order.distinct()) {
            val (id, s) = byKey[k] ?: continue
            append("\nStan ").append(id.short).append(": ").append(num(s.value)).append(" | ").append(java.time.Instant.ofEpochMilli(s.at))
            deliveries.filter { it.id.key == k }.forEach { d ->
                append("\nDostawa ").append(id.short).append(": ")
                if (d.amount >= 0) append("+").append(num(d.amount)) else append(num(d.amount))
                append(" | ").append(java.time.Instant.ofEpochMilli(d.at))
            }
        }
    }

    companion object {
        private val lineRe = Regex(
            """^\s*(stan|dostawa)\s+(.+?)\s*:\s*\+?\s*(-?[\d.,]+)\s*\|\s*(\S+)\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private fun num(v: Double) = if (v == Math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()

        fun idOfShort(s: String): StockId {
            val t = PalType.ofShort(s)
            if (t != null) return StockId.builtin(t)
            return StockId.wood(s)
        }

        fun parse(notes: String?): StockDoc {
            val sets = LinkedHashMap<String, Pair<StockId, StockSet>>()
            val dels = ArrayList<StockDelivery>()
            for (l in notes.orEmpty().lines()) {
                val m = lineRe.find(l) ?: continue
                val v = m.groupValues[3].replace(',', '.').toDoubleOrNull() ?: continue
                val at = runCatching { java.time.Instant.parse(m.groupValues[4]).toEpochMilli() }.getOrNull() ?: continue
                val id = idOfShort(m.groupValues[2])
                if (m.groupValues[1].equals("stan", ignoreCase = true)) {
                    if (v >= 0) {
                        val prev = sets[id.key]
                        if (prev == null || prev.second.at < at) sets[id.key] = id to StockSet(v, at)
                    }
                } else if (v != 0.0) dels += StockDelivery(id, v, at)
            }
            return StockDoc(sets.values.associate { it.first to it.second }, dels).normalized()
        }

        fun merge(a: StockDoc, b: StockDoc): StockDoc {
            val keys = (a.sets.keys.map { it.key } + b.sets.keys.map { it.key }).toSet()
            val aBy = a.sets.entries.associateBy { it.key.key }
            val bBy = b.sets.entries.associateBy { it.key.key }
            val sets = keys.mapNotNull { k ->
                val ca = aBy[k]; val cb = bBy[k]
                val best = listOfNotNull(ca?.value, cb?.value).maxWithOrNull(compareBy<StockSet>({ it.at }, { it.value })) ?: return@mapNotNull null
                val id = ca?.key ?: cb!!.key
                id to best
            }.toMap()
            return StockDoc(sets, a.deliveries + b.deliveries).normalized()
        }
    }
}
