package pl.motak.zamowienia.data

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Planowanie dostaw: dzienny limit mp, dni pracy i najbliższa wolna data.
 * Liczą się otwarte zamówienia z terminem w danym dniu (mp drewna + mp ścinek; rezygnacje i zrealizowane pomijane).
 */
object Capacity {
    const val DEFAULT_LIMIT = 25.0
    /** Domyślne dni pracy: pon–pt (1..5). Niedziela (7) nigdy nie jest dniem pracy. */
    val DEFAULT_WORK_DAYS = setOf(1, 2, 3, 4, 5)

    fun mpOf(title: String): Double = Assortment.drewnoMp(title) + Assortment.scinkiMp(title)

    private fun due(o: Order): LocalDate? =
        o.due?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    /** mp zaplanowane na dzień [date] (bez [excludeId] – edytowane zamówienie nie liczy się podwójnie). */
    fun load(orders: List<Order>, date: LocalDate, excludeId: Long? = null): Double =
        orders.filter { !it.isCompleted && !it.deleted && (excludeId == null || it.localId != excludeId) && due(it) == date }
            .sumOf { mpOf(it.title) }

    /** Obciążenie wszystkich dni naraz (jedno przejście, zamiast [load] osobno dla każdego nagłówka dnia). */
    fun loadByDay(orders: List<Order>): Map<LocalDate, Double> {
        val m = HashMap<LocalDate, Double>()
        for (o in orders) {
            if (o.isCompleted || o.deleted) continue
            val d = due(o) ?: continue
            m[d] = (m[d] ?: 0.0) + mpOf(o.title)
        }
        return m
    }

    /** Długości drewna na dzień (otwarte zamówienia drewna z długością; waga = mp, bez mp = 1). Palety i ścinki pomijane. */
    fun lengthsByDay(orders: List<Order>): Map<LocalDate, Map<String, Double>> {
        val m = HashMap<LocalDate, HashMap<String, Double>>()
        for (o in orders) {
            if (o.isCompleted || o.deleted) continue
            if (Assortment.ofTitle(o.title) != Assortment.DREWNO) continue
            val d = due(o) ?: continue
            val len = OrderTitle.parse(o.title, Assortment.DREWNO).length.lowercase().replace(" ", "")
            if (len.isBlank()) continue
            val mp = Assortment.drewnoMp(o.title).takeIf { it > 0 } ?: 1.0
            val day = m.getOrPut(d) { HashMap() }
            day[len] = (day[len] ?: 0.0) + mp
        }
        return m
    }

    /** Przeważająca długość dnia: „33cm”; remis: „25/33”; brak = null. */
    fun dominantLength(lengths: Map<String, Double>?): String? {
        if (lengths.isNullOrEmpty()) return null
        val max = lengths.values.maxOrNull() ?: return null
        val top = lengths.filterValues { kotlin.math.abs(it - max) < 1e-6 }.keys
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: Int.MAX_VALUE }
        return if (top.size == 1) top.first() else top.joinToString("/") { it.removeSuffix("cm") }
    }

    /** Rozbicie długości: „25cm: 10 mp, 33cm: 5 mp” (od największej ilości). */
    fun lengthBreakdown(lengths: Map<String, Double>?): String? =
        lengths?.takeIf { it.isNotEmpty() }?.entries?.sortedByDescending { it.value }
            ?.joinToString(", ") { "${it.key}: ${Stats.fmtNum(it.value)} mp" }

    /** Dzień pracy: wyjątek (długie przytrzymanie w kalendarzu) ma pierwszeństwo, niedziela – nigdy. */
    fun isWorking(date: LocalDate, workDays: Set<Int>, overrides: Map<LocalDate, Boolean>, holidays: Boolean = false): Boolean {
        if (date.dayOfWeek == DayOfWeek.SUNDAY) return false
        overrides[date]?.let { return it }
        if (holidays && Holidays.name(date) != null) return false
        return date.dayOfWeek.value in workDays
    }

    data class Free(val date: LocalDate, val used: Double)

    /**
     * Pierwszy dzień pracy od [today], w którym zaplanowane mp + [newMp] <= [limit].
     * Gdy samo zamówienie przekracza limit – pierwszy pusty dzień pracy.
     */
    fun firstFree(
        orders: List<Order>, newMp: Double, limit: Double, today: LocalDate = LocalDate.now(),
        excludeId: Long? = null, working: (LocalDate) -> Boolean, horizonDays: Int = 366,
    ): Free? {
        for (i in 0 until horizonDays) {
            val d = today.plusDays(i.toLong())
            if (!working(d)) continue
            val used = load(orders, d, excludeId)
            val fits = if (newMp > limit) used == 0.0 else used + newMp <= limit + 1e-9
            if (fits) return Free(d, used)
        }
        return null
    }

    fun parseLimit(s: String?): Double = Prices.parse(s.orEmpty())?.takeIf { it > 0 } ?: DEFAULT_LIMIT

    fun parseWorkDays(s: String?): Set<Int> = if (s == null) DEFAULT_WORK_DAYS else s.mapNotNull { it.digitToIntOrNull() }.filter { it in 1..6 }.toSet()
    fun encodeWorkDays(d: Set<Int>): String = d.filter { it in 1..6 }.sorted().joinToString("")

    /** Wyjątki zapisane jako "2026-10-17=1" (1 = pracujemy, 0 = wolne). */
    fun parseOverrides(set: Set<String>): Map<LocalDate, Boolean> = set.mapNotNull { s ->
        val p = s.split('=')
        if (p.size != 2) null else runCatching { LocalDate.parse(p[0]) to (p[1] == "1") }.getOrNull()
    }.toMap()
    fun encodeOverrides(m: Map<LocalDate, Boolean>): Set<String> = m.map { (d, w) -> "$d=${if (w) 1 else 0}" }.toSet()
}
