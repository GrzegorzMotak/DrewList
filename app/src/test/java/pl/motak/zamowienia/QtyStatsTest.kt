package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.QtyStats
import java.time.LocalDate

class QtyStatsTest {
    private fun done(id: Long, title: String, day: String, extra: String = "") =
        Order(localId = id, remoteId = "r$id", title = title, notes = "Zrealizowano: $day 10:00$extra", status = Order.STATUS_DONE)
    private val items = QtyStats.items(listOf(
        done(1, "10mp 25cm", "12.10.2026"), done(2, "6pal 25cm", "12.10.2026"), done(3, "5mp ścinki", "13.10.2026"),
        done(4, "7mp 25cm", "13.10.2026", "\nStatus: rezygnacja"), done(5, "8mp 33cm", "01.09.2026"),
        done(6, "4mp 25cm", "12.10.2026", "\nPłatność: biuro"),
    ))
    private val mon = LocalDate.of(2026, 10, 12)

    @Test fun cancelledExcluded_andQuantitiesSeparate() {
        val w = QtyStats.sum(items, mon, mon.plusDays(6))
        assertEquals(14.0, w.mp, 1e-9); assertEquals(6.0, w.pal, 1e-9); assertEquals(5.0, w.scinki, 1e-9)
    }
    @Test fun rangesAndShift() {
        assertEquals(mon to mon.plusDays(6), QtyStats.range(QtyStats.Mode.WEEK, mon.plusDays(3)))
        assertEquals(LocalDate.of(2026, 10, 1) to LocalDate.of(2026, 10, 31), QtyStats.range(QtyStats.Mode.MONTH, mon))
        assertEquals(LocalDate.of(2026, 9, 12), QtyStats.shift(QtyStats.Mode.MONTH, mon, -1))
        assertEquals(31, QtyStats.buckets(QtyStats.Mode.MONTH, mon).size)
        assertEquals(12, QtyStats.buckets(QtyStats.Mode.YEAR, mon).size)
    }
    @Test fun seriesPerKind() {
        val b = QtyStats.buckets(QtyStats.Mode.WEEK, mon)
        assertEquals(listOf(14.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0), QtyStats.series(items, b, QtyStats.Kind.DREWNO))
        assertEquals(5.0, QtyStats.series(items, b, QtyStats.Kind.SCINKI)[1], 1e-9)
        val y = QtyStats.series(items, QtyStats.buckets(QtyStats.Mode.YEAR, mon), QtyStats.Kind.DREWNO)
        assertEquals(8.0, y[8], 1e-9); assertTrue(y[9] == 14.0)
    }
}
