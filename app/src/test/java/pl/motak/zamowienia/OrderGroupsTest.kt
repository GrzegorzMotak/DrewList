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
        assertEquals(listOf("Zaległe", "Dziś", "Jutro", "pon., 12 paź", "Bez terminu", "Zrealizowane – dziś", "Zrealizowane – wczoraj"), g.map { it.title })
        assertEquals(listOf(4L, 3L), g[1].orders.map { it.localId })
        assertEquals(listOf(7L, 1L), g[4].orders.map { it.localId })
        assertEquals(true, g[0].overdue)
    }
}
