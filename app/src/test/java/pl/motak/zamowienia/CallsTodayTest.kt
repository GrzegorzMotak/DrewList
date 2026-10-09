package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.Assortment
import pl.motak.zamowienia.data.CallEntry
import pl.motak.zamowienia.data.CallRow
import pl.motak.zamowienia.data.CallsToday
import pl.motak.zamowienia.data.Order

class CallsTodayTest {
    private fun o(id: Long, phones: String, done: Boolean = false, notes: String = "") =
        Order(localId = id, title = "5mp 25cm", notes = notes, phones = phones, status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN)
    private fun c(n: String, t: Long, type: CallEntry.Type = CallEntry.Type.INCOMING, name: String? = null) = CallEntry(n, type, t, name)

    private val orders = listOf(
        o(1, ",600123456,"), o(2, ",500111222,603444555,", done = true), o(3, ",512987654,", done = true),
        o(4, ",512987654,"), o(5, ",700100200,", done = true, notes = "Status: rezygnacja"),
    )

    @Test fun statusesAndSecondNumbers() {
        val rows = CallsToday.group(listOf(
            c("+48 600 123 456", 5000), c("603444555", 4000), c("777 888 999", 3000), c("700100200", 2000),
        ), orders).associateBy { it.number }
        assertEquals(CallRow.Status.OPEN, rows["600123456"]!!.status)
        assertEquals(CallRow.Status.HISTORY, rows["603444555"]!!.status) // drugi numer zamówienia
        assertEquals(CallRow.Status.NONE, rows["777888999"]!!.status)
        assertEquals(CallRow.Status.NONE, rows["700100200"]!!.status) // rezygnacja nie liczy się jako historia
    }

    @Test fun dedupeCountsAndOrdersNewestFirst() {
        val rows = CallsToday.group(listOf(
            c("600123456", 1000, CallEntry.Type.MISSED), c("+48600123456", 3000, CallEntry.Type.OUTGOING, "Jan"), c("501 000 000", 2000),
        ), orders)
        assertEquals(listOf("600123456", "501000000"), rows.map { it.number })
        assertEquals(2, rows[0].count); assertEquals("Jan", rows[0].name); assertEquals(CallEntry.Type.OUTGOING, rows[0].last.type)
    }

    @Test fun openWinsOverHistory_andPrivateNumbersSkipped() {
        val rows = CallsToday.group(listOf(c("512987654", 1), c("-1", 2), c("", 3)), orders)
        assertEquals(1, rows.size); assertEquals(CallRow.Status.OPEN, rows[0].status); assertEquals(1, rows[0].openOrders.size)
    }

    @Test fun prefillLengthAndAssortment() {
        assertEquals(Assortment.DREWNO to "33", CallsToday.prefillFrom("10mp 33cm", Assortment.DREWNO).let { it.first to it.second.removeSuffix("cm") })
        assertEquals(Assortment.PALETY, CallsToday.prefillFrom("6pal 25cm", Assortment.PALETY).first)
    }
}
