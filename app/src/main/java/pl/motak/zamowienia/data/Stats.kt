package pl.motak.zamowienia.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** mp i liczba zawierają też "zapłaci później"; money – tylko opłacone. */
data class Period(val mp: Double, val money: Double, val count: Int, val unpaidMp: Double = 0.0)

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
    /** Wszystkie zrealizowane, nieopłacone ("Zapłaci później"): mp, kwota wg bieżącej ceny, liczba. */
    val unpaid: Period = Period(0.0, 0.0, 0),
    val unpaidOrders: List<Order> = emptyList(),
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
    // "10mp", "7,5 mp", "10mp25cm" (bez spacji – dawniej dawało 0), "10 MP."
    private val mpToken = Regex("""(\d+(?:[.,]\d+)?)\s*mp(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
    private val pl = DecimalFormatSymbols(Locale.forLanguageTag("pl-PL"))

    /** "10mp 25cm" -> 10.0, "7,5mp" -> 7.5; brak -> 0. */
    fun mp(title: String): Double =
        mpToken.find(title)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0

    /**
     * Statystyki liczone bezpośrednio z zrealizowanych zamówień (v1.10):
     *  - jedno zamówienie = jedno zadanie Google (deduplikacja po id zadania, inaczej po id lokalnym),
     *  - data realizacji z linii "Zrealizowano:" albo znacznika ukończenia z Google (bez zgadywania "dziś"),
     *  - mp z tytułu, rezygnacje pominięte,
     *  - zarobek = mp × bieżąca cena z Ustawień (cena dla długości 25/33 cm, jeśli ustawiona, inaczej cena za 1 mp).
     */
    fun fromOrders(
        orders: List<Order>, priced: List<Delivery>, prices: Prices,
        today: LocalDate = LocalDate.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): StatsResult {
        val done = orders.filter { it.isCompleted && !it.deleted && !it.isCancelled }
            .groupBy { it.remoteId ?: "local:${it.localId}" }
            .map { (_, dup) -> dup.maxBy { it.localUpdatedAt } }
        val synth = done.mapNotNull { o ->
            val date = completionDateOrNull(o, zone) ?: return@mapNotNull null
            val m = mp(o.title)
            val price = prices.forTitle(o.title)
            // "zapłaci później": mp liczone, zarobek dopiero po zapłacie (wtedy w okresie daty realizacji)
            val amount = if (o.isPayLater) 0.0 else m * (price ?: 0.0)
            Delivery(orderLocalId = o.localId, remoteId = o.remoteId, title = o.title, mp = m,
                length = TitleParts.parse(o.title).length, pricePerMp = price, amount = amount,
                completedDate = date.toString())
        }
        val base = compute(synth, orders, prices, today).copy(missingPrice = false)
        val unpaidOrders = done.filter { it.isPayLater }.sortedByDescending { completionDateOrNull(it, zone) ?: LocalDate.MIN }
        val unpaidDated = unpaidOrders.mapNotNull { o -> completionDateOrNull(o, zone)?.let { o to it } }
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        fun unpaidIn(pred: (LocalDate) -> Boolean) = unpaidDated.filter { pred(it.second) }.sumOf { mp(it.first.title) }
        // zarobek: w dniu zapłaty (linia "Zapłacono:"), inaczej w dniu realizacji
        val money = done.filter { !it.isPayLater }.mapNotNull { o ->
            val d = NotesFields.paidAt(o.notes, zone)?.atZone(zone)?.toLocalDate() ?: completionDateOrNull(o, zone) ?: return@mapNotNull null
            d to mp(o.title) * (prices.forTitle(o.title) ?: 0.0)
        }
        fun moneyIn(pred: (LocalDate) -> Boolean) = money.filter { pred(it.first) }.sumOf { it.second }
        val inWeek = { d: LocalDate -> !d.isBefore(weekStart) && !d.isAfter(weekStart.plusDays(6)) }
        val inMonth = { d: LocalDate -> d.year == today.year && d.month == today.month }
        val inYear = { d: LocalDate -> d.year == today.year }
        return base.copy(
            today = base.today.copy(unpaidMp = unpaidIn { it == today }, money = moneyIn { it == today }),
            week = base.week.copy(unpaidMp = unpaidIn(inWeek), money = moneyIn(inWeek)),
            month = base.month.copy(unpaidMp = unpaidIn(inMonth), money = moneyIn(inMonth)),
            year = base.year.copy(unpaidMp = unpaidIn(inYear), money = moneyIn(inYear)),
            unpaid = Period(unpaidOrders.sumOf { mp(it.title) }, unpaidOrders.sumOf { mp(it.title) * (prices.forTitle(it.title) ?: 0.0) }, unpaidOrders.size),
            unpaidOrders = unpaidOrders,
        )
    }

    /** Data realizacji albo null (nie liczymy zamówień bez daty jako "dziś"). */
    fun completionDateOrNull(o: Order, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): LocalDate? =
        NotesFields.completed(o.notes, zone)?.atZone(zone)?.toLocalDate()
            ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it).atZone(zone).toLocalDate() }.getOrNull() }
            ?: o.due?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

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
            cancelledMonth = orders.filter { !it.deleted && it.isCancelled }.distinctBy { it.remoteId ?: "local:${it.localId}" }.count { o ->
                completionDateOrNull(o)?.let { it.year == today.year && it.month == today.month } == true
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
