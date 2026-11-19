package pl.motak.zamowienia.data

import android.content.Context

/**
 * v1.68–1.75: rodzaj palety w magazynie.
 * Wbudowane: suche 25/33 cm, ścinki, mokre 25/33 cm, mokre ścinki.
 * Własne gatunki: mokre (wpis pierwsze) i suche (po przeniesieniu) – [StockId.Wood].
 */
enum class PalType(val label: String, val short: String) {
    // short = klucz sync Tasks (nie zmieniać); label = pełny opis w UI
    P25("Palety Buk 25 cm", "25 cm"),
    P33("Palety Buk 33 cm", "33 cm"),
    SCINKI("Palety Ścinki", "ścinki"),
    MOKRE25("Palety mokre 25 cm", "mokre 25 cm"),
    MOKRE33("Palety mokre 33 cm", "mokre 33 cm"),
    MOKRE_SCINKI("Palety mokre Ścinki", "mokre ścinki");

    val isWet: Boolean get() = this == MOKRE25 || this == MOKRE33 || this == MOKRE_SCINKI
    val matchingDry: PalType? get() = when (this) {
        MOKRE25 -> P25
        MOKRE33 -> P33
        MOKRE_SCINKI -> SCINKI
        else -> null
    }

    companion object {
        fun forLength(len: String): PalType? = when (len.replace(" ", "").lowercase()) {
            "25cm" -> P25
            "33cm" -> P33
            else -> null
        }
        fun wetForLength(len: String): PalType? = when (len.replace(" ", "").lowercase()) {
            "25cm" -> MOKRE25
            "33cm" -> MOKRE33
            else -> null
        }
        fun ofShort(s: String): PalType? {
            val n = s.trim().lowercase().replace(Regex("""\s+"""), " ")
            val compact = n.replace(" ", "")
            // legacy „mokre” (bez długości) → obsłuż w idOfShort / migracji, nie tutaj
            return values().firstOrNull {
                it.short.lowercase() == n || it.short.replace(" ", "").lowercase() == compact
            }
        }
    }
}

/** Identyfikator wiersza magazynu: wbudowany [PalType] albo własny gatunek (mokry/suchy). */
sealed class StockId {
    abstract val label: String
    abstract val short: String
    abstract val key: String
    abstract val isWet: Boolean

    data class Builtin(val type: PalType) : StockId() {
        override val label get() = type.label
        override val short get() = type.short
        override val key get() = "b:${type.name}"
        override val isWet get() = type.isWet
    }

    /**
     * Własny gatunek. [wet]=true → produkcja mokra (wpis w Magazynie);
     * false → suche po przeniesieniu / sprzedaży.
     */
    data class Wood(val name: String, val wet: Boolean = false) : StockId() {
        val norm: String get() = normalize(name)
        override val short get() = if (wet) "mokre ${display(name)}" else display(name)
        override val label get() = if (wet) "Palety ${title(name)} (mokre)" else "Palety ${title(name)} (suche)"
        override val key get() = if (wet) "ww:$norm" else "w:$norm"
        override val isWet get() = wet
        fun asDry() = Wood(display(name), wet = false)
        fun asWet() = Wood(display(name), wet = true)
        companion object {
            fun normalize(s: String): String {
                val n = s.trim().lowercase().replace(Regex("""\s+"""), " ").replace("czeresnia", "czereśnia")
                return n
            }
            fun display(s: String) = normalize(s)
            /** „olcha” → „Olcha” (etykieta UI). */
            fun title(s: String): String = display(s).replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(java.util.Locale.forLanguageTag("pl-PL")) else it.toString()
            }
        }
    }

    companion object {
        val builtins: List<StockId> = PalType.values().map { Builtin(it) }
        fun wood(name: String, wet: Boolean = false) = Wood(Wood.display(name), wet)
        fun builtin(t: PalType) = Builtin(t)
        fun fromKey(key: String): StockId? = StockDoc.idOfShortFromKey(key)
    }
}

/** Krótka nazwa wiersza na liście Magazynu: „Buk 25 cm”, „Ścinki”, „Olcha”. */
fun StockId.rowName(): String = when (this) {
    is StockId.Builtin -> when (type) {
        PalType.P25, PalType.MOKRE25 -> "Buk 25 cm"
        PalType.P33, PalType.MOKRE33 -> "Buk 33 cm"
        PalType.SCINKI, PalType.MOKRE_SCINKI -> "Ścinki"
    }
    is StockId.Wood -> StockId.Wood.title(name)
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
    /** Część [ordered] już wliczona w [deducted] (otwarte zamówienia po wpisaniu stanu). */
    val deductedOpen: Double = 0.0,
    /** Gdy ustawione (tryb księgi), [free] to po prostu ta liczba — bez ponownego odejmowania zamówień. */
    val ledgerFree: Double? = null,
) {
    val available: Double get() = entered - deducted
    val negative: Boolean get() = since > 0 && (ledgerFree ?: available) < 0
    val type: PalType? get() = (id as? StockId.Builtin)?.type
    /**
     * Liczba wolnych palet. W starym modelu: „Po zamówieniach” minus otwarte.
     * W księdze: wpisany stan ([ledgerFree]), bo zamówienia już go zmieniły.
     * null = brak wpisanego stanu.
     */
    val free: Double? get() = when {
        ledgerFree != null -> ledgerFree
        since <= 0 -> null
        else -> (available - ordered).coerceAtLeast(0.0)
    }
}

