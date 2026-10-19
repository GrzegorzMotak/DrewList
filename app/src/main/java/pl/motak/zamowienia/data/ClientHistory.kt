package pl.motak.zamowienia.data

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Jedna pozycja historii klienta (z bazy zamówień albo z lokalnych statystyk). */
data class HistoryEntry(
    val title: String,
    val date: LocalDate?,
    val kind: Kind,
    val mp: Double,
    val address: String?,
    val orderLocalId: Long?,
    /** Zapłaci później (nieopłacone). */
    val payLater: Boolean = false,
    /** Data zapłaty (po "Zapłacono"). */
    val paidDate: LocalDate? = null,
    /** Uwagi (bez linii Tel:/Adres:/meta) – do „Powtórz”. */
    val notes: String? = null,
    val vip: Boolean = false,
    /** Cena własna (całkowita) zamówienia. */
    val ownPrice: Double? = null,
    val office: Boolean = false,
    val assortment: Assortment = Assortment.DREWNO,
    /** Numery telefonów zamówienia (pierwszy = główny). */
    val phones: List<String> = emptyList(),
    /** Dokument (paragon / faktura + NIP). */
    val doc: DocInfo? = null,
    /** Ostrzeżenie z notatek zadania (null = brak). */
    val warning: String? = null,
    /** Opis VIP (np. „teść”). */
    val vipDesc: String? = null,
    val vipColor: VipColor = VipColor.ORANGE,
    /** Wszystkie adresy zamówienia (pierwszy = podstawowy). */
    val addresses: List<String> = emptyList(),
    /** Dostawa (zł) z notatek. */
    val delivery: Double? = null,
) {
    enum class Kind { OPEN, DONE, CANCELLED }
}

/** v1.62: podpowiedzi adresów z historii (entries – najnowsze pierwsze). */
fun suggestAddresses(entries: List<HistoryEntry>, max: Int = 8): List<String> =
    entries.asSequence().flatMap { e -> (e.addresses.ifEmpty { listOfNotNull(e.address) }).asSequence() + listOfNotNull(e.address).asSequence() }
        .flatMap { NotesFields.splitAddresses(it).asSequence() }.map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }.take(max).toList()

/** Historia klienta: wszystkie listy, także zrealizowane i usunięte w Google (statystyki). */
data class ClientHistory(val phone: String, val entries: List<HistoryEntry>, val prices: Prices? = null) {
    private val unpaid get() = entries.filter { it.payLater && it.kind != HistoryEntry.Kind.CANCELLED }
    val unpaidCount: Int get() = unpaid.size
    val unpaidMp: Double get() = unpaid.sumOf { it.mp }
    /** Kwota do zapłaty wg bieżących cen (null, gdy brak cen). */
    val unpaidAmount: Double? get() = prices?.let { p -> unpaid.sumOf { e -> e.ownPrice ?: (Stats.units(e.title) * (p.forTitle(e.title) ?: 0.0)) } }

    /** "Do zapłaty: 2 zam. • 15 mp • 4 500,00 zł" albo null. */
    fun unpaidLabel(): String? = if (unpaidCount == 0) null else
        "Do zapłaty: " + plural(unpaidCount, "zamówienie", "zamówienia", "zamówień") +
            (if (unpaidMp > 0) " • " + Stats.fmtMp(unpaidMp) else "") +
            (unpaidAmount?.takeIf { it > 0 }?.let { " • " + Stats.fmtMoney(it) } ?: "")

    val doneCount: Int get() = entries.count { it.kind == HistoryEntry.Kind.DONE }
    val openCount: Int get() = entries.count { it.kind == HistoryEntry.Kind.OPEN }
    val cancelledCount: Int get() = entries.count { it.kind == HistoryEntry.Kind.CANCELLED }
    val totalMp: Double get() = entries.filter { it.kind == HistoryEntry.Kind.DONE }.sumOf { it.mp }
    /** Ostatnie zamówienie (bez rezygnacji) – do "Powtórz". */
    val last: HistoryEntry? get() = entries.firstOrNull { it.kind != HistoryEntry.Kind.CANCELLED }
    val lastAddress: String? get() = entries.firstNotNullOfOrNull { it.address?.takeIf { a -> a.isNotBlank() } }
    val isEmpty: Boolean get() = entries.isEmpty()
    /** v1.62: wszystkie dotychczasowe adresy klienta – najnowsze pierwsze, bez powtórzeń (wielkość liter / spacje bez znaczenia). */
    val addressSuggestions: List<String> get() = suggestAddresses(entries)

