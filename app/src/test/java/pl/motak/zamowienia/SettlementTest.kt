package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Settlement
import java.time.LocalDate
import java.time.ZoneId

class SettlementTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val prices = Prices(300.0, null, null)
    private fun done(id: Long, title: String, notes: String) =
        Order(localId = id, remoteId = "r$id", title = title, notes = notes, status = Order.STATUS_DONE)
    private fun ms(d: String) = java.time.LocalDateTime.parse(d).atZone(zone).toInstant().toEpochMilli()

    private val orders = listOf(
        done(1, "5mp 25cm", "Zrealizowano: 12.10.2026 10:00"),
        done(2, "10mp 25cm", "Zrealizowano: 13.10.2026 09:00"),
        done(3, "4mp 25cm", "Zrealizowano: 13.10.2026 11:00"),
        done(4, "9mp 25cm", "Zrealizowano: 13.10.2026 12:00\nPłatność: później"),
        done(5, "3mp 25cm", "Zrealizowano: 13.10.2026 12:30\nPłatność: biuro"),
        done(6, "2mp 25cm", "Zrealizowano: 13.10.2026 13:00\nStatus: rezygnacja"),
        done(7, "1mp 25cm", "Zrealizowano: 01.10.2026 13:00"),
    )

    @Test fun cashExcludesLaterOfficeCancelledAndOld() {
        val l = Settlement.cashLines(orders, ms("2026-10-10T00:00:00"), prices, zone)
        assertEquals(listOf(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 13)), l.map { it.date })
        assertEquals(1500.0, l[0].amount, 0.01)
        assertEquals(4200.0, l[1].amount, 0.01)
    }

    @Test fun onlyAfterLastSettlement() {
        val l = Settlement.cashLines(orders, ms("2026-10-13T09:30:00"), prices, zone)
        assertEquals(1, l.size); assertEquals(1200.0, l[0].amount, 0.01)
    }

    @Test fun smsSingleDay() {
        val l = listOf(Settlement.Line(LocalDate.of(2026, 10, 14), 4250.0, 3))
        assertEquals("Środa 14.10.26: 4 250 zł\nSuma: 4 250 zł", Settlement.smsText(l, null, emptyList(), today = LocalDate.of(2026, 10, 9)))
    }

    @Test fun smsMultiDayWithArrearsAndDifference() {
        val l = listOf(Settlement.Line(LocalDate.of(2026, 10, 12), 1500.0, 1), Settlement.Line(LocalDate.of(2026, 10, 13), 4200.0, 2))
        val t = Settlement.smsText(l, 5600.0, listOf(Settlement.Debtor("Kowalski", 2700.0), Settlement.Debtor("Nowak", 600.5)), today = LocalDate.of(2026, 10, 9))
        assertTrue(t, t.startsWith("Poniedziałek 12.10.26: 1 500 zł\nWtorek 13.10.26: 4 200 zł\nSuma: 5 700 zł"))
        assertTrue(t, t.contains("W saszetce: 5 600 zł (-100 zł)"))
        assertTrue(t, t.contains("Do zapłaty: 3 300,50 zł (2 zam.)\nKowalski: 2 700 zł\nNowak: 600,50 zł"))
    }

    @Test fun banknotesAndHistory() {
        assertEquals(1270.0, Settlement.countedTotal(mapOf(500 to 2, 200 to 1, 50 to 1, 20 to 1)), 1e-9)
        val h = listOf(Settlement.Entry(1000, 10.0, "a\nb"), Settlement.Entry(10_000_000_000, 5.5, "c"))
        assertEquals(h, Settlement.decodeHistory(Settlement.encodeHistory(h)))
        val now = 10_000_000_000 + 1000L
        assertEquals(1, Settlement.pruneHistory(h, now).size)
    }

    @Test fun settledText_listsDaysAndDifference() {
        val d = java.time.LocalDate.of(2026, 10, 12)
        val lines = listOf(Settlement.Line(d, 1500.0, 2), Settlement.Line(d.plusDays(1), 200.0, 1))
        val t = Settlement.settledText(lines, 1700.0, 1650.0)
        assertTrue(t.startsWith("Saszetka rozliczona"))
        assertTrue(t.contains("Poniedziałek 12.10.26: 1 500 zł"))
        assertTrue(t.contains("Oddano: 1 650 zł (-50 zł)"))
        assertFalse(Settlement.settledText(lines, 1700.0, null).contains("Oddano"))
    }
}
