package pl.motak.zamowienia.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Rozliczenie gotówki z szefem: oczekiwana gotówka = zamówienia opłacone gotówką od ostatniego rozliczenia
 * (bez „Biuro”, bez „Zapłaci później”, bez rezygnacji). Czysta logika – testowana jednostkowo.
 */
object Settlement {
    /** Nominały kalkulatora banknotów (monety opcjonalne). */
    val NOTES = listOf(500, 200, 100, 50, 20, 10)
    val COINS = listOf(5, 2, 1)

    data class Line(val date: LocalDate, val amount: Double, val count: Int)
    data class Debtor(val who: String, val amount: Double)
    data class Entry(val at: Long, val total: Double, val text: String)

    private val pl = Locale.forLanguageTag("pl-PL")

    /** Chwila zapłaty: „Zapłacono:” → „Zrealizowano:” → znacznik ukończenia z Google. */
    fun paidInstant(o: Order, zone: ZoneId = ZoneId.systemDefault()): Instant? =
        NotesFields.paidAt(o.notes, zone) ?: NotesFields.completed(o.notes, zone)
            ?: o.completedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }

    fun isCash(o: Order): Boolean =
        o.isCompleted && !o.deleted && !o.isCancelled && !o.isPayLater && !NotesFields.isOffice(o.notes)

    /** Gotówka po dniach od [sinceMs] (wyłącznie później niż moment ostatniego rozliczenia). */
    fun cashLines(orders: List<Order>, sinceMs: Long, prices: Prices, zone: ZoneId = ZoneId.systemDefault()): List<Line> =
        orders.filter { isCash(it) }
            .distinctBy { it.remoteId ?: "local:${it.localId}" }
            .mapNotNull { o -> paidInstant(o, zone)?.takeIf { it.toEpochMilli() > sinceMs }?.let { i -> i.atZone(zone).toLocalDate() to Stats.amount(o, prices) } }
            .groupBy({ it.first }, { it.second })
            .map { (d, l) -> Line(d, l.sum(), l.size) }
            .sortedBy { it.date }

    /** Zaległości: zrealizowane „Zapłaci później” (kto i ile). */
    fun arrears(orders: List<Order>, prices: Prices, nameOf: (Order) -> String): List<Debtor> =
        orders.filter { it.isCompleted && !it.deleted && !it.isCancelled && it.isPayLater }
            .distinctBy { it.remoteId ?: "local:${it.localId}" }
            .map { Debtor(nameOf(it), Stats.amount(it, prices)) }

    /** "4 250 zł" (bez groszy, gdy kwota jest całkowita). */
    fun fmtZl(v: Double): String {
        val whole = kotlin.math.abs(v - Math.round(v)) < 0.005
        val s = if (whole) java.text.DecimalFormat("#,##0", java.text.DecimalFormatSymbols(pl).apply { groupingSeparator = ' ' }).format(Math.round(v))
        else java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols(pl).apply { groupingSeparator = ' ' }).format(v)
        return "$s zł"
    }

    private fun dayLong(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, pl).replaceFirstChar { it.uppercase() } + " " + d.format(DateTimeFormatter.ofPattern("dd.MM.yy"))
    private fun dayShort(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.SHORT, pl).trimEnd('.').replaceFirstChar { it.uppercase() } + " " + d.format(DateTimeFormatter.ofPattern("dd.MM.yy"))

    /** Skrót nazwy do SMS-a (max [max] znaków). */
    fun shortName(s: String, max: Int = 16): String = s.trim().let { if (it.length <= max) it else it.take(max - 1).trimEnd() + "…" }

    /**
     * Treść SMS: najpierw dzień tygodnia i data („Piątek 09.10.26”), potem „Gotówka: 4 250 zł”; kilka dni – linia na dzień + „Gotówka razem”.
     * Potem (opcjonalnie) różnica z policzonej gotówki oraz zaległości: suma i kto ile jest winien.
     */
    fun smsText(lines: List<Line>, counted: Double?, arrears: List<Debtor>, maxDebtors: Int = 6, today: LocalDate = LocalDate.now()): String {
        val total = lines.sumOf { it.amount }
        val sb = StringBuilder()
        sb.append(dayLong(today)).append('\n')
        when {
            lines.isEmpty() -> sb.append("Gotówka: 0 zł")
            lines.size == 1 -> sb.append("Gotówka: ").append(fmtZl(total))
            else -> { lines.forEach { sb.append(dayShort(it.date)).append(": ").append(fmtZl(it.amount)).append('\n') }; sb.append("Gotówka razem: ").append(fmtZl(total)) }
        }
        if (counted != null && kotlin.math.abs(counted - total) >= 0.005) {
            val diff = counted - total
            sb.append("\nW saszetce: ").append(fmtZl(counted)).append(" (").append(if (diff > 0) "+" else "").append(fmtZl(diff)).append(")")
        }
        if (arrears.isNotEmpty()) {
            sb.append("\nDo zapłaty: ").append(fmtZl(arrears.sumOf { it.amount })).append(" (").append(arrears.size).append(" zam.)")
            arrears.sortedByDescending { it.amount }.take(maxDebtors).forEach { sb.append("\n").append(shortName(it.who)).append(": ").append(fmtZl(it.amount)) }
            if (arrears.size > maxDebtors) sb.append("\n+").append(arrears.size - maxDebtors).append(" więcej")
        }
        return sb.toString()
    }

    /** Suma policzona z liczby sztuk (nominał → liczba). */
    fun countedTotal(counts: Map<Int, Int>): Double = counts.entries.sumOf { it.key.toLong() * it.value }.toDouble()

    // ---- historia (ostatnie 5 dni), zapis tekstowy do SharedPreferences
    private const val RS = '\u001e'
    private const val US = '\u001f'
    fun encodeHistory(h: List<Entry>): String = h.joinToString(RS.toString()) { "${it.at}$US${it.total}$US${it.text}" }
    fun decodeHistory(s: String?): List<Entry> = s.orEmpty().split(RS).filter { it.isNotBlank() }.mapNotNull { e ->
        val p = e.split(US, limit = 3)
        if (p.size < 3) null else Entry(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toDoubleOrNull() ?: 0.0, p[2])
    }
    fun pruneHistory(h: List<Entry>, nowMs: Long, days: Int = 5): List<Entry> =
        h.filter { it.at >= nowMs - days * 86_400_000L }.sortedByDescending { it.at }
}
