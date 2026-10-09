package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.OrderGroups
import java.time.LocalDate

class OrderGroupsTest {
    private val today = LocalDate.of(2026, 10, 7) // środa
    private fun o(id: Long, due: LocalDate?, star: Boolean = false, done: Boolean = false, notes: String = "") = Order(
        localId = id, title = "t$id", due = due?.let { "${it}T00:00:00.000Z" }, starred = star, notes = notes,
        status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN)

    @Test fun groups() {
        val g = OrderGroups.group(listOf(
            o(1, null), o(2, today.minusDays(3)), o(3, today), o(4, today, star = true), o(5, today.plusDays(1)),
            o(6, LocalDate.of(2026, 10, 12)), o(7, null, star = true),
            o(8, today, done = true, notes = "Zrealizowano: 07.10.2026 10:00"),
            o(9, today, done = true, notes = "Zrealizowano: 06.10.2026 10:00"),
        ), today)
        assertEquals(listOf("★ Ważne", "Zaległe", "Dziś", "Jutro", "pon., 12 paź", "Bez terminu", "Zrealizowane – dziś", "Zrealizowane – wczoraj"), g.map { it.title })
        assertEquals(listOf(4L, 7L), g[0].orders.map { it.localId })   // z terminem przed bez terminu
        assertEquals(listOf(3L), g[2].orders.map { it.localId })       // gwiazdkowe nie dublują się w dniu
        assertEquals(listOf(1L), g[5].orders.map { it.localId })
        assertEquals(true, g[1].overdue)
    }

    @Test fun starredAllOpenOrderedByDate_completedAndCancelledExcluded() {
        val g = OrderGroups.group(listOf(
            o(1, null, star = true), o(2, today.plusDays(5), star = true), o(3, today.minusDays(2), star = true), o(4, today, star = true),
            o(5, today, star = true, done = true, notes = "Zrealizowano: 07.10.2026 10:00"),
            o(6, today, star = true, done = true, notes = "Zrealizowano: 07.10.2026 11:00\nStatus: rezygnacja"),
            o(7, today),
        ), today)
        assertEquals("starred", g[0].key)
        assertEquals(listOf(3L, 4L, 2L, 1L), g[0].orders.map { it.localId })
        assertEquals(1, g.count { it.key == "today" }); assertEquals(listOf(7L), g.first { it.key == "today" }.orders.map { it.localId })
        assertEquals(false, g.any { it.key == "nodue" })
        // zrealizowane i rezygnacje tylko w sekcji Zrealizowane, nigdy w „Ważne”
        assertEquals(setOf(3L, 4L, 2L, 1L), g[0].orders.map { it.localId }.toSet())
        assertEquals(setOf(5L, 6L), g.filter { it.key.startsWith("done") }.flatMap { it.orders }.map { it.localId }.toSet())
    }

    @Test fun noStarsNoGroup() {
        assertEquals(false, OrderGroups.group(listOf(o(1, today)), today).any { it.key == "starred" })
    }
}
