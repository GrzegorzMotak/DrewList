package pl.motak.zamowienia.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class Period(val mp: Double, val money: Double, val count: Int)

data class StatsResult(
    val today: Period,
    val plannedToday: Period,
    val week: Period,
    val month: Period,
    val year: Period,
    /** mp na każdy dzień bieżącego tygodnia (pn..nd) */
    val weekDays: List<Double>,
    /** mp na każdy miesiąc bieżącego roku (sty..gru) */
    val yearMonths: List<Double>,
    val missingPrice: Boolean,
    /** liczba rezygnacji w bieżącym miesiącu */
    val cancelledMonth: Int = 0,
)

data class Prices(val base: Double?, val p25: Double?, val p33: Double?) {
    fun forTitle(title: String): Double? {
        val len = TitleParts.parse(title).length
        return when (len) {
            "25cm" -> p25 ?: base
            "33cm" -> p33 ?: base
            else -> base
        }
    }

    companion object {
        fun parse(s: String): Double? = s.trim().replace(" ", "").replace(',', '.').toDoubleOrNull()
        fun from(prefs: Prefs) = Prices(parse(prefs.price), parse(prefs.price25), parse(prefs.price33))
    }
}

object Stats {
    private val mpToken = Regex("""(\d+(?:[.,]\d+)?)\s*mp\b""", RegexOption.IGNORE_CASE)
    private val pl = DecimalFormatSymbols(Locale.forLanguageTag("pl-PL"))

    /** "10mp 25cm" -> 10.0, "7,5mp" -> 7.5; brak -> 0. */
    fun mp(title: String): Double =
        mpToken.find(title)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0

    fun compute(deliveries: List<Delivery>, orders: List<Order>, prices: Prices, today: LocalDate = LocalDate.now()): StatsResult {
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekEnd = weekStart.plusDays(6)
        val weekDays = DoubleArray(7)
        val months = DoubleArray(12)
        val dated = deliveries.mapNotNull { d -> runCatching { LocalDate.parse(d.completedDate) }.getOrNull()?.let { d to it } }
        dated.forEach { (d, date) ->
            if (!date.isBefore(weekStart) && !date.isAfter(weekEnd)) weekDays[date.dayOfWeek.value - 1] += d.mp
            if (date.year == today.year) months[date.monthValue - 1] += d.mp
        }
        fun acc(list: List<Delivery>) = Period(list.sumOf { it.mp }, list.sumOf { it.amount }, list.size)

        val planned = orders.filter { !it.isCompleted && !it.deleted && it.due?.take(10) == today.toString() }
        var plannedMissing = false
        val plannedPeriod = Period(
            planned.sumOf { mp(it.title) },
            planned.sumOf { o -> val p = prices.forTitle(o.title); if (p == null) plannedMissing = true; mp(o.title) * (p ?: 0.0) },
            planned.size
        )
        return StatsResult(
            today = acc(dated.filter { it.second == today }.map { it.first }),
            plannedToday = plannedPeriod,
            week = acc(dated.filter { !it.second.isBefore(weekStart) && !it.second.isAfter(weekEnd) }.map { it.first }),
            month = acc(dated.filter { it.second.year == today.year && it.second.month == today.month }.map { it.first }),
            year = acc(dated.filter { it.second.year == today.year }.map { it.first }),
            weekDays = weekDays.toList(),
            yearMonths = months.toList(),
            missingPrice = (prices.base == null && prices.p25 == null && prices.p33 == null) || plannedMissing ||
                deliveries.any { it.pricePerMp == null && it.mp > 0 },
            cancelledMonth = orders.count { o ->
                !o.deleted && o.isCancelled && DeliveryLog.completionDate(o).let { it.year == today.year && it.month == today.month }
            },
        )
    }

    /** Suma mp z tytułów (bez rezygnacji; brak mp = 0). */
    fun mpSum(orders: List<Order>): Double = orders.filterNot { it.isCancelled }.sumOf { mp(it.title) }

    /** " • 42,5 mp" albo "" gdy suma = 0. */
    fun mpSuffix(orders: List<Order>): String = mpSum(orders).let { if (it > 0) " • " + fmtMp(it) else "" }

    fun fmtMp(v: Double): String = DecimalFormat("#,##0.##", pl).format(v) + " mp"
    fun fmtMoney(v: Double): String = DecimalFormat("#,##0.00", pl).format(v) + " zł"
}