/** Pozycja do przycisku w formularzu palet (długość, ścinki albo gatunek). */
data class PalletChoice(
    val id: StockId,
    val label: String,
    val free: Double,
    val length: String = "",
    val woodKind: String = "",
    val scinki: Boolean = false,
    val wet: Boolean = false,
) {
    /** Brak wolnych sztuk – przycisk szary, nadal można wybrać. */
    val exhausted: Boolean get() = free <= 0.0
    companion object {
        fun of(id: StockId, free: Double): PalletChoice {
            val (label, length, wood, scinki) = when (id) {
                is StockId.Builtin -> when (id.type) {
                    PalType.P25, PalType.MOKRE25 -> Quad("25 cm", "25cm", "", false)
                    PalType.P33, PalType.MOKRE33 -> Quad("33 cm", "33cm", "", false)
                    PalType.SCINKI, PalType.MOKRE_SCINKI -> Quad("Ścinki", "", "", true)
                }
                is StockId.Wood -> Quad(StockId.Wood.title(id.name), "", id.name, false)
            }
            return PalletChoice(id, label, free, length, wood, scinki, id.isWet)
        }
        private data class Quad(val a: String, val b: String, val c: String, val d: Boolean)
    }
}

/**
 * Magazyn: suche 25/33, mokre 25/33, ścinki, gatunki mokre→suche.
 * Po migracji do księgi każdy wiersz trzyma jedną liczbę wolnych palet;
 * nowe zamówienie odejmuje, anulowanie/usunięcie oddaje, ukończenie nie rusza stanu.
 */
