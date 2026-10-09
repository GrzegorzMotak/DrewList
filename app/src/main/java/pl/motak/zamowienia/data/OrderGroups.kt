package pl.motak.zamowienia.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Sekcja listy jak w Google Tasks: Zaległe / Dziś / Jutro / „pon., 12 paź” / Bez terminu. */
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

    /** Termin (z terminem najpierw), potem kolejność z bazy. */
    private fun sortInGroup(list: List<Order>) =
        list.withIndex().sortedWith(compareBy({ due(it.value) ?: LocalDate.MAX }, { it.index })).map { it.value }

    const val STARRED_KEY = "starred"

    fun group(orders: List<Order>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<OrderGroup> {
        val result = mutableListOf<OrderGroup>()
        val allOpen = orders.filter { !it.isCompleted }
        // „★ Ważne”: wszystkie otwarte z gwiazdką, na samej górze, wg terminu (z terminem najpierw); nie powtarzają się w grupach dni
        val starred = allOpen.filter { it.starred }
        if (starred.isNotEmpty()) result += OrderGroup(STARRED_KEY, "★ Ważne", false, sortInGroup(starred))
        val open = allOpen.filter { !it.starred }
        val tomorrow = today.plusDays(1)
        val overdue = open.filter { d -> due(d)?.isBefore(today) == true }
        if (overdue.isNotEmpty()) result += OrderGroup("overdue", "Zaległe", true, sortInGroup(overdue))
        open.filter { due(it) == today }.takeIf { it.isNotEmpty() }?.let { result += OrderGroup("today", "Dziś", false, sortInGroup(it)) }
        open.filter { due(it) == tomorrow }.takeIf { it.isNotEmpty() }?.let { result += OrderGroup("tomorrow", "Jutro", false, sortInGroup(it)) }
        open.filter { due(it)?.isAfter(tomorrow) == true }.groupBy { due(it)!! }.toSortedMap().forEach { (d, l) ->
            result += OrderGroup("d$d", dayLabel(d), false, sortInGroup(l))
        }
        open.filter { due(it) == null }.takeIf { it.isNotEmpty() }?.let { result += OrderGroup("nodue", "Bez terminu", false, sortInGroup(it)) }

        // zrealizowane: wg daty realizacji (najnowsze najpierw)
        val done = orders.filter { it.isCompleted }
        done.groupBy { completedAt(it, zone) }.entries
            .sortedWith(compareByDescending<Map.Entry<LocalDate?, List<Order>>> { it.key ?: LocalDate.MIN })
            .forEach { (d, l) ->
                val t = when (d) {
                    null -> "bez daty"
                    today -> "dziś"
                    today.minusDays(1) -> "wczoraj"
                    else -> dayLabel(d)
                }
                result += OrderGroup("done$d", "Zrealizowane – $t", false, l.sortedByDescending { completedAt(it, zone) ?: LocalDate.MIN })
            }
        return result
    }
}