    /** "Ostatnio: 10mp 25cm (12.05.2026)" */
    fun lastLabel(): String? = last?.let { e -> "Ostatnio: ${e.title.ifBlank { "(bez tytułu)" }}" + (e.date?.let { " (${fmt(it)})" } ?: "") }

    /** "4 zamówienia • 37,5 mp • 1 rezygnacja" */
    fun summary(): String = buildList {
        add(plural(doneCount, "zrealizowane zamówienie", "zrealizowane zamówienia", "zrealizowanych zamówień"))
        if (totalMp > 0) add(Stats.fmtMp(totalMp))
        if (openCount > 0) add("$openCount do realizacji")
        if (cancelledCount > 0) add(plural(cancelledCount, "rezygnacja", "rezygnacje", "rezygnacji"))
    }.joinToString(" • ")

    companion object {
        private val dateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        fun fmt(d: LocalDate): String = d.format(dateFmt)

        fun plural(n: Int, one: String, few: String, many: String): String = "$n " + when {
            n == 1 -> one
            n % 10 in 2..4 && n % 100 !in 12..14 -> few
            else -> many
        }

        private fun parseInstant(s: String?): Instant? = s?.let { runCatching { Instant.parse(it) }.getOrNull() }

        /** Czysta funkcja (testowalna): łączy zamówienia z bazy i wpisy statystyk bez zamówienia. */
        fun build(phone: String, orders: List<Order>, deliveries: List<Delivery>, zone: ZoneId = ZoneId.systemDefault(), prices: Prices? = null): ClientHistory {
            val fromOrders = orders.filter { !it.deleted }.map { o ->
                val kind = when {
                    o.isCancelled -> HistoryEntry.Kind.CANCELLED
                    o.isCompleted -> HistoryEntry.Kind.DONE
                    else -> HistoryEntry.Kind.OPEN
                }
                val date = if (o.isCompleted) DeliveryLog.completionDate(o, zone)
                else (NotesFields.created(o.notes, zone) ?: parseInstant(o.createdAt))?.atZone(zone)?.toLocalDate()
                    ?: o.due?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                HistoryEntry(o.title, date, kind, Stats.mp(o.title), NotesFields.address(o.notes), o.localId, NotesFields.isPayLater(o.notes),
                    NotesFields.paidAt(o.notes, zone)?.atZone(zone)?.toLocalDate(),
                    NotesFields.preview(o.notes).ifBlank { null },
                    NotesFields.isVip(o.notes), NotesFields.price(o.notes), NotesFields.isOffice(o.notes), Assortment.of(o.title, o.notes), PhoneUtils.fromColumn(o.phones), NotesFields.doc(o.notes), NotesFields.warning(o.notes), NotesFields.vipDesc(o.notes), NotesFields.vipColor(o.notes),
                    NotesFields.addresses(o.notes), NotesFields.delivery(o.notes))
            }
            val known = orders.map { it.localId }.toSet()
            val knownRemote = orders.mapNotNull { it.remoteId }.toSet()
            val fromStats = deliveries.filter { it.orderLocalId !in known && (it.remoteId == null || it.remoteId !in knownRemote) }.map { d ->
                HistoryEntry(d.title, runCatching { LocalDate.parse(d.completedDate) }.getOrNull(), HistoryEntry.Kind.DONE, d.mp, d.address, null)
            }
            // najnowsze pierwsze; otwarte (bez daty) na górze
            val all = (fromOrders + fromStats).sortedWith(
                compareByDescending<HistoryEntry> { it.date ?: LocalDate.MAX }
            )
            return ClientHistory(phone, all, prices)
        }
    }
}

class ClientHistoryRepo(context: Context) {
    private val db = AppDatabase.get(context)
    private val prefs = Prefs(context)

    /** Historia dla numeru (null, gdy numer nieprawidłowy). Wywoływać poza wątkiem UI. */
    suspend fun forPhone(raw: String?, excludeLocalId: Long? = null): ClientHistory? {
        val n = PhoneUtils.normalize(raw) ?: return null
        var orders = db.orders().byPhone(n)
        // drugi numer klienta: dołącz zamówienia pod pozostałymi numerami tych zamówień
        val others = orders.flatMap { PhoneUtils.fromColumn(it.phones) }.distinct().filter { it != n }
        for (o in others) orders = orders + db.orders().byPhone(o)
        orders = orders.distinctBy { it.localId }.filter { it.localId != excludeLocalId }
        val deliveries = (listOf(n) + others).flatMap { db.deliveries().byPhone(it) }.distinctBy { it.id }
            .filter { it.orderLocalId != excludeLocalId }
        return ClientHistory.build(n, orders, deliveries, prices = Prices.from(prefs))
    }
}