object Warehouse {
    private val scinkiRe = Regex("""ścink|scink""", RegexOption.IGNORE_CASE)
    private val partSrcRe = Regex("""^\s*częściowa\s*:.*z\s+zamówienia\s+(\S+)\s*$""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val dryMokreRe = Regex("""(?<![a-ząćęłńóśźż])mokre(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
    val SUGGESTED_WOODS = listOf("olcha", "czereśnia")
    const val LEGACY_MOKRE_NOTE =
        "Uwaga (v1.71): stary stan „mokre” zapisano jako mokre 25 cm – uzupełnij mokre 33 cm ręcznie, jeśli trzeba."

    fun type(title: String?): PalType? = (stockId(title, emptySet()) as? StockId.Builtin)?.type

    /**
     * Rodzaj magazynu z tytułu.
     * Priorytet: ścinki → gatunek mokry/suchy → mokre 25/33 → suche 25/33.
     */
    fun stockId(title: String?, knownWoods: Set<String> = emptySet()): StockId? {
        if (Assortment.ofTitle(title) != Assortment.PALETY) return null
        val t = title.orEmpty()
        val ot = OrderTitle.parse(title, Assortment.PALETY)
        if (ot.palScinki || scinkiRe.containsMatchIn(t)) {
            val wetSc = ot.dry.equals("mokre", true) || dryMokreRe.containsMatchIn(t)
            return StockId.builtin(if (wetSc) PalType.MOKRE_SCINKI else PalType.SCINKI)
        }
        val wood = ot.woodKind.ifBlank { null }?.let { StockId.Wood.normalize(it) }
            ?: detectWoodToken(t, knownWoods)
        val wet = ot.dry.equals("mokre", true) || dryMokreRe.containsMatchIn(t)
        if (wood != null) return StockId.wood(wood, wet = wet)
        if (wet) {
            return when (ot.length) {
                "25cm" -> StockId.builtin(PalType.MOKRE25)
                "33cm" -> StockId.builtin(PalType.MOKRE33)
                else -> StockId.builtin(PalType.MOKRE25) // legacy „Npal mokre” bez długości
            }
        }
        return when (ot.length) {
            "25cm" -> StockId.builtin(PalType.P25)
            "33cm" -> StockId.builtin(PalType.P33)
            else -> null
        }
    }

    private fun detectWoodToken(title: String, known: Set<String>): String? {
        if (known.isEmpty()) return null
        for (k in known) {
            if (Regex("""(?<![\p{L}\p{N}])${Regex.escape(k)}(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE).containsMatchIn(title)) return k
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

    fun knownWoodNorms(stock: Map<StockId, StockEntry>): Set<String> =
        stock.keys.mapNotNull { (it as? StockId.Wood)?.norm }.toSet()

    fun rows(orders: List<Order>, stock: Map<StockId, StockEntry>): List<StockRow> {
        val known = knownWoodNorms(stock)
        val all = live(orders)
        // v1.75: mokre i suche tego samego gatunku = osobne asortymenty – tylko wpisane wiersze.
        // Mokre bez suchego: „＋ Dodaj rodzaj drewna”; suche po „Przenieś na suche”.
        val woodIds = stock.keys.filterIsInstance<StockId.Wood>()
            .sortedWith(compareBy({ it.norm }, { !it.wet }))
        val ids = (StockId.builtins + woodIds).distinctBy { it.key }
        return ids.map { id -> rowFor(id, all, stock, known) }
    }

    private fun rowFor(id: StockId, all: List<Order>, stock: Map<StockId, StockEntry>, known: Set<String>): StockRow {
        val mine = all.filter { sameId(stockId(it.title, known), id) }
        val e = stock[id] ?: StockEntry()
        val afterStock = if (e.since <= 0) emptyList() else mine.filter { (effectiveCreatedMs(it, all) ?: 0L) >= e.since }
        val deducted = afterStock.sumOf { qty(it.title) }
        val open = mine.filter { !it.isCompleted }
        val deductedOpen = afterStock.filter { !it.isCompleted }.sumOf { qty(it.title) }
        return StockRow(id, e.base, e.since, deducted, open.sumOf { qty(it.title) }, open.size, deductedOpen)
    }

    private fun sameId(a: StockId?, b: StockId): Boolean = a != null && a.key == b.key

    /** Otwarte zamówienia Palety bez rozpoznanego stockId (np. 40cm) – do listy w podsumowaniu Magazynu. */
    fun otherOpenOrders(orders: List<Order>, stock: Map<StockId, StockEntry> = emptyMap()): List<Order> {
        val known = knownWoodNorms(stock)
        return live(orders).filter {
            !it.isCompleted && Assortment.ofTitle(it.title) == Assortment.PALETY && stockId(it.title, known) == null
        }.sortedWith(compareBy<Order> { it.due ?: "￿" }.thenBy { it.title.lowercase() })
    }

    fun otherOpen(orders: List<Order>, stock: Map<StockId, StockEntry> = emptyMap()): Double =
        otherOpenOrders(orders, stock).sumOf { qty(it.title) }

    fun preview(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?, newTitle: String, now: Long = System.currentTimeMillis()): Pair<StockId, Double>? =
        previewFromAvailable(availableForForm(orders, stock, editing), stock, newTitle)

    /** Jak [preview], ale na wcześniej wyliczonej mapie wolnych sztuk (bez ponownego [rows] przy każdej zmianie tytułu). */
    fun previewFromAvailable(available: Map<StockId, Double?>, stock: Map<StockId, StockEntry>, newTitle: String): Pair<StockId, Double>? {
        val known = knownWoodNorms(stock)
        val t = stockId(newTitle, known) ?: return null
        val e = stock[t] ?: return null
        if (e.since <= 0) return null
        val left = available[t] ?: return null
        return t to (left - qty(newTitle))
    }

    /**
     * Wolne sztuki na formularzu (i w panelu połączenia).
     * [ledger]=false: stary wzór (Po zamówieniach − otwarte) — testy i stan sprzed migracji.
     * [ledger]=true: liczba z wiersza (już po odjęciach); przy edycji dodajemy z powrotem ilość tego zamówienia.
     */
    fun availableForForm(
        orders: List<Order>,
        stock: Map<StockId, StockEntry>,
        editing: Order?,
        ledger: Boolean = false,
        deductions: List<StockDeduction> = emptyList(),
    ): Map<StockId, Double?> {
        if (ledger) {
            val result = stock.filter { it.value.since > 0 }.mapValues { it.value.base }.toMutableMap<StockId, Double?>()
            if (editing != null && !editing.deleted && !editing.isCancelled) {
                val d = WarehouseLedger.find(deductions, editing)
                val known = knownWoodNorms(stock)
                val id = d?.let { StockId.fromKey(it.stockKey) } ?: stockId(editing.title, known)
                val q = d?.qty ?: qty(editing.title)
                if (id != null && q > 0) result[id] = (result[id] ?: 0.0) + q
            }
            return result
        }
        val result = rows(orders, stock).associate { it.id to it.free }.toMutableMap()
        if (editing != null) {
            val known = knownWoodNorms(stock)
            val id = stockId(editing.title, known)
            val cur = if (id != null) result[id] else null
            if (id != null && cur != null) result[id] = cur + qty(editing.title)
        }
        return result
    }

    /** Wariant z aktualnego [StockDoc] (po migracji używa księgi). */
    fun availableForForm(ctx: android.content.Context, orders: List<Order>, editing: Order?): Map<StockId, Double?> {
        val doc = loadDoc(ctx)
        return availableForForm(orders, doc.entries(), editing, doc.ledger)
    }

    /** Wiersze listy Magazynu: tylko wpisane stany, liczba = wolne palety. */
    fun displayRows(stock: Map<StockId, StockEntry>): List<StockRow> {
        fun orderKey(id: StockId): String = when (id) {
            is StockId.Builtin -> when (id.type) {
                PalType.P25, PalType.MOKRE25 -> "0"
                PalType.P33, PalType.MOKRE33 -> "1"
                PalType.SCINKI, PalType.MOKRE_SCINKI -> "2"
                else -> "9"
            }
            is StockId.Wood -> "3:${id.norm}"
        }
        return stock.filter { it.value.since > 0 }.map { (id, e) ->
            StockRow(id, e.base, e.since, deducted = 0.0, ordered = 0.0, orderedN = 0, ledgerFree = e.base)
        }.sortedWith(compareBy({ it.id.isWet }, { orderKey(it.id) }))
    }

    fun availableBuiltins(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?): Map<PalType, Double?> =
        availableForForm(orders, stock, editing).mapNotNull { (k, v) -> (k as? StockId.Builtin)?.type?.let { it to v } }.toMap()

    /** Gatunki z wpisanym stanem (mokre i/lub suche) – chipy w formularzu. */
    fun availableWoods(orders: List<Order>, stock: Map<StockId, StockEntry>, editing: Order?): List<Pair<StockId.Wood, Double>> =
        availableForForm(orders, stock, editing).mapNotNull { (k, v) ->
            if (k is StockId.Wood && v != null) k to v else null
        }.sortedWith(compareBy({ it.first.norm }, { !it.first.wet }))

    fun level(available: Double): Int = when { available <= 0.0 -> 2; available <= LOW -> 1; else -> 0 }
    const val LOW = 5.0
    fun tileLabel(available: Double?): String = available?.let { "${fmt(it)} szt." } ?: "— szt."
    fun fmt(v: Double): String = Stats.fmtNum(v)

    /**
     * Opcje do przycisków w formularzu palet po wyborze Suche/Mokre:
     * długości 25/33, ścinki i gatunki z wpisanym stanem, z liczbą wolnych sztuk.
     * [current] – aktualny wybór (np. przy edycji), pokazywany nawet bez stanu w magazynie.
     */
    fun palletChoices(avail: Map<StockId, Double?>, wet: Boolean, current: StockId? = null): List<PalletChoice> {
        val builtins = if (wet) listOf(PalType.MOKRE25, PalType.MOKRE33, PalType.MOKRE_SCINKI)
            else listOf(PalType.P25, PalType.P33, PalType.SCINKI)
        val woods = avail.keys.filterIsInstance<StockId.Wood>().filter { it.wet == wet }.sortedBy { it.norm }
        val ordered: List<StockId> = builtins.map { StockId.builtin(it) } + woods
        val out = LinkedHashMap<String, PalletChoice>()
        fun add(id: StockId, free: Double) { out[id.key] = PalletChoice.of(id, free) }
        for (id in ordered) {
            val v = avail[id]
            if (v == null && current?.key != id.key) continue
            add(id, v ?: 0.0)
        }
        if (current != null && current.isWet == wet && current.key !in out) add(current, avail[current] ?: 0.0)
        return out.values.toList()
    }

    /**
     * Podsumowanie Magazynu (v1.76): tylko asortymenty z wpisanym stanem i dostępne > 0.
     * Obok w UI: ile już zamówionych (niezrealizowanych).
     */
    fun summaryAvailable(rows: List<StockRow>): List<StockRow> =
        rows.filter { it.since > 0 && it.available > 0 }

    /** Suma dostępnych w karcie Suche/Mokre – tylko wpisane pule (także 0 / ujemne). */
    fun cardTotal(rows: List<StockRow>): Double? {
        val with = rows.filter { it.since > 0 }
        if (with.isEmpty()) return null
        return with.sumOf { it.available }
    }

    /** Tekst wartości wiersza podsumowania: dostępne + zamówione. */
    fun summaryLine(r: StockRow): String =
        "${fmt(r.available)} pal · zamówione ${fmt(r.ordered)} pal (${r.orderedN})"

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
        var amt = n
        if (n < 0) {
            val cur = (loadDoc(ctx).entries()[id]?.base ?: 0.0)
            amt = -minOf(-n, cur.coerceAtLeast(0.0))
            if (amt == 0.0) return
        }
        saveDoc(ctx, loadDoc(ctx).withDelivery(id, amt, now)); pushSoon(ctx)
    }
    fun addDelivery(ctx: Context, t: PalType, n: Double, now: Long = System.currentTimeMillis()) =
        addDelivery(ctx, StockId.builtin(t), n, now)

    /**
     * Gatunek – zawsze wpis do puli MOKREJ (produkcja). Działa też, gdy sucha pula tego gatunku
     * już istnieje (np. po migracji z v1.71 albo po „Przenieś na suche”) – wtedy tylko uzupełnia mokre.
     */
    fun addWoodType(ctx: Context, name: String, initial: Double, now: Long = System.currentTimeMillis()) {
        val n = name.trim(); if (n.isEmpty()) return
        setStock(ctx, StockId.wood(n, wet = true), initial.coerceAtLeast(0.0), now)
    }

    /** Normy gatunków z wpisanym stanem mokrym (dialog „Dodaj” blokuje tylko te). */
    fun existingWetWoodNorms(stock: Map<StockId, StockEntry>): Set<String> =
        stock.keys.mapNotNull { id ->
            val w = id as? StockId.Wood ?: return@mapNotNull null
            if (w.wet && (stock[w]?.since ?: 0L) > 0) w.norm else null
        }.toSet()

    /** Czy wiersz to stały rodzaj (25/33/ścinki/mokre…) – nie usuwa się z listy, tylko czyści stan. */
    fun isCoreStock(id: StockId): Boolean = id is StockId.Builtin

    /** Z prostej listy można usunąć każdy wiersz (potem „+ Dodaj rodzaj”). */
    fun canDeleteStock(id: StockId): Boolean = true

    /** Czy da się zmienić nazwę (tylko własne gatunki). */
    fun canRenameStock(id: StockId): Boolean = id is StockId.Wood

    /** Wyczyść stan wiersza (builtin lub drewno) – wiersz core zostaje, stan „nie wpisany”. Sync: tombstone. */
    fun clearStock(ctx: Context, id: StockId, now: Long = System.currentTimeMillis()) {
        saveDoc(ctx, loadDoc(ctx).withClear(id, now)); pushSoon(ctx)
    }

    /**
     * Usuwa jeden wiersz własnego gatunku (tylko mokry albo tylko suchy).
     * Para mokry/suchy to osobne asortymenty – druga strona zostaje. Stałych nie usuwa.
     * @return null = OK, inaczej komunikat
     */
    fun removeWoodType(ctx: Context, id: StockId, now: Long = System.currentTimeMillis()): String? {
        saveDoc(ctx, loadDoc(ctx).withClear(id, now)); pushSoon(ctx)
        return null
    }

    /** Usuwa wiersz z listy i kasuje znaczniki odjęć tego rodzaju. */
    suspend fun removeRow(ctx: Context, id: StockId, now: Long = System.currentTimeMillis()): String? {
        saveDoc(ctx, loadDoc(ctx).withClear(id, now)); pushSoon(ctx)
        AppDatabase.get(ctx).stockDeductions().deleteStock(id.key)
        return null
    }

    /** Pierwsze otwarcie: stary liczony stan → jedna liczba wolnych + wpisy bazowe otwartych zamówień. */
    suspend fun ensureLedger(ctx: Context, now: Long = System.currentTimeMillis()) {
        val doc = loadDoc(ctx)
        if (doc.ledger) return
        val db = AppDatabase.get(ctx)
        val r = WarehouseLedger.migrate(doc, db.orders().all(), now, db.stockDeductions().all())
        persistLedger(ctx, r)
    }

    /** Zapis / edycja / anulowanie / usunięcie zamówienia — idempotentne. */
    suspend fun onOrderChanged(ctx: Context, prev: Order?, current: Order?, now: Long = System.currentTimeMillis()) {
        ensureLedger(ctx, now)
        val db = AppDatabase.get(ctx)
        val r = WarehouseLedger.apply(loadDoc(ctx), db.stockDeductions().all(), prev, current, now)
        persistLedger(ctx, r)
    }

    /** Wpisanie liczby wolnych palet (dotknięcie pigułki). Otwarte zamówienia tego wiersza stają się bazą. */
    suspend fun setFree(ctx: Context, id: StockId, value: Double, orders: List<Order>, now: Long = System.currentTimeMillis()) {
        ensureLedger(ctx, now)
        val db = AppDatabase.get(ctx)
        val r = WarehouseLedger.setFree(loadDoc(ctx), db.stockDeductions().all(), id, value.coerceAtLeast(0.0), orders, now)
        persistLedger(ctx, r)
    }

    private suspend fun persistLedger(ctx: Context, r: WarehouseLedger.Result) {
        if (r.docChanged || r.doc.ledger != loadDoc(ctx).ledger) {
            saveDoc(ctx, r.doc)
            if (r.docChanged) pushSoon(ctx)
        }
        val dao = AppDatabase.get(ctx).stockDeductions()
        val have = dao.all().map { it.orderKey }.toSet()
        val wantKeys = r.deductions.map { it.orderKey }.toSet()
        for (k in have - wantKeys) dao.deleteKey(k)
        if (r.deductions.isNotEmpty()) dao.upsertAll(r.deductions)
    }

    /**
     * Zmienia nazwę gatunku (mokry + suchy razem). [newName] nie może kolidować z innym gatunkiem.
     * @return null = OK
     */
    fun renameWoodType(ctx: Context, id: StockId, newName: String, now: Long = System.currentTimeMillis()): String? {
        val w = id as? StockId.Wood ?: return "Zmienić nazwę można tylko własnemu gatunkowi"
        val to = newName.trim(); if (to.isEmpty()) return "Podaj nową nazwę"
        val toNorm = StockId.Wood.normalize(to)
        if (toNorm == w.norm) return null
        val doc = loadDoc(ctx)
        val taken = doc.sets.keys.mapNotNull { (it as? StockId.Wood)?.norm }.toSet()
        if (toNorm in taken) return "Gatunek „${StockId.Wood.display(to)}” już jest na liście"
        saveDoc(ctx, doc.withRenameWood(w.norm, to, now)); pushSoon(ctx)
        return null
    }

    fun isWetStock(id: StockId): Boolean = id.isWet

    /** Cel suchej puli dla danego mokrego wiersza (dopasowana długość / ten sam gatunek). */
    fun dryTargetFor(from: StockId): StockId? = when (from) {
        is StockId.Builtin -> from.type.matchingDry?.let { StockId.builtin(it) }
        is StockId.Wood -> if (from.wet) from.asDry() else null
        else -> null
    }

    fun dryTransferTargets(from: StockId, stock: Map<StockId, StockEntry> = emptyMap()): List<StockId> {
        val primary = dryTargetFor(from) ?: return emptyList()
        // dla długości: tylko matching dry; dla gatunku: tylko ten sam gatunek suchy
        return listOf(primary)
    }

    fun isDryTransferTarget(from: StockId, to: StockId): Boolean =
        dryTargetFor(from)?.key == to.key

    /**
     * Przenosi [qty] z mokrego [from] do odpowiadającej puli suchej.
     * @return null = OK, inaczej komunikat
     */
    fun transferWetToDry(
        ctx: Context, from: StockId, qty: Double, mokreAvailable: Double,
        to: StockId? = null, now: Long = System.currentTimeMillis(),
    ): String? {
        if (!from.isWet) return "Przenosić można tylko z puli mokrych"
        if (qty <= 0) return "Podaj liczbę palet większą od zera"
        val target = to ?: dryTargetFor(from) ?: return "Brak puli suchej dla tego rodzaju"
        if (!isDryTransferTarget(from, target)) return "Cel musi być suchą pulą tego samego rodzaju"
        val doc = loadDoc(ctx)
        val e = doc.entries()[from]
        if (e == null || e.since <= 0) return "Najpierw wpisz stan tej puli mokrych"
        if (qty > mokreAvailable + 1e-9) return "Za dużo – na stanie mokrych jest ${fmt(mokreAvailable)} pal"
        saveDoc(ctx, doc.withWetToDry(from, qty, target, now))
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
 *   Stan 25 cm: 20 | …
 *   Stan mokre 25 cm: 8 | …
 *   Stan mokre olcha: 5 | …
 *   Stan olcha: 2 | …          (suche po przeniesieniu)
 *   Dostawa mokre 25 cm: -3 | …
 *   Dostawa 25 cm: +3 | …
 */
data class StockDoc(
    val sets: Map<StockId, StockSet> = emptyMap(),
    val deliveries: List<StockDelivery> = emptyList(),
    val migrationNote: String? = null,
    /** Tombstones: klucz StockId.key → czas usunięcia/czyszczenia. Sync nie wskrzesza starszych wpisów. */
    val removed: Map<String, Long> = emptyMap(),
    /** true = liczby to wolne palety (księga), nie stary „wpisany stan”. */
    val ledger: Boolean = false,
) {
    fun asLedger(): StockDoc = if (ledger) this else copy(ledger = true)

    val isEmpty: Boolean get() = sets.isEmpty() && deliveries.isEmpty() && removed.isEmpty()

    fun entries(): Map<StockId, StockEntry> = sets.keys.associateWith { id ->
        val s = sets[id]!!
        StockEntry(s.value + deliveries.filter { same(it.id, id) && it.at >= s.at }.sumOf { it.amount }, s.at)
    }

    private fun same(a: StockId, b: StockId) = a.key == b.key

    fun withSet(id: StockId, value: Double, now: Long): StockDoc {
        val rem = removed.toMutableMap()
        rem.remove(id.key)
        // ustawienie stanu zdejmuje też tombstone pary mokry/suchy tylko dla tego key
        return StockDoc(sets + (id to StockSet(value, now)), deliveries, migrationNote, rem, ledger).normalized()
    }
    fun withSet(t: PalType, value: Double, now: Long) = withSet(StockId.builtin(t), value, now)
    fun withDelivery(id: StockId, n: Double, now: Long): StockDoc {
        if (n == 0.0) return normalized()
        if (sets.keys.none { same(it, id) }) return if (n > 0) withSet(id, n, now) else normalized()
        return StockDoc(sets, deliveries + StockDelivery(id, n, now), migrationNote, removed, ledger).normalized()
    }
    fun withDelivery(t: PalType, n: Double, now: Long) = withDelivery(StockId.builtin(t), n, now)

    fun withWetToDry(from: StockId, qty: Double, to: StockId, now: Long): StockDoc {
        require(qty > 0.0)
        require(from.isWet)
        require(Warehouse.isDryTransferTarget(from, to))
        return withDelivery(from, -qty, now).withDelivery(to, qty, now)
    }

    /** Czyści stan wiersza (builtin zostaje w UI jako „nie wpisany”; własny gatunek też). Sync: Usunięto. */
    fun withClear(id: StockId, now: Long): StockDoc {
        val newSets = sets.filterKeys { it.key != id.key }
        val newDels = deliveries.filter { it.id.key != id.key }
        return StockDoc(newSets, newDels, migrationNote, removed + (id.key to now), ledger).normalized()
    }

    /** Usuwa jeden wiersz własnego gatunku (mokry albo suchy) i stawia tombstone tylko dla niego. */
    fun withRemoveWood(wood: StockId.Wood, now: Long): StockDoc {
        val newSets = sets.filterKeys { it.key != wood.key }
        val newDels = deliveries.filter { it.id.key != wood.key }
        return StockDoc(newSets, newDels, migrationNote, removed + (wood.key to now), ledger).normalized()
    }

    /** Zmienia nazwę gatunku (mokry + suchy). Stare klucze dostają tombstone. */
    fun withRenameWood(fromNorm: String, toName: String, now: Long): StockDoc {
        val toNorm = StockId.Wood.normalize(toName)
        if (toNorm == fromNorm) return normalized()
        val fromWet = StockId.wood(fromNorm, wet = true)
        val fromDry = StockId.wood(fromNorm, wet = false)
        val toWet = StockId.wood(toName, wet = true)
        val toDry = StockId.wood(toName, wet = false)
        val newSets = sets.toMutableMap()
        sets[fromWet]?.let { newSets[toWet] = it }; newSets.remove(fromWet)
        sets[fromDry]?.let { newSets[toDry] = it }; newSets.remove(fromDry)
        val newDels = deliveries.map { d ->
            when (d.id.key) {
                fromWet.key -> d.copy(id = toWet)
                fromDry.key -> d.copy(id = toDry)
                else -> d
            }
        }
        val rem = removed.toMutableMap()
        rem[fromWet.key] = now; rem[fromDry.key] = now
        rem.remove(toWet.key); rem.remove(toDry.key)
        return StockDoc(newSets, newDels, migrationNote, rem, ledger).normalized()
    }

    fun normalized(): StockDoc {
        val uniqSets = LinkedHashMap<String, Pair<StockId, StockSet>>()
        for ((id, s) in sets) {
            // pomiń wpisy „wskrzeszone” starsze niż tombstone
            val tomb = removed[id.key]
            if (tomb != null && s.at < tomb) continue
            val prev = uniqSets[id.key]
            if (prev == null || prev.second.at < s.at || (prev.second.at == s.at && prev.second.value < s.value))
                uniqSets[id.key] = id to s
        }
        val setByKey = uniqSets.mapValues { it.value.second }
        val idByKey = uniqSets.mapValues { it.value.first }
        val setMap = uniqSets.values.associate { it.first to it.second }
        val dels = deliveries
            .filter { d ->
                val tomb = removed[d.id.key]
                if (tomb != null && d.at < tomb) return@filter false
                setByKey[d.id.key]?.let { d.at >= it.at } == true
            }
            .map { d -> StockDelivery(idByKey[d.id.key] ?: d.id, d.amount, d.at) }
            .distinctBy { Triple(it.id.key, it.at, it.amount) }
            .sortedWith(compareBy({ it.id.key }, { it.at }, { it.amount }))
        // tombstones tylko dla kluczy bez aktywnego setu (lub nowsze niż set – ale te już odfiltrowane)
        val rem = removed.filter { (k, at) ->
            val s = setByKey[k]
            s == null || at > s.at
        }
        return StockDoc(setMap, dels, migrationNote, rem, ledger)
    }

    fun serialize(): String = buildString {
        append("DrewList – stan magazynu palet. Linie zapisuje aplikacja (nie zmieniaj ręcznie).")
        if (ledger) append("\n").append(LEDGER_LINE)
        migrationNote?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
        val woodKeys = sets.keys.filterIsInstance<StockId.Wood>()
            .sortedWith(compareBy({ it.norm }, { !it.wet }))
            .map { it.key }
        val order = StockId.builtins.map { it.key } + woodKeys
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
        for ((k, at) in removed.toList().sortedBy { it.first }) {
            val id = idOfShortFromKey(k) ?: continue
            append("\nUsunięto ").append(id.short).append(": ").append(java.time.Instant.ofEpochMilli(at))
        }
    }

    companion object {
        private val lineRe = Regex(
            """^\s*(stan|dostawa)\s+(.+?)\s*:\s*\+?\s*(-?[\d.,]+)\s*\|\s*(\S+)\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private val removedRe = Regex(
            """^\s*usunięto\s+(.+?)\s*:\s*(\S+)\s*$""",
            RegexOption.IGNORE_CASE,
        )
        private val legacyMokreLine = Regex("""(?im)^\s*(stan|dostawa)\s+mokre\s*:""")
        private fun num(v: Double) = if (v == Math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()

        fun idOfShort(s: String): StockId {
            val n = s.trim().lowercase().replace(Regex("""\s+"""), " ")
            val compact = n.replace(" ", "")
            // legacy „mokre” bez cm → mokre 25 cm
            if (n == "mokre" || compact == "mokre") return StockId.builtin(PalType.MOKRE25)
            PalType.ofShort(s)?.let { return StockId.builtin(it) }
            // „mokre olcha” / „mokre czereśnia”
            if (n.startsWith("mokre ")) {
                val rest = n.removePrefix("mokre ").trim()
                if (rest.isNotEmpty() && PalType.ofShort(rest) == null && !rest.matches(Regex("""\d+\s*cm""")))
                    return StockId.wood(rest, wet = true)
            }
            return StockId.wood(s, wet = false)
        }

        /** Odtwórz StockId z klucza „b:SCINKI” / „w:olcha” / „ww:olcha”. */
        fun idOfShortFromKey(key: String): StockId? = when {
            key.startsWith("b:") -> runCatching { StockId.builtin(PalType.valueOf(key.removePrefix("b:"))) }.getOrNull()
            key.startsWith("ww:") -> StockId.wood(key.removePrefix("ww:"), wet = true)
            key.startsWith("w:") -> StockId.wood(key.removePrefix("w:"), wet = false)
            else -> null
        }

        const val LEDGER_LINE = "Tryb: wolne palety"

        fun parse(notes: String?): StockDoc {
            val raw = notes.orEmpty()
            val legacy = legacyMokreLine.containsMatchIn(raw)
            val ledger = raw.lineSequence().any { it.trim().equals(LEDGER_LINE, ignoreCase = true) }
            val sets = LinkedHashMap<String, Pair<StockId, StockSet>>()
            val dels = ArrayList<StockDelivery>()
            val rem = LinkedHashMap<String, Long>()
            for (l in raw.lines()) {
                val rm = removedRe.find(l)
                if (rm != null) {
                    val id = idOfShort(rm.groupValues[1])
                    val at = runCatching { java.time.Instant.parse(rm.groupValues[2]).toEpochMilli() }.getOrNull() ?: continue
                    val prev = rem[id.key]
                    if (prev == null || prev < at) rem[id.key] = at
                    continue
                }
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
            val note = when {
                raw.contains(Warehouse.LEGACY_MOKRE_NOTE) -> Warehouse.LEGACY_MOKRE_NOTE
                legacy -> Warehouse.LEGACY_MOKRE_NOTE
                else -> null
            }
            return StockDoc(sets.values.associate { it.first to it.second }, dels, note, rem, ledger).normalized()
        }

        fun merge(a: StockDoc, b: StockDoc): StockDoc {
            // tombstones: najnowszy czas wygrywa
            val remKeys = (a.removed.keys + b.removed.keys).toSet()
            val rem = remKeys.associateWith { k -> maxOf(a.removed[k] ?: 0L, b.removed[k] ?: 0L) }
            val keys = (a.sets.keys.map { it.key } + b.sets.keys.map { it.key }).toSet()
            val aBy = a.sets.entries.associateBy { it.key.key }
            val bBy = b.sets.entries.associateBy { it.key.key }
            val sets = keys.mapNotNull { k ->
                val ca = aBy[k]; val cb = bBy[k]
                val best = listOfNotNull(ca?.value, cb?.value).maxWithOrNull(compareBy<StockSet>({ it.at }, { it.value })) ?: return@mapNotNull null
                val tomb = rem[k]
                if (tomb != null && best.at < tomb) return@mapNotNull null
                val id = ca?.key ?: cb!!.key
                id to best
            }.toMap()
            val note = a.migrationNote ?: b.migrationNote
            return StockDoc(sets, a.deliveries + b.deliveries, note, rem, a.ledger || b.ledger).normalized()
        }
    }
}
