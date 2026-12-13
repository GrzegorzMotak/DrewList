package pl.motak.zamowienia.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Sekcja listy jak w Google Tasks: Zaległe / Dziś / Jutro / „pon., 12 paź” / Bez terminu. */
@androidx.compose.runtime.Immutable
data class OrderGroup(val key: String, val title: String, val overdue: Boolean, val orders: List<Order>)

object OrderGroups {
    private val pl = Locale.forLanguageTag("pl-PL")
    private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", pl)

    fun dayLabel(d: LocalDate): String = d.format(dayFmt)

    private fun due(o: Order): LocalDate? =
        o.due?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    fun completedAt(o: Order, zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
        (NotesFields.completed(o.notes, zone) ?: o.completedAt?.let { runCatching { Instant.parse(it) }.getOrNull() })
            ?.atZone(zone)?.toLocalDate()

    /** Zamówienie z jednokrotnie wyliczonym terminem (parsowanie daty raz na zamówienie, nie przy każdym filtrze / porównaniu). */
    private class P(val o: Order, val due: LocalDate?)

    /** Termin (z terminem najpierw), potem kolejność z bazy (sortowanie stabilne). */
    private fun sortInGroup(list: List<P>): List<Order> = list.sortedBy { it.due ?: LocalDate.MAX }.map { it.o }

    const val STARRED_KEY = "starred"
    const val NODUE_KEY = "nodue"

    /** Czy istnieje grupa „Bez terminu” (otwarte, bez gwiazdki, bez daty) – tak samo jak w [group]. */
    /** v1.70: liczba otwartych zamówień w grupie „Bez terminu” (te same warunki co [hasNoDue]). */
    fun noDueCount(orders: List<Order>): Int = orders.count { !it.isCompleted && !it.starred && due(it) == null }
    fun hasNoDue(orders: List<Order>): Boolean = orders.any { !it.isCompleted && !it.starred && due(it) == null }

    /** Indeks pozycji nagłówka grupy [key] w LazyColumn: [leading] pozycji przed grupami + (nagłówek + zamówienia) wcześniejszych grup. -1 gdy brak. */
    fun headerIndex(groups: List<OrderGroup>, key: String, leading: Int): Int {
        var idx = leading
        for (g in groups) { if (g.key == key) return idx; idx += 1 + g.orders.size }
        return -1
    }

    fun group(orders: List<Order>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<OrderGroup> {
        val result = mutableListOf<OrderGroup>()
        val ps = orders.map { P(it, if (it.isCompleted) null else due(it)) }
        val allOpen = ps.filter { !it.o.isCompleted }
        // „★ Ważne”: wszystkie otwarte z gwiazdką, na samej górze, wg terminu (z terminem najpierw); nie powtarzają się w grupach dni
        val starred = allOpen.filter { it.o.starred }
        if (starred.isNotEmpty()) result += OrderGroup(STARRED_KEY, "★ Ważne", false, sortInGroup(starred))
        val open = allOpen.filter { !it.o.starred }
        val tomorrow = today.plusDays(1)
        val overdue = ArrayList<P>(); val todayL = ArrayList<P>(); val tomorrowL = ArrayList<P>(); val noDue = ArrayList<P>()
        val later = java.util.TreeMap<LocalDate, MutableList<P>>()
        for (p in open) {
            val d = p.due
            when {
                d == null -> noDue += p
                d.isBefore(today) -> overdue += p
                d == today -> todayL += p
                d == tomorrow -> tomorrowL += p
                else -> later.getOrPut(d) { ArrayList() } += p
            }
        }
        if (overdue.isNotEmpty()) result += OrderGroup("overdue", "Zaległe", true, sortInGroup(overdue))
        if (todayL.isNotEmpty()) result += OrderGroup("today", "Dziś", false, sortInGroup(todayL))
        if (tomorrowL.isNotEmpty()) result += OrderGroup("tomorrow", "Jutro", false, sortInGroup(tomorrowL))
        later.forEach { (d, l) -> result += OrderGroup("d$d", dayLabel(d), false, sortInGroup(l)) }
        if (noDue.isNotEmpty()) result += OrderGroup(NODUE_KEY, "Bez terminu", false, sortInGroup(noDue))

        // zrealizowane: wg daty realizacji (najnowsze najpierw)
        val done = orders.filter { it.isCompleted }.map { it to completedAt(it, zone) }
        done.groupBy { it.second }.entries
            .sortedWith(compareByDescending<Map.Entry<LocalDate?, List<Pair<Order, LocalDate?>>>> { it.key ?: LocalDate.MIN })
            .forEach { (d, l) ->
                result += OrderGroup("done$d", doneTitle(d, today), false, l.sortedByDescending { it.second ?: LocalDate.MIN }.map { it.first })
            }
        return result
    }

    /** „Zrealizowane – dziś / wczoraj / pon., 12 paź”. */
    fun doneTitle(d: LocalDate?, today: LocalDate): String {
        val t = when (d) {
            null -> "bez daty"
            today -> "dziś"
            today.minusDays(1) -> "wczoraj"
            else -> dayLabel(d)
        }
        return "Zrealizowane – $t"
    }
}

/**
 * Zachowuje te same instancje [Order] dla niezmienionych zamówień między kolejnymi odczytami z bazy, żeby Compose
 * pomijał rekompozycję kafelków, których dane się nie zmieniły (Room zawsze tworzy nowe obiekty).
 */
class OrderInterner {
    private var prev: Map<Long, Order> = emptyMap()
    private var prevList: List<Order> = emptyList()
    fun intern(list: List<Order>): List<Order> {
        val r = list.map { o -> prev[o.localId]?.takeIf { it == o } ?: o }
        prev = r.associateBy { it.localId }
        if (r.size == prevList.size && r.indices.all { r[it] === prevList[it] }) return prevList
        prevList = r
        return r
    }
}
