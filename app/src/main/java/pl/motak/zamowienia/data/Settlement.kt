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

    /** v1.61: wydatek z saszetki (amount > 0, odejmowany) lub korekta kwoty (correction = true, amount ze znakiem). */
    data class Expense(val id: Long, val at: Long, val amount: Double, val desc: String, val correction: Boolean = false)

    private val pl = Locale.forLanguageTag("pl-PL")

    /** Wpływ wpisu na saszetkę: wydatek odejmuje, korekta dodaje (ze znakiem). */
    fun effect(e: Expense): Double = if (e.correction) e.amount else -e.amount
    /** Saszetka = gotówka − wydatki ± korekty. */
    fun balance(lines: List<Line>, ex: List<Expense>): Double = lines.sumOf { it.amount } + ex.sumOf { effect(it) }
    fun since(ex: List<Expense>, sinceMs: Long): List<Expense> = ex.filter { it.at > sinceMs }.sortedBy { it.at }
    fun dayOf(e: Expense, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(e.at).atZone(zone).toLocalDate()
    /** Korekta ustawiająca saszetkę dokładnie na [target]. */
    fun correctionTo(target: Double, current: Double, note: String, now: Long): Expense =
        Expense(now, now, Math.round((target - current) * 100) / 100.0, note.trim(), correction = true)
    private fun signed(v: Double) = (if (v > 0) "+" else if (v < 0) "-" else "") + fmtZl(kotlin.math.abs(v))
    /** „Wydatki: -150 zł (przegląd)” / „Korekta: +50 zł (pomyłka)”. */
    fun expenseLine(e: Expense): String = (if (e.correction) "Korekta: " else "Wydatki: ") + signed(effect(e)) + (e.desc.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")

    private const val ERS = '\u001e'
    private const val EUS = '\u001f'
    fun encodeExpenses(l: List<Expense>): String = l.joinToString(ERS.toString()) { "${it.id}$EUS${it.at}$EUS${it.amount}$EUS${if (it.correction) 1 else 0}$EUS${it.desc.replace(ERS, ' ').replace(EUS, ' ')}" }
    fun decodeExpenses(s: String?): List<Expense> = s.orEmpty().split(ERS).filter { it.isNotBlank() }.mapNotNull { r ->
        val p = r.split(EUS, limit = 5)
        if (p.size < 5) null else Expense(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toLongOrNull() ?: return@mapNotNull null,
            p[2].toDoubleOrNull() ?: return@mapNotNull null, p[4], p[3] == "1")
    }

    /** Chwila zapłaty: „Zapłacono:” → „Zrealizowano:” → znacznik ukończenia z Google. */
    fun paidInstant(o: Order, zone: ZoneId = ZoneId.systemDefault()): Instant? =
        NotesFields.paidAt(o.notes, zone) ?: NotesFields.completed(o.notes, zone)
            ?: o.completedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }

    fun isCash(o: Order): Boolean =
        o.isCompleted && !o.deleted && !o.isCancelled && !o.isPayLater && !NotesFields.isOffice(o.notes)

    /** Gotówka po dniach od [sinceMs] (wyłącznie później niż moment ostatniego rozliczenia). */
    fun cashLines(orders: List<Order>, sinceMs: Long, prices: Prices, zone: ZoneId = ZoneId.systemDefault()): List<Line> =
        (orders.filter { isCash(it) }
            .distinctBy { it.remoteId ?: "local:${it.localId}" }
            .mapNotNull { o -> paidInstant(o, zone)?.takeIf { it.toEpochMilli() > sinceMs }?.let { i -> i.atZone(zone).toLocalDate() to Math.max(0.0, Stats.amount(o, prices) - Installments.paid(o.notes)) } } +
            // v1.67: raty zapłacone gotówką – w dniu wpłaty
            orders.filter { it.isCompleted && !it.deleted && !it.isCancelled }
                .distinctBy { it.remoteId ?: "local:${it.localId}" }
                .flatMap { o -> Installments.list(o.notes, zone).filter { it.cash && it.at.toEpochMilli() > sinceMs }.map { it.at.atZone(zone).toLocalDate() to it.amount } })
            .groupBy({ it.first }, { it.second })
            .map { (d, l) -> Line(d, l.sum(), l.size) }
            .sortedBy { it.date }

    /** Praca dnia: kursy (zrealizowane zamówienia), mp drewna + ścinek, palety, dostawy (zł i liczba). */
    data class Work(val date: LocalDate, val count: Int, val mp: Double, val pal: Double, val deliveryZl: Double, val deliveryCount: Int)

    /** Chwila realizacji: „Zrealizowano:” → znacznik ukończenia z Google. */
    fun doneInstant(o: Order, zone: ZoneId = ZoneId.systemDefault()): Instant? =
        NotesFields.completed(o.notes, zone) ?: o.completedAt?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** Zrealizowane (bez rezygnacji) po dniach realizacji od [sinceMs], niezależnie od formy płatności; części dostaw liczą się osobno. */
    fun workLines(orders: List<Order>, sinceMs: Long, zone: ZoneId = ZoneId.systemDefault()): List<Work> =
        orders.filter { it.isCompleted && !it.deleted && !it.isCancelled }
            .distinctBy { it.remoteId ?: "local:${it.localId}" }
            .mapNotNull { o -> doneInstant(o, zone)?.takeIf { it.toEpochMilli() > sinceMs }?.let { it.atZone(zone).toLocalDate() to o } }
            .groupBy({ it.first }, { it.second })
            .map { (d, l) ->
                val dl = l.mapNotNull { NotesFields.delivery(it.notes) }
                Work(d, l.size, l.sumOf { Assortment.drewnoMp(it.title) + Assortment.scinkiMp(it.title) }, l.sumOf { Assortment.pallets(it.title) }, dl.sum(), dl.size)
            }
            .sortedBy { it.date }

    fun sumWork(w: List<Work>): Work? = if (w.isEmpty()) null else
        Work(w.last().date, w.sumOf { it.count }, w.sumOf { it.mp }, w.sumOf { it.pal }, w.sumOf { it.deliveryZl }, w.sumOf { it.deliveryCount })

    /** „3 kursy • 15 mp • 2 pal • dostawy 100 zł (2)”. */
    fun workText(w: Work): String = listOfNotNull(
        w.count.let { it.toString() + " " + (if (it == 1) "kurs" else if (it % 10 in 2..4 && it % 100 !in 12..14) "kursy" else "kursów") },
        Stats.fmtNum(w.mp) + " mp",
        w.pal.takeIf { it > 0 }?.let { Stats.fmtNum(it) + " pal" },
        w.deliveryCount.takeIf { it > 0 }?.let { "dostawy " + fmtZl(w.deliveryZl) + " ($it)" },
    ).joinToString(" • ")

    /** Zaległości: zrealizowane „Zapłaci później” (kto i ile). */
    fun arrears(orders: List<Order>, prices: Prices, nameOf: (Order) -> String): List<Debtor> =
        orders.filter { it.isCompleted && !it.deleted && !it.isCancelled && it.isPayLater }
            .distinctBy { it.remoteId ?: "local:${it.localId}" }
            .map { Debtor(nameOf(it), Installments.remaining(Stats.amount(it, prices), it.notes)) }
            .filter { it.amount > 0.0 }

    /** "4 250 zł" (bez groszy, gdy kwota jest całkowita). */
    fun fmtZl(v: Double): String {
        val whole = kotlin.math.abs(v - Math.round(v)) < 0.005
        val s = if (whole) java.text.DecimalFormat("#,##0", java.text.DecimalFormatSymbols(pl).apply { groupingSeparator = ' ' }).format(Math.round(v))
        else java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols(pl).apply { groupingSeparator = ' ' }).format(v)
        return "$s zł"
    }

    /** „Pon 12.10”. */
    fun dayLabel(d: LocalDate): String = d.dayOfWeek.getDisplayName(TextStyle.SHORT, pl).replaceFirstChar { it.uppercase() }.trimEnd('.') + " " + d.format(DateTimeFormatter.ofPattern("dd.MM"))
    private fun dayLong(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, pl).replaceFirstChar { it.uppercase() } + " " + d.format(DateTimeFormatter.ofPattern("dd.MM.yy"))

    /** Skrót nazwy do SMS-a (max [max] znaków). */
    fun shortName(s: String, max: Int = 16): String = s.trim().let { if (it.length <= max) it else it.take(max - 1).trimEnd() + "…" }

    /**
     * Treść SMS: linia na każdy dzień („Poniedziałek 12.10.26: 1 500 zł”), potem „Suma: …”.
     * Potem (opcjonalnie) różnica z policzonej gotówki oraz zaległości: suma i kto ile jest winien.
     */
    fun smsText(lines: List<Line>, counted: Double?, arrears: List<Debtor>, maxDebtors: Int = 6, today: LocalDate = LocalDate.now(), expenses: List<Expense> = emptyList()): String {
        val total = balance(lines, expenses)
        val sb = StringBuilder()
        if (lines.isEmpty()) sb.append(dayLong(today)).append(": 0 zł")
        else lines.forEachIndexed { i, l -> if (i > 0) sb.append('\n'); sb.append(dayLong(l.date)).append(": ").append(fmtZl(l.amount)) }
        expenses.forEach { sb.append('\n').append(expenseLine(it)) }
        sb.append("\nSuma: ").append(fmtZl(total))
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

    /** Wpis historii „Saszetka rozliczona”: oczekiwana kwota, faktycznie oddana (null = tyle co oczekiwano) i różnica. */
    fun settledText(lines: List<Line>, expected: Double, handed: Double?, expenses: List<Expense> = emptyList()): String {
        val sb = StringBuilder("Saszetka rozliczona\n")
        if (lines.isEmpty()) sb.append("(brak dni)") else sb.append(lines.joinToString("\n") { dayLong(it.date) + ": " + fmtZl(it.amount) })
        expenses.forEach { sb.append('\n').append(expenseLine(it)) }
        sb.append("\nSuma: ").append(fmtZl(expected))
        if (handed != null) {
            sb.append("\nOddano: ").append(fmtZl(handed))
            val d = handed - expected
            if (kotlin.math.abs(d) >= 0.005) sb.append(" (").append(if (d > 0) "+" else "").append(fmtZl(d)).append(")")
        }
        return sb.toString()
    }

    /**
     * v1.66: treść SMS po „Saszetka rozliczona” – dni, wydatki, suma / oddano,
     * plus podsumowanie pracy (kursy, mp, palety, dostawy), gdy dostępne.
     */
    fun settledSmsText(
        lines: List<Line>,
        expected: Double,
        handed: Double?,
        expenses: List<Expense> = emptyList(),
        work: List<Work> = emptyList(),
    ): String {
        val sb = StringBuilder(settledText(lines, expected, handed, expenses))
        sumWork(work)?.let { sb.append('\n').append(workText(it)) }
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
    fun pruneHistory(h: List<Entry>, nowMs: Long, days: Int = 30): List<Entry> =
        h.filter { it.at >= nowMs - days * 86_400_000L }.sortedByDescending { it.at }
}
