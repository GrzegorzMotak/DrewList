package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.ui.CalData
import pl.motak.zamowienia.ui.qtyText
import java.time.LocalDate

class CalendarTest {
    private val d1 = LocalDate.of(2026, 10, 5)
    private fun open(id: Long, title: String, d: LocalDate) = Order(localId = id, title = title, due = "${d}T00:00:00.000Z")
    private fun done(id: Long, title: String, d: LocalDate, notes: String = "") =
        Order(localId = id, title = title, status = Order.STATUS_DONE, completedAt = "${d}T10:00:00Z", notes = notes)

    @Test fun loadCombinesPlannedAndDelivered() {
        val data = CalData.build(
            listOf(open(1, "5mp 25cm", d1), open(2, "3mp 25cm", d1.plusDays(1))),
            listOf(done(3, "10mp 25cm", d1), done(4, "7mp 25cm", d1.minusDays(2), "Status: rezygnacja")),
        )
        assertEquals(15.0, data.dayLoad[d1]!!, 1e-9)       // 5 planowane + 10 zrealizowane
        assertEquals(3.0, data.dayLoad[d1.plusDays(1)]!!, 1e-9)
        assertEquals(null, data.dayLoad[d1.minusDays(2)])  // rezygnacja nie liczy się jako dostarczone
        assertEquals(1, data.doneByDay[d1]!!.size)
        assertEquals(1, data.openByDay[d1]!!.size)
    }

    @Test fun qtyTextFormats() {
        assertEquals("0 mp", qtyText(pl.motak.zamowienia.data.Qty()))
        assertEquals("12 mp • 3 pal", qtyText(pl.motak.zamowienia.data.Qty(mp = 12.0, pal = 3.0)))
    }
}
