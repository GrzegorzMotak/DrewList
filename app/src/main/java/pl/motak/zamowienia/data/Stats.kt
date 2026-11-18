package pl.motak.zamowienia.data

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** mp i liczba zawierają też "zapłaci później"; money – tylko opłacone. */
data class Period(
    val mp: Double, val money: Double, val count: Int, val unpaidMp: Double = 0.0,
    /** palety (szt.), mp ścinek, liczba zamówień „Inne” */
    val pal: Double = 0.0, val scinki: Double = 0.0, val inne: Int = 0,
    /** zapłacone w biurze (nie wchodzą do gotówki `money`) */
    val office: Double = 0.0,
) {
    val qty get() = Qty(mp, pal, scinki, inne)
}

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

data class Prices(val base: Double?, val p25: Double?, val p33: Double?, val pallet: Double? = null, val scinki: Double? = null, val p20: Double? = null, val palletScinki: Double? = null) {
    /** Domyślna cena jednostkowa wg asortymentu (drewno: mp, palety: szt., ścinki: mp). */
    fun forTitle(title: String): Double? {
        when (Assortment.ofTitle(title)) {
            // v1.69: paleta ze ścinkami ma własną cenę; brak ceny = brak automatycznej kwoty (nie cena palety drewna)
            Assortment.PALETY -> return if (Warehouse.type(title) == PalType.SCINKI) palletScinki else pallet
            Assortment.SCINKI -> return scinki
            else -> {}
        }
        val len = TitleParts.parse(title).length
        return when (len) {
            "20cm" -> p20 ?: base
            "25cm" -> p25 ?: base
            "33cm" -> p33 ?: base
            else -> base
        }
    }

    companion object {
        fun parse(s: String): Double? = s.trim().replace(NUM_SPACES, "").replace(',', '.').toDoubleOrNull()
        fun from(prefs: Prefs) = Prices(parse(prefs.price), parse(prefs.price25), parse(prefs.price33), parse(prefs.pricePallet), parse(prefs.priceScinki), parse(prefs.price20), parse(prefs.pricePalletScinki))
        fun from(p: pl.motak.zamowienia.ui.PrefsState) = Prices(parse(p.price), parse(p.price25), parse(p.price33), parse(p.pricePallet), parse(p.priceScinki), parse(p.price20), parse(p.pricePalletScinki))
    }
}

/** Spacje (zwykłe, twarde, wąskie) w liczbach wpisywanych przez użytkownika. */
internal val NUM_SPACES = Regex("[\\s\\u00a0\\u202f]")

