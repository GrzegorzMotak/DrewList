package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.Delivery
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Stats
import java.time.LocalDate

class StatsTest {
    private fun d(mp: Double, date: String, price: Double? = 200.0) =
        Delivery(orderLocalId = 1, remoteId = null, title = "${mp}mp", mp = mp, length = "25cm", pricePerMp = price, amount = mp * (price ?: 0.0), completedDate = date)

    @Test fun mp() {
        assertEquals(10.0, Stats.mp("10mp 25cm"), 0.0)
        assertEquals(7.5, Stats.mp("7,5mp 33cm"), 0.0)
        assertEquals(6.0, Stats.mp("6 mp buk"), 0.0)
        assertEquals(0.0, Stats.mp("drewno"), 0.0)
    }

    @Test fun periods() {
        val today = LocalDate.of(2026, 10, 7) // środa
        val r = Stats.compute(
            listOf(d(10.0, "2026-10-07"), d(5.0, "2026-10-05", 180.0), d(3.0, "2026-10-01"), d(4.0, "2026-01-15")),
            listOf(Order(localId = 9, title = "10mp 33cm", due = "2026-10-07T00:00:00.000Z")),
            Prices(250.0, null, 300.0), today
        )
        assertEquals(10.0, r.today.mp, 0.0); assertEquals(2000.0, r.today.money, 0.0)
        assertEquals(15.0, r.week.mp, 0.0); assertEquals(2900.0, r.week.money, 0.0)
        assertEquals(18.0, r.month.mp, 0.0); assertEquals(22.0, r.year.mp, 0.0)
        assertEquals(10.0, r.plannedToday.mp, 0.0); assertEquals(3000.0, r.plannedToday.money, 0.0)
        assertEquals(listOf(5.0, 0.0, 10.0, 0.0, 0.0, 0.0, 0.0), r.weekDays)
        assertEquals("1 234,5 mp", Stats.fmtMp(1234.5).replace('\u00a0', ' ').replace('\u202f', ' '))
        assertEquals("2 900,00 zł", Stats.fmtMoney(2900.0).replace('\u00a0', ' ').replace('\u202f', ' '))
    }
}
