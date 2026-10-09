package pl.motak.zamowienia.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

/** Statystyki ilościowe (bez pieniędzy): zrealizowane dostawy wg dnia / tygodnia / miesiąca / roku. Rezygnacje pomijane. */
object QtyStats {
    enum class Mode(val label: String) { DAY("Dzień"), WEEK("Tydzień"), MONTH("Miesiąc"), YEAR("Rok") }
    enum class Kind(val label: String) { DREWNO("Drewno"), PALETY("Palety"), SCINKI("Ścinki") }

    data class Item(val date: LocalDate, val order: Order, val qty: Qty)
    data class Bucket(val label: String, val from: LocalDate, val to: LocalDate)

    fun items(orders: List<Order>, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Item> =
        orders.filter { it.isCompleted && !it.deleted && !it.isCancelled }
            .groupBy { it.remoteId ?: "local:${it.localId}" }
            .map { (_, d) -> d.maxBy { it.localUpdatedAt } }
            .mapNotNull { o -> Stats.completionDateOrNull(o, zone)?.let { Item(it, o, Stats.qty(o)) } }

    fun inRange(items: List<Item>, from: LocalDate, to: LocalDate) = items.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }
    fun sum(items: List<Item>, from: LocalDate, to: LocalDate): Qty = inRange(items, from, to).fold(Qty()) { a, i -> a + i.qty }

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Zakres okresu dla trybu [mode] zakotwiczony w [anchor]. */
    fun range(mode: Mode, anchor: LocalDate): Pair<LocalDate, LocalDate> = when (mode) {
        Mode.DAY -> anchor to anchor
        Mode.WEEK -> weekStart(anchor).let { it to it.plusDays(6) }
        Mode.MONTH -> YearMonth.from(anchor).let { it.atDay(1) to it.atEndOfMonth() }
        Mode.YEAR -> LocalDate.of(anchor.year, 1, 1) to LocalDate.of(anchor.year, 12, 31)
    }

    /** Przesunięcie okresu o [n] jednostek trybu. */
    fun shift(mode: Mode, anchor: LocalDate, n: Int): LocalDate = when (mode) {
        Mode.DAY -> anchor.plusDays(n.toLong())
        Mode.WEEK -> anchor.plusWeeks(n.toLong())
        Mode.MONTH -> anchor.plusMonths(n.toLong())
        Mode.YEAR -> anchor.plusYears(n.toLong())
    }

    private val dayNames = listOf("pn", "wt", "śr", "cz", "pt", "sb", "nd")
    private val monthNames = listOf("sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru")

    /** Słupki wykresu: DZIEŃ/TYDZIEŃ – 7 dni tygodnia, MIESIĄC – dni miesiąca, ROK – 12 miesięcy. */
    fun buckets(mode: Mode, anchor: LocalDate): List<Bucket> = when (mode) {
        Mode.DAY, Mode.WEEK -> weekStart(anchor).let { s -> (0..6).map { Bucket(dayNames[it], s.plusDays(it.toLong()), s.plusDays(it.toLong())) } }
        Mode.MONTH -> YearMonth.from(anchor).let { m -> (1..m.lengthOfMonth()).map { Bucket("$it", m.atDay(it), m.atDay(it)) } }
        Mode.YEAR -> (1..12).map { Bucket(monthNames[it - 1], YearMonth.of(anchor.year, it).atDay(1), YearMonth.of(anchor.year, it).atEndOfMonth()) }
    }

    fun value(q: Qty, kind: Kind): Double = when (kind) { Kind.DREWNO -> q.mp; Kind.PALETY -> q.pal; Kind.SCINKI -> q.scinki }
    fun series(items: List<Item>, buckets: List<Bucket>, kind: Kind): List<Double> = buckets.map { value(sum(items, it.from, it.to), kind) }
}