object Stats {
    // "10mp", "7,5 mp", "10mp25cm" (bez spacji – dawniej dawało 0), "10 MP."
    private val mpToken = Regex("""(\d+(?:[.,]\d+)?)\s*mp(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)

    /** Usuwa spacje z liczby, np. "1 200" / "1\u00a0200" -> "1200". */
    fun compactNum(s: String): String = s.replace(NUM_SPACES, "")
    private val pl = DecimalFormatSymbols(Locale.forLanguageTag("pl-PL"))

    /** "10mp 25cm" -> 10.0, "7,5mp" -> 7.5; brak -> 0. */
    fun mp(title: String): Double = Assortment.drewnoMp(title)

    /** Ilość w jednostce asortymentu: mp drewna / szt. palet / mp ścinek ("Inne" = 0). */
    fun units(title: String): Double = when (Assortment.ofTitle(title)) {
        Assortment.PALETY -> Assortment.pallets(title)
        Assortment.SCINKI -> Assortment.scinkiMp(title)
        else -> Assortment.drewnoMp(title)
    }

    fun qty(o: Order): Qty = when (Assortment.of(o.title, o.notes)) {
        Assortment.INNE -> Qty(inne = 1)
        Assortment.PALETY -> Qty(pal = Assortment.pallets(o.title))
        Assortment.SCINKI -> Qty(scinki = Assortment.scinkiMp(o.title))
        Assortment.DREWNO -> Qty(mp = Assortment.drewnoMp(o.title))
    }
    fun qtySum(orders: List<Order>): Qty = orders.filterNot { it.isCancelled }.fold(Qty()) { a, o -> a + qty(o) }

    /** Kwota zamówienia: cena własna (całkowita) albo ilość × cena domyślna z Ustawień, plus dostawa (transport). */
    fun amount(o: Order, prices: Prices): Double = goodsAmount(o, prices) + (NotesFields.delivery(o.notes) ?: 0.0)

    /** Kwota towaru bez dostawy. */
    fun goodsAmount(o: Order, prices: Prices): Double =
        NotesFields.price(o.notes) ?: (if (Assortment.of(o.title, o.notes) == Assortment.INNE) 0.0 else units(o.title) * (prices.forTitle(o.title) ?: 0.0))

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
            // "zapłaci później": mp liczone, zarobek dopiero po zapłacie; "biuro": poza gotówką (osobna linia)
            val amount = if (o.isPayLater || NotesFields.isOffice(o.notes)) 0.0 else amount(o, prices)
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
        val paid = done.filter { !it.isPayLater }.mapNotNull { o ->
            val d = NotesFields.paidAt(o.notes, zone)?.atZone(zone)?.toLocalDate() ?: completionDateOrNull(o, zone) ?: return@mapNotNull null
            Triple(d, Math.max(0.0, amount(o, prices) - Installments.paid(o.notes)), NotesFields.isOffice(o.notes))
        } + done.flatMap { o -> Installments.list(o.notes, zone).map { Triple(it.at.atZone(zone).toLocalDate(), it.amount, !it.cash) } }
        val money = paid.filter { !it.third }.map { it.first to it.second }
        val officeMoney = paid.filter { it.third }.map { it.first to it.second }
        fun moneyIn(pred: (LocalDate) -> Boolean) = money.filter { pred(it.first) }.sumOf { it.second }
        fun officeIn(pred: (LocalDate) -> Boolean) = officeMoney.filter { pred(it.first) }.sumOf { it.second }
        val inWeek = { d: LocalDate -> !d.isBefore(weekStart) && !d.isAfter(weekStart.plusDays(6)) }
        val inMonth = { d: LocalDate -> d.year == today.year && d.month == today.month }
        val inYear = { d: LocalDate -> d.year == today.year }
        return base.copy(
            today = base.today.copy(unpaidMp = unpaidIn { it == today }, money = moneyIn { it == today }, office = officeIn { it == today }),
            week = base.week.copy(unpaidMp = unpaidIn(inWeek), money = moneyIn(inWeek), office = officeIn(inWeek)),
            month = base.month.copy(unpaidMp = unpaidIn(inMonth), money = moneyIn(inMonth), office = officeIn(inMonth)),
            year = base.year.copy(unpaidMp = unpaidIn(inYear), money = moneyIn(inYear), office = officeIn(inYear)),
            unpaid = Period(unpaidOrders.sumOf { mp(it.title) }, unpaidOrders.sumOf { Installments.remaining(amount(it, prices), it.notes) }, unpaidOrders.size,
                pal = unpaidOrders.sumOf { Assortment.pallets(it.title) }, scinki = unpaidOrders.sumOf { Assortment.scinkiMp(it.title) }),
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
        val inneIds = orders.filter { NotesFields.isInne(it.notes) }.map { it.localId }.toSet()
        fun acc(list: List<Delivery>) = Period(list.sumOf { it.mp }, list.sumOf { it.amount }, list.size,
            pal = list.sumOf { Assortment.pallets(it.title) }, scinki = list.sumOf { Assortment.scinkiMp(it.title) },
            inne = list.count { it.orderLocalId in inneIds })

        val planned = orders.filter { !it.isCompleted && !it.deleted && it.due?.take(10) == today.toString() }
        var plannedMissing = false
        val plannedPeriod = Period(
            planned.sumOf { mp(it.title) },
            planned.sumOf { o -> val p = prices.forTitle(o.title); if (p == null && NotesFields.price(o.notes) == null && qty(o).inne == 0) plannedMissing = true; amount(o, prices) },
            planned.size,
            pal = planned.sumOf { Assortment.pallets(it.title) }, scinki = planned.sumOf { Assortment.scinkiMp(it.title) }, inne = planned.count { NotesFields.isInne(it.notes) },
        )
        return StatsResult(
            today = acc(dated.filter { it.second == today }.map { it.first }),
            plannedToday = plannedPeriod,
            week = acc(dated.filter { !it.second.isBefore(weekStart) && !it.second.isAfter(weekEnd) }.map { it.first }),
            month = acc(dated.filter { it.second.year == today.year && it.second.month == today.month }.map { it.first }),
            year = acc(dated.filter { it.second.year == today.year }.map { it.first }),
            weekDays = weekDays.toList(),
            yearMonths = months.toList(),
            missingPrice = (prices.base == null && prices.p25 == null && prices.p33 == null && prices.p20 == null) || plannedMissing ||
                deliveries.any { it.pricePerMp == null && it.mp > 0 },
            cancelledMonth = orders.filter { !it.deleted && it.isCancelled }.distinctBy { it.remoteId ?: "local:${it.localId}" }.count { o ->
                completionDateOrNull(o)?.let { it.year == today.year && it.month == today.month } == true
            },
        )
    }

    /** Suma mp z tytułów (bez rezygnacji; brak mp = 0). */
    fun mpSum(orders: List<Order>): Double = orders.filterNot { it.isCancelled }.sumOf { mp(it.title) }

    /** " • 42,5 mp" albo "" gdy suma = 0. */
    fun mpSuffix(orders: List<Order>): String = qtySum(orders).let { if (it.isZero) "" else " • " + it.label() }

    /** Cena orientacyjna dla tytułu: „3 × 300 = 900 zł” (null, gdy brak ilości albo ceny w Ustawieniach / asortyment „Inne”). */
    fun estimate(title: String, prices: Prices): Pair<String, Double>? {
        if (Assortment.ofTitle(title) == Assortment.INNE) return null
        val units = units(title); val unit = prices.forTitle(title) ?: return null
        if (units <= 0 || unit <= 0) return null
        val total = units * unit
        return (fmtNum(units) + " × " + fmtNum(unit) + " = " + Settlement.fmtZl(total)) to total
    }

    fun fmtNum(v: Double): String = DecimalFormat("#,##0.##", pl).format(v)

    fun fmtMp(v: Double): String = DecimalFormat("#,##0.##", pl).format(v) + " mp"
    fun fmtMoney(v: Double): String = DecimalFormat("#,##0.00", pl).format(v) + " zł"
}

/**
 * v1.67: rozbicie statystyk na okres od from do to (data realizacji; raty – data wpłaty).
 * Kwoty liczone jak w Kasie: cena własna albo ilość × cena z Ustawień (+ dostawa).
 */
data class Breakdown(
    val count: Int = 0,
    val drewnoMp: Double = 0.0, val drewnoZl: Double = 0.0, val drewnoN: Int = 0,
    val pal: Double = 0.0, val palZl: Double = 0.0, val palN: Int = 0,
    val scinkiMp: Double = 0.0, val scinkiZl: Double = 0.0, val scinkiN: Int = 0,
    val inneN: Int = 0, val inneZl: Double = 0.0,
    val cashN: Int = 0, val cashZl: Double = 0.0,
    val officeN: Int = 0, val officeZl: Double = 0.0,
    val laterN: Int = 0, val laterZl: Double = 0.0,
    val stillUnpaidN: Int = 0, val stillUnpaidZl: Double = 0.0,
    val instN: Int = 0, val instZl: Double = 0.0, val instCashZl: Double = 0.0, val instOtherZl: Double = 0.0,
    val deliveryN: Int = 0, val deliveryZl: Double = 0.0,
    val totalZl: Double = 0.0,
    val debtN: Int = 0, val debtZl: Double = 0.0,
)

object StatsBreakdown {
    fun compute(orders: List<Order>, prices: Prices, from: java.time.LocalDate, to: java.time.LocalDate,
                zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Breakdown {
        val done = orders.filter { it.isCompleted && !it.deleted && !it.isCancelled }
            .groupBy { it.remoteId ?: "local:${it.localId}" }.map { (_, d) -> d.maxBy { it.localUpdatedAt } }
        val inRange = done.filter { o -> Stats.completionDateOrNull(o, zone)?.let { !it.isBefore(from) && !it.isAfter(to) } == true }
        var b = Breakdown(count = inRange.size)
        for (o in inRange) {
            val goods = Stats.goodsAmount(o, prices); val total = Stats.amount(o, prices)
            b = when (Assortment.of(o.title, o.notes)) {
                Assortment.DREWNO -> b.copy(drewnoMp = b.drewnoMp + Assortment.drewnoMp(o.title), drewnoZl = b.drewnoZl + goods, drewnoN = b.drewnoN + 1)
                Assortment.PALETY -> b.copy(pal = b.pal + Assortment.pallets(o.title), palZl = b.palZl + goods, palN = b.palN + 1)
                Assortment.SCINKI -> b.copy(scinkiMp = b.scinkiMp + Assortment.scinkiMp(o.title), scinkiZl = b.scinkiZl + goods, scinkiN = b.scinkiN + 1)
                Assortment.INNE -> b.copy(inneN = b.inneN + 1, inneZl = b.inneZl + goods)
            }
            val deferred = o.isPayLater || NotesFields.paidAt(o.notes) != null || Installments.list(o.notes, zone).isNotEmpty()
            b = when {
                NotesFields.isOffice(o.notes) -> b.copy(officeN = b.officeN + 1, officeZl = b.officeZl + total)
                deferred -> b.copy(laterN = b.laterN + 1, laterZl = b.laterZl + total)
                else -> b.copy(cashN = b.cashN + 1, cashZl = b.cashZl + total)
            }
            if (o.isPayLater) b = b.copy(stillUnpaidN = b.stillUnpaidN + 1, stillUnpaidZl = b.stillUnpaidZl + Installments.remaining(total, o.notes))
            NotesFields.delivery(o.notes)?.let { b = b.copy(deliveryN = b.deliveryN + 1, deliveryZl = b.deliveryZl + it) }
            b = b.copy(totalZl = b.totalZl + total)
        }
        val inst = done.flatMap { Installments.list(it.notes, zone) }
            .filter { val d = it.at.atZone(zone).toLocalDate(); !d.isBefore(from) && !d.isAfter(to) }
        b = b.copy(instN = inst.size, instZl = inst.sumOf { it.amount }, instCashZl = inst.filter { it.cash }.sumOf { it.amount },
            instOtherZl = inst.filterNot { it.cash }.sumOf { it.amount })
        val debt = done.filter { it.isPayLater }.map { Installments.remaining(Stats.amount(it, prices), it.notes) }.filter { it > 0 }
        return b.copy(debtN = debt.size, debtZl = debt.sum())
    }
}
