package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*
import java.time.LocalDate

/** Prosty benchmark (bez Androida): 1000 otwartych zamówień – grupowanie, mp w nagłówkach dni, parsowanie notatek kafelków. */
class PerfBenchmarkTest {
    private val today = LocalDate.of(2026, 10, 9)
    private fun orders(n: Int) = List(n) { i ->
        val due = if (i % 11 == 0) null else today.plusDays((i % 90) - 3L).toString() + "T00:00:00.000Z"
        val notes = buildString {
            if (i % 7 == 0) append("VIP: tak\n")
            if (i % 9 == 0) append("Cena: ${1000 + i}\n")
            if (i % 13 == 0) append("Gwiazdka: tak\n")
            append("Km: ${10 + i % 40}\nTel: 600 ${100 + i % 900} ${100 + i % 800}\nAdres: Gorlice, ul. Leśna ${i % 99}\nBrama od podwórka, dzwonić wcześniej")
        }
        Order(localId = i + 1L, remoteId = "r$i", listId = "L1", title = if (i % 5 == 0) "6pal 25cm" else "${3 + i % 8}mp ${listOf("20", "25", "33")[i % 3]}cm",
            notes = notes, due = due, phones = ",600${100 + i % 900}${100 + i % 800},".take(12) + ",")
    }

    private fun median(runs: Int, block: () -> Unit): Double {
        repeat(5) { block() } // rozgrzewka JIT
        val t = LongArray(runs) { val s = System.nanoTime(); block(); System.nanoTime() - s }.sorted()
        return t[runs / 2] / 1e6
    }

    @Test fun benchmark1000() {
        val os = orders(1000)
        val sink = StringBuilder()
        val group = median(30) { OrderGroups.group(os, today) }
        val groups = OrderGroups.group(os, today)
        val dated = groups.filter { it.key.startsWith("d") || it.key == "today" || it.key == "tomorrow" }
        val headersOld = median(15) { dated.forEach { g -> Capacity.load(os, today.plusDays(if (g.key == "today") 0 else 1)) } }
        val parse = median(15) {
            os.forEach { o ->
                sink.setLength(0)
                sink.append(NotesFields.isVip(o.notes)).append(NotesFields.price(o.notes)).append(NotesFields.address(o.notes))
                    .append(NotesFields.isOffice(o.notes)).append(NotesFields.preview(o.notes)).append(NotesFields.km(o.notes))
                    .append(PhoneUtils.fromColumn(o.phones).size).append(NotesFields.fullText(o.notes))
            }
        }
        val byDay = median(15) { Capacity.loadByDay(os) }
        val info = median(15) { os.forEach { o -> sink.setLength(0); sink.append(NotesFields.isVip(o.notes)).append(NotesFields.price(o.notes)).append(NotesFields.address(o.notes)) } }
        val interner = OrderInterner()
        interner.intern(os)
        val reread = os.map { it.copy() }
        val intern = median(15) { interner.intern(reread) }
        println("BENCH after: Capacity.loadByDay (all days at once)=%.2f ms, interner(1000)=%.2f ms".format(byDay, intern))
        println("BENCH groups=${groups.size} headers=${dated.size}")
        println("BENCH group(1000)=%.2f ms".format(group))
        println("BENCH headers per-header Capacity.load (x${dated.size})=%.2f ms".format(headersOld))
        println("BENCH tile parse (1000 tiles)=%.2f ms".format(parse))
    }

    // ---- poprzednia implementacja grupowania (kopia sprzed v1.28) – wynik musi być identyczny
    private fun dueOld(o: Order): LocalDate? = o.due?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
    private fun sortOld(list: List<Order>) = list.withIndex().sortedWith(compareBy({ dueOld(it.value) ?: LocalDate.MAX }, { it.index })).map { it.value }
    private fun groupOld(orders: List<Order>, today: LocalDate): List<OrderGroup> {
        val result = mutableListOf<OrderGroup>()
        val allOpen = orders.filter { !it.isCompleted }
        val starred = allOpen.filter { it.starred }
        if (starred.isNotEmpty()) result += OrderGroup("starred", "★ Ważne", false, sortOld(starred))
        val open = allOpen.filter { !it.starred }
        val tomorrow = today.plusDays(1)
        val overdue = open.filter { d -> dueOld(d)?.isBefore(today) == true }
        if (overdue.isNotEmpty()) result += OrderGroup("overdue", "Zaległe", true, sortOld(overdue))
        open.filter { dueOld(it) == today }.takeIf { it.isNotEmpty() }?.let { result += OrderGroup("today", "Dziś", false, sortOld(it)) }
        open.filter { dueOld(it) == tomorrow }.takeIf { it.isNotEmpty() }?.let { result += OrderGroup("tomorrow", "Jutro", false, sortOld(it)) }
        open.filter { dueOld(it)?.isAfter(tomorrow) == true }.groupBy { dueOld(it)!! }.toSortedMap().forEach { (d, l) ->
            result += OrderGroup("d$d", OrderGroups.dayLabel(d), false, sortOld(l))
        }
        open.filter { dueOld(it) == null }.takeIf { it.isNotEmpty() }?.let { result += OrderGroup("nodue", "Bez terminu", false, sortOld(it)) }
        val zone = java.time.ZoneId.systemDefault()
        orders.filter { it.isCompleted }.groupBy { OrderGroups.completedAt(it, zone) }.entries
            .sortedWith(compareByDescending<Map.Entry<LocalDate?, List<Order>>> { it.key ?: LocalDate.MIN })
            .forEach { (d, l) ->
                val t = when (d) { null -> "bez daty"; today -> "dziś"; today.minusDays(1) -> "wczoraj"; else -> OrderGroups.dayLabel(d) }
                result += OrderGroup("done$d", "Zrealizowane – $t", false, l.sortedByDescending { OrderGroups.completedAt(it, zone) ?: LocalDate.MIN })
            }
        return result
    }

    @Test fun groupingIdenticalToPreviousImplementation() {
        val base = orders(1000)
        val mixed = base.mapIndexed { i, o ->
            when {
                i % 17 == 0 -> o.copy(status = Order.STATUS_DONE, completedAt = today.minusDays(i % 5L).toString() + "T10:00:00Z")
                i % 23 == 0 -> o.copy(status = Order.STATUS_DONE)
                else -> o
            }
        } + List(5) { Order(localId = 5000L + it, title = "x") } // powtórzone localId = 0 nie występuje, ale różne terminy / brak terminów tak
        assertEquals(groupOld(mixed, today), OrderGroups.group(mixed, today))
        val sameDay = List(30) { Order(localId = 0, title = "t$it", due = "2026-10-12T00:00:00.000Z") }
        assertEquals(groupOld(sameDay, today), OrderGroups.group(sameDay, today)) // stabilna kolejność przy równych terminach
    }

    @Test fun dayLoadMatchesPerDayLoad() {
        val os = orders(500)
        val m = Capacity.loadByDay(os)
        for (i in -3L..90L) { val d = today.plusDays(i); assertEquals(Capacity.load(os, d), m[d] ?: 0.0, 1e-9) }
    }

    @Test fun interningKeepsInstances() {
        val i = OrderInterner()
        val a = orders(10)
        val first = i.intern(a)
        val again = i.intern(a.map { it.copy() })
        assertSame(first, again)
        val changed = a.map { it.copy() }.toMutableList().also { it[3] = it[3].copy(title = "zmiana") }
        val third = i.intern(changed)
        assertNotSame(first, third)
        assertSame(first[2], third[2]); assertNotSame(first[3], third[3])
    }
}
