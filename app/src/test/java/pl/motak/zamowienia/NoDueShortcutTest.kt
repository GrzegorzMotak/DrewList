package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*
import java.time.LocalDate

class NoDueShortcutTest {
    private val today = LocalDate.of(2026, 10, 10)
    private fun o(id: Long, due: String?, star: Boolean = false) =
        Order(localId = id, remoteId = "r$id", listId = "L", title = "1mp", notes = "", due = due, starred = star)

    @Test fun startsWithStarredThenOldest() {
        val g = OrderGroups.group(listOf(o(1, "2026-10-12T00:00:00.000Z"), o(2, "2026-10-01T00:00:00.000Z"), o(3, null, star = true)), today)
        assertEquals(listOf("starred", "overdue", "d2026-10-12"), g.map { it.key })
    }

    @Test fun headerIndexAndExists() {
        val os = listOf(o(1, "2026-10-12T00:00:00.000Z"), o(2, "2026-10-01T00:00:00.000Z"), o(3, null), o(4, null))
        assertTrue(OrderGroups.hasNoDue(os))
        val g = OrderGroups.group(os, today)
        // leading 2 + overdue(1+1) + d(1+1) = 6
        assertEquals(6, OrderGroups.headerIndex(g, OrderGroups.NODUE_KEY, 2))
        assertEquals(-1, OrderGroups.headerIndex(g, "zzz", 0))
        assertFalse(OrderGroups.hasNoDue(os.filter { it.due != null }))
    }

    @Test fun noDueCountMatchesGroup() {
        val os = listOf(o(1, "2026-10-12T00:00:00.000Z"), o(2, null), o(3, null), o(4, null, star = true))
        assertEquals(2, OrderGroups.noDueCount(os))
        assertEquals(0, OrderGroups.noDueCount(os.filter { it.due != null }))
    }
}
